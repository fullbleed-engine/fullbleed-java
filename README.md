# Fullbleed for Java

Build an invoice, preview each page and return PDF bytes from a Java 17+ application. Fullbleed embeds its Rust engine and fonts in the JAR. Once installed, the renderer runs locally and works offline.

```java
import dev.fullbleed.Fullbleed;

var print = Fullbleed.builder().title("Order 2048").language("en-US")
    .css("@page { size: A5; margin: 12mm } h1 { color: #176258 }").build();
String html = "<h1>" + Fullbleed.escape("Ash & Alder Books") + "</h1>";
byte[] pdf = print.render(html);
byte[] cover = print.preview(html, 120).get(0);
```

[Invoice in one Java file](examples/Invoice.java) · [Spring Boot download](examples/spring-boot) · [Kotlin and Gradle](examples/kotlin)

## Build locally

Use a JDK 17 or newer with `JAVA_HOME` set, stable Rust with the system linker, and Python 3.11+ for the build scripts. Run from the project root.

```sh
python tools/build.py local
python tools/build.py test
python -m pip install -r tools/requirements.txt
python tools/verify.py
```

The local JAR at `dist/fullbleed-0.1.0.jar` targets the build machine. Inspect `build/sample output/invoice.pdf` and its PNG preview. The [workflow](.github/workflows/build.yml) assembles the multi-platform JAR and tests the example applications with a staged Maven repository.

## Rendering model

Use trusted HTML, CSS, fonts and images. Insert variable text with `Fullbleed.escape` and keep template structure under application control. The binding uses Fullbleed's bundled-asset API. Supply images with `.image("brand.png", pngBytes)` and use `<img src="brand.png" alt="Brand">`. A matching basename can resolve to registered bytes. Unresolved external image reads fail. This API is synchronous and output is held in memory. Apply your own size and concurrency limits.

[Fullbleed engine](https://github.com/fullbleed-engine/fullbleed-official) · [MIT](LICENSE) · [Third-party notices](THIRD_PARTY_LICENSES.md)
