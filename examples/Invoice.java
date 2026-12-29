import dev.fullbleed.Fullbleed;
import java.awt.Color;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import javax.imageio.ImageIO;

/** Edit the line items, then run this single source file with the Fullbleed JAR. */
public final class Invoice {
    private record Item(String label, int quantity, int unitCents) {
        long subtotal() {
            return (long) quantity * unitCents;
        }

        String row() {
            return """
                <tr><td>%s</td><td class="num">%d</td><td class="num">%s</td><td class="num">%s</td></tr>
                """.formatted(Fullbleed.escape(label), quantity, usd(unitCents), usd(subtotal()));
        }
    }

    private static String usd(long cents) {
        return String.format(Locale.US, "$%,d.%02d", cents / 100, cents % 100);
    }

    // The illustration is generated entirely in memory, without reading a file or font.
    private static byte[] dusk() throws IOException {
        var image = new BufferedImage(1800, 340, BufferedImage.TYPE_INT_RGB);
        var g = image.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(Color.decode("#f8e4bf"));
            g.fillRect(0, 0, 1800, 340);
            g.setColor(Color.decode("#ee5a32"));
            g.fillOval(1170, 40, 360, 360);
            g.setColor(Color.decode("#92b9ae"));
            g.fillOval(90, 145, 1200, 600);
            g.setColor(Color.decode("#176258"));
            g.fillOval(-730, 69, 1550, 790);
            g.setColor(Color.decode("#173635"));
            g.fillOval(843, 215, 1820, 550);
            g.setColor(Color.decode("#f8e4bf"));
            for (int i = 0; i < 18; i++) {
                int x = 21 * i;
                g.drawOval(x - 640, 100 + 11 * i, 1180, 610);
            }
        } finally {
            g.dispose();
        }
        var bytes = new ByteArrayOutputStream();
        ImageIO.write(image, "png", bytes);
        return bytes.toByteArray();
    }

    private static final String CSS = """
        @page { size: A4; margin: 17mm 18mm; }
        body { margin: 0; color: #173635; font: 10.5pt Inter; }
        table { border-collapse: collapse; width: 100%; }
        td, th { text-align: left; padding: 0; vertical-align: middle; }
        .brand { font: 26pt 'DM Serif Display'; }
        .num { text-align: right; }
        .small, th { font: bold 8pt Inter; letter-spacing: 1.3pt; color: #26675d; }
        .art { width: 100%; height: 93pt; display: block; margin: 13pt 0 19pt; }
        h1 { font: 47pt 'DM Serif Display'; margin: 0; line-height: 1.04; }
        .ref { font: 17pt Inter; }
        .details { margin: 20pt 0 24pt; }
        .details td { vertical-align: top; line-height: 1.5; }
        .client { width: 53%; }
        .items th { padding: 9pt 0; border-bottom: 1.2pt solid #173635; }
        .items td { padding: 13pt 0; border-bottom: 0.6pt solid #bbcbc6; }
        .total { background: #173635; color: #fff8eb; margin-top: 15pt; }
        .total td { padding: 9pt 14pt; }
        .total .small { color: #fff8eb; }
        .amount { font: 28pt 'DM Serif Display'; }
        .note { font: italic 15pt 'DM Serif Display'; margin: 20pt 0 6pt; }
        .last { margin: 0; color: #38685e; font-size: 9pt; }
        """;

    public static void main(String[] args) throws IOException {
        var items = List.of(
            new Item("Cover illustration & lettering", 1, 78000),
            new Item("Two-colour risograph prints", 150, 325),
            new Item("Hand-sewn binding", 150, 290),
            new Item("Recycled paper sleeves", 150, 85)
        );
        String client = "Ash & Alder Books";
        var rows = new StringBuilder();
        items.forEach(item -> rows.append(item.row()));
        long total = items.stream().mapToLong(Item::subtotal).sum();
        String html = """
            <table><tr><td class="brand">Sundial Press</td>
              <td class="small num">PRINT &amp; BINDERY &nbsp; / &nbsp; PORTLAND, OR</td></tr></table>
            <img class="art" src="dusk.png" alt="Sun setting behind green hills">
            <table><tr><td><h1>Invoice</h1></td><td class="ref num">SP-2048</td></tr></table>
            <table class="details"><tr>
              <td class="client"><span class="small">BILLED TO</span><br>%s<br>Portland, Oregon</td>
              <td><span class="small">ISSUED</span><br>02 Jun 2026</td>
              <td class="num"><span class="small">DUE</span><br>02 Jul 2026</td>
            </tr></table>
            <table class="items">
              <thead><tr><th>FIELD NOTES / VOL. 04</th><th class="num">QTY</th>
                <th class="num">RATE</th><th class="num">AMOUNT</th></tr></thead>
              <tbody>%s</tbody>
            </table>
            <table class="total"><tr><td class="small">TOTAL DUE &nbsp; / &nbsp; USD</td>
              <td class="num amount">%s</td></tr></table>
            <p class="note">Thank you for supporting independent print.</p>
            <p class="last">Please include SP-2048 with your payment. &nbsp; Terms &nbsp; / &nbsp; Net 30</p>
            """.formatted(Fullbleed.escape(client), rows, usd(total));
        var engine = Fullbleed.builder().title("Sundial Press invoice SP-2048")
            .language("en-US").css(CSS).image("dusk.png", dusk()).build();

        Path output = Path.of(args.length == 0 ? "." : args[0]);
        Files.createDirectories(output);
        Files.write(output.resolve("invoice.pdf"), engine.render(html));
        Files.write(output.resolve("invoice.png"), engine.preview(html, 120).get(0));
    }
}
