//! JNI boundary for the synchronous Java API. Only owned bytes cross threads.
use fullbleed::{Asset, AssetBundle, AssetKind, FullBleed};
use jni::{
    Env, EnvUnowned,
    errors::ThrowRuntimeExAndDefault,
    objects::{IntoAuto, JByteArray, JClass, JObjectArray},
    sys::jint,
};
use std::{io, thread};

type Bytes<'a> = JObjectArray<'a, JByteArray<'a>>;
const FONTS: &[(&str, &[u8])] = &[
    (
        "Inter-Variable.ttf",
        include_bytes!("../fonts/Inter-Variable.ttf"),
    ),
    (
        "DMSerifDisplay-Regular.ttf",
        include_bytes!("../fonts/DMSerifDisplay-Regular.ttf"),
    ),
    (
        "DMSerifDisplay-Italic.ttf",
        include_bytes!("../fonts/DMSerifDisplay-Italic.ttf"),
    ),
    (
        "BebasNeue-Regular.ttf",
        include_bytes!("../fonts/BebasNeue-Regular.ttf"),
    ),
];

fn read(env: &mut Env<'_>, values: &Bytes<'_>, i: usize) -> io::Result<Vec<u8>> {
    let element = values.get_element(env, i).map_err(io::Error::other)?;
    let element = element.auto();
    env.convert_byte_array(&*element).map_err(io::Error::other)
}

struct Job {
    html: String,
    css: String,
    title: String,
    language: String,
    assets: Vec<Asset>,
    dpi: u32,
}

impl Job {
    fn decode(
        env: &mut Env<'_>,
        html: JByteArray<'_>,
        config: Bytes<'_>,
        fonts: jint,
        dpi: jint,
    ) -> io::Result<Self> {
        let len = config.len(env).map_err(io::Error::other)?;
        if !(3..=259).contains(&len)
            || len % 2 != 1
            || fonts < 0
            || fonts as usize > (len - 3) / 2
            || (dpi != 0 && !(36..=300).contains(&dpi))
        {
            return Err(io::Error::other("Invalid render configuration"));
        }
        let text = |v| String::from_utf8(v).map_err(io::Error::other);
        let mut assets = Vec::new();
        // The immutable Java config holds CSS, title, language, then name/data pairs, fonts first.
        for (n, i) in (3..len).step_by(2).enumerate() {
            let name = text(read(env, &config, i)?)?;
            let data = read(env, &config, i + 1)?;
            let kind = if n < fonts as usize {
                AssetKind::Font
            } else {
                AssetKind::Image
            };
            assets.push(Asset::new(name, kind, data, None, true));
        }
        Ok(Self {
            html: text(env.convert_byte_array(&html).map_err(io::Error::other)?)?,
            css: text(read(env, &config, 0)?)?,
            title: text(read(env, &config, 1)?)?,
            language: text(read(env, &config, 2)?)?,
            assets,
            dpi: dpi as u32,
        })
    }

    fn render(self) -> io::Result<Vec<Vec<u8>>> {
        let mut bundle = AssetBundle::default();
        for &(name, data) in FONTS {
            bundle.add(Asset::new(
                name.into(),
                AssetKind::Font,
                data.into(),
                None,
                true,
            ));
        }
        for asset in self.assets {
            bundle.add(asset);
        }
        let mut builder = FullBleed::builder().register_bundle(bundle);
        if !self.title.is_empty() {
            builder = builder.document_title(self.title);
        }
        if !self.language.is_empty() {
            builder = builder.document_lang(self.language);
        }
        let engine = builder.build().map_err(io::Error::other)?;
        let css = format!("body {{ font-family: Inter; }}\n{}", self.css);
        if self.dpi == 0 {
            engine
                .render_to_buffer_bundled_assets(&self.html, &css)
                .map(|pdf| vec![pdf])
                .map_err(io::Error::other)
        } else {
            engine
                .render_image_pages_bundled_assets(&self.html, &css, self.dpi)
                .map_err(io::Error::other)
        }
    }
}

#[derive(Debug, thiserror::Error)]
enum NativeError {
    #[error(transparent)]
    Jni(#[from] jni::errors::Error),
    #[error(transparent)]
    Render(#[from] io::Error),
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_dev_fullbleed_Native_render<'local>(
    mut raw: EnvUnowned<'local>,
    _class: JClass<'local>,
    html: JByteArray<'local>,
    config: Bytes<'local>,
    fonts: jint,
    dpi: jint,
) -> Bytes<'local> {
    raw.with_env(|env| -> Result<_, NativeError> {
        let job = Job::decode(env, html, config, fonts, dpi)?;
        // JVM worker stacks can be small. Isolate layout and contain panics.
        let pages = thread::Builder::new()
            .name("fullbleed".into())
            .stack_size(16 * 1024 * 1024)
            .spawn(move || job.render())?
            .join()
            .map_err(|_| io::Error::other("Render worker panicked"))??;
        if pages.is_empty() {
            return Err(io::Error::other("Renderer returned no pages").into());
        }
        let result = JObjectArray::<JByteArray>::new(env, pages.len(), JByteArray::default())?;
        for (i, data) in pages.into_iter().enumerate() {
            if data.is_empty() || data.len() > i32::MAX as usize {
                return Err(io::Error::other("Invalid output size").into());
            }
            let item = env.byte_array_from_slice(&data)?;
            let item = item.auto();
            result.set_element(env, i, &*item)?;
        }
        Ok(result)
    })
    .resolve::<ThrowRuntimeExAndDefault>()
}
