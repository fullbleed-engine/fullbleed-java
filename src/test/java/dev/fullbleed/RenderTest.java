package dev.fullbleed;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.concurrent.Executors;
import java.util.stream.IntStream;
import javax.imageio.ImageIO;

public final class RenderTest {
    private RenderTest() {}

    private static void check(boolean ok, String message) {
        if (!ok) {
            throw new AssertionError(message);
        }
    }

    private static void fails(Class<? extends RuntimeException> type, String message, Runnable action) {
        try {
            action.run();
        } catch (RuntimeException ex) {
            if (type.isInstance(ex) && ex.getMessage().contains(message)) {
                return;
            }
            throw ex;
        }
        throw new AssertionError("Expected " + type.getSimpleName() + " containing " + message);
    }

    private static byte[] tile() throws Exception {
        var image = new BufferedImage(18, 18, BufferedImage.TYPE_INT_RGB);
        for (int x = 0; x < 18; x++) {
            for (int y = 0; y < 18; y++) {
                image.setRGB(x, y, 0xf12c65);
            }
        }
        var out = new ByteArrayOutputStream();
        ImageIO.write(image, "png", out);
        return out.toByteArray();
    }

    public static void main(String[] args) throws Exception {
        Path out = Path.of(args[0]);
        String text = "Café <A> & 'B' \"C\"";
        check(Fullbleed.escape(text).equals("Café &lt;A&gt; &amp; &#39;B&#39; &quot;C&quot;"), "escaping");
        String html = "<h1>" + Fullbleed.escape(text) + "</h1>"
            + "<img src='tile.png' width='36' height='36' alt='Pink'>"
            + "<p><a href='https://fullbleed.dev/'>Fullbleed</a></p>"
            + "<p style='page-break-before:always'>Page two</p>";
        var data = tile();
        var builder = Fullbleed.builder().image("tile.png", data)
            .language("en-US").title("Café test")
            .css("@page { size: 4in 4in; margin: 0.25in } h1 {font-size: 14pt}");
        var renderer = builder.build();
        byte[] pdf = renderer.render(html);
        builder.title("Changed").css("p { color: green }");
        Arrays.fill(data, (byte) 0);
        check(Arrays.equals(pdf, renderer.render(html)), "asset and builder isolation");
        check(new String(pdf, 0, 5, StandardCharsets.US_ASCII).equals("%PDF-"), "PDF header");
        Files.write(out.resolve("two-pages.pdf"), pdf);
        var pngs = renderer.preview(html, 72);
        check(pngs.size() == 2, "page count was " + pngs.size());
        var image = ImageIO.read(new ByteArrayInputStream(pngs.get(0)));
        check(image.getWidth() == 288 && image.getHeight() == 288, "CSS page size");
        Files.write(out.resolve("tile.png"), pngs.get(0));
        fails(IllegalArgumentException.class, "unique", () -> builder.font("tile.png", data));
        for (var path : new String[]{"", "a/b", "..", "../logo.png", "a\\b", "https://x", "Inter-Variable.ttf"}) {
            fails(IllegalArgumentException.class, "unique", () -> builder.image(path, data));
        }
        for (int dpi : new int[]{0, -1, 35, 301}) {
            fails(IllegalArgumentException.class, "dpi", () -> renderer.preview(html, dpi));
        }
        for (String bad : new String[]{"", "  ", "\ud900", "a\0b"}) {
            fails(IllegalArgumentException.class, "html", () -> renderer.render(bad));
        }
        fails(IllegalArgumentException.class, "limits", () -> builder.image("e.png", new byte[0]));
        fails(IllegalArgumentException.class, "exceeds", () -> builder.title("é".repeat(2049)));
        fails(PdfException.class, "", () -> Fullbleed.builder().font("bad.ttf", data).build().render("Bad"));
        // A path ending with a known basename resolves to the bundled bytes.
        String collision = html.replace("tile.png", out.resolve("tile.png").toUri().toString());
        check(Arrays.equals(pngs.get(0), renderer.preview(collision, 72).get(0)), "bundle lookup");
        Files.write(out.resolve("outside.png"), tile());
        String external = "<img src='" + out.resolve("outside.png").toUri() + "'>";
        fails(PdfException.class, "ASSET_FILESYSTEM_BLOCKED", () -> renderer.render(external));
        fails(PdfException.class, "ASSET_FILESYSTEM_BLOCKED", () -> renderer.preview(external, 72));
        check(Arrays.equals(pdf, renderer.render(html)), "recover after failure");
        check(Arrays.equals(Fullbleed.pdf("<p>X</p>"), Fullbleed.pdf("<p>X</p>", "")), "defaults");

        var pool = Executors.newFixedThreadPool(4);
        try {
            var futures = IntStream.range(0, 12).mapToObj(i -> pool.submit(() ->
                renderer.render(html + "<p>" + i + "</p>"))).toList();
            for (int i = 0; i < futures.size(); i++) {
                byte[] expected = renderer.render(html + "<p>" + i + "</p>");
                check(!Arrays.equals(expected, pdf), "missing job data");
                check(Arrays.equals(expected, futures.get(i).get()), "concurrent job " + i);
            }
        } finally {
            pool.shutdownNow();
        }
        System.out.println("Fullbleed Java " + Fullbleed.VERSION + ", engine " + Fullbleed.ENGINE_VERSION
            + ", Java " + Runtime.version() + ", " + System.getProperty("os.arch") + " passed");
    }
}
