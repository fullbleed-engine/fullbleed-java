package demo;

import dev.fullbleed.Fullbleed;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@SpringBootApplication
@RestController
public class ReceiptApplication {
    private static final Fullbleed RECEIPT = Fullbleed.builder()
        .title("Workshop receipt").language("en")
        .css("""
            @page { size: 110mm 93mm; margin: 11mm; }
            body { color: #1d3232; font-size: 11pt; }
            p { margin: 0 0 8pt; }\n            h1 { font: 23pt 'DM Serif Display'; margin: 9pt 0; }
            .shop { font-weight: bold; color: #a43c27; letter-spacing: 1pt; }
            .total { background: #1d3232; color: #fff8eb; padding: 9pt; margin-top: 12pt; }
            """).build();

    public static void main(String[] args) {
        SpringApplication.run(ReceiptApplication.class, args);
    }

    @GetMapping(value = "/receipt.pdf", produces = MediaType.APPLICATION_PDF_VALUE)
    public ResponseEntity<byte[]> receipt(@RequestParam(defaultValue = "Avery Chen") String name) {
        if (name.isBlank() || name.codePointCount(0, name.length()) > 36
                || name.codePoints().anyMatch(Character::isISOControl)) {
            return ResponseEntity.badRequest().build();
        }
        // Only text comes from the HTTP request. The template and CSS stay in the app.
        String html = """
            <p class="shop">SUNDIAL PRESS</p>
            <h1>Workshop receipt</h1>
            <p>Issued to %s</p>
            <p>One seat &middot; Bookbinding basics</p>
            <p class="total"><strong>Paid in full &nbsp; $85.00</strong></p>
            """.formatted(Fullbleed.escape(name));

        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
            .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"receipt.pdf\"")
            .contentType(MediaType.APPLICATION_PDF)
            .body(RECEIPT.render(html));
    }
}
