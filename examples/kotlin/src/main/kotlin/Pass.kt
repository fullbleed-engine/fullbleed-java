import dev.fullbleed.Fullbleed
import java.nio.file.Files
import java.nio.file.Path

fun main() {
    val guest = "Sam & Riley"
    val pass = Fullbleed.builder()
        .title("Sundial Press workshop pass")
        .language("en")
        .css("""
            @page { size: 140mm 80mm; margin: 10mm }
            body { color: #173635; font: 11pt Inter }
            header { background: #173635; color: #fff8eb; padding: 9pt }
            h1 { font: 26pt 'DM Serif Display'; margin: 9pt 0 4pt }
            p { margin: 0 0 9pt }
            footer { border-top: 2pt solid #ef633c; padding-top: 8pt }
        """.trimIndent())
        .build()
    val pdf = pass.render("""
        <header>SUNDIAL PRESS &nbsp; / &nbsp; WORKSHOP PASS</header>
        <h1>Bookbinding basics</h1>
        <p>Admit two &nbsp; / &nbsp; ${Fullbleed.escape(guest)}</p>
        <footer>19 September &nbsp; &middot; &nbsp; 10 am &nbsp; &middot; &nbsp; Bindery studio</footer>
    """.trimIndent())
    Files.write(Path.of("pass.pdf"), pdf)
}
