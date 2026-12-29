# Fullbleed for Java

Build an invoice, preview each page and return PDF bytes from a Java 17+ application. Fullbleed embeds its Rust engine and fonts in the JAR. Once installed, the renderer runs locally and works offline.

[Download 0.1.0](https://github.com/fullbleed-engine/fullbleed-java/releases/tag/v0.1.0) · [API reference](https://fullbleed-engine.github.io/fullbleed-java/api/) · [Example projects](https://github.com/fullbleed-engine/fullbleed-java/releases/download/v0.1.0/fullbleed-examples.zip)

## Run an invoice

Save [Invoice.java](https://github.com/fullbleed-engine/fullbleed-java/releases/download/v0.1.0/Invoice.java) and [the JAR](https://github.com/fullbleed-engine/fullbleed-java/releases/download/v0.1.0/fullbleed-0.1.0.jar) together and run

```sh
java --enable-native-access=ALL-UNNAMED -cp fullbleed-0.1.0.jar Invoice.java
```

Open `invoice.pdf` and `invoice.png`. Edit the client name, line items or stylesheet and run it again. The example replaces both files.

<a href="https://fullbleed-engine.github.io/fullbleed-java/invoice.pdf"><img src="https://fullbleed-engine.github.io/fullbleed-java/invoice.png" width="365" alt="Sundial Press invoice for Ash and Alder Books with illustrated hills, four print charges and a total of $1,830"></a>

## Install with Maven or Gradle

Use the Fullbleed-hosted repository. The library has no other Java dependencies.

```xml
<repositories>
  <repository>
    <id>fullbleed</id>
    <url>https://fullbleed-engine.github.io/fullbleed-java/maven/</url>
  </repository>
</repositories>
<dependencies>
  <dependency>
    <groupId>dev.fullbleed</groupId>
    <artifactId>fullbleed</artifactId>
    <version>0.1.0</version>
  </dependency>
</dependencies>
```

For Gradle Kotlin DSL in `build.gradle.kts` use

```kotlin
repositories {
    mavenCentral()
    maven("https://fullbleed-engine.github.io/fullbleed-java/maven/") {
        content { includeModule("dev.fullbleed", "fullbleed") }
    }
}
dependencies {
    implementation("dev.fullbleed:fullbleed:0.1.0")
}
```

The JAR includes native binaries for Windows x64, Linux x64 and Arm64 with glibc, and macOS on Intel and Apple silicon. Match the architecture of the JVM. For classpath applications pass `--enable-native-access=ALL-UNNAMED`. See [JEP 472](https://openjdk.org/jeps/472). Linux and macOS require an executable temporary directory. Windows stores a checksum-verified DLL for reuse in `~/.cache/fullbleed/java`.

## Render from your code

Call `Fullbleed.pdf(html, css)` for a single PDF, or share a configured instance between requests. Insert this example into a Java method after importing `dev.fullbleed.Fullbleed`.

```java
var print = Fullbleed.builder().title("Order 2048").language("en-US")
    .css("@page { size: A5; margin: 12mm } h1 { color: #176258 }").build();
String html = "<h1>" + Fullbleed.escape("Ash & Alder Books") + "</h1>";
byte[] pdf = print.render(html);
byte[] cover = print.preview(html, 120).get(0);
```

[Invoice in one Java file](examples/Invoice.java) · [Spring Boot download](examples/spring-boot) · [Kotlin and Gradle](examples/kotlin)

### Spring Boot

From `examples/spring-boot` run `mvn package` followed by `java --enable-native-access=ALL-UNNAMED -jar target/receipt-1.0.0.jar`. Visit `http://127.0.0.1:8080/receipt.pdf?name=Avery%20Chen`. The controller passes only escaped text into a trusted template. [Sample receipt](https://fullbleed-engine.github.io/fullbleed-java/receipt.pdf)

### Kotlin

From `examples/kotlin` run `gradle run` and open `pass.pdf`. The project uses Gradle Kotlin DSL and the same JAR as the Java example. [Sample pass](https://fullbleed-engine.github.io/fullbleed-java/pass.pdf)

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

Use trusted HTML, CSS, fonts and images. Insert variable text with `Fullbleed.escape` and keep template structure under application control. The binding uses Fullbleed's bundled-asset API. Supply images with `.image("brand.png", pngBytes)` and use `<img src="brand.png" alt="Brand">`. A matching basename can resolve to registered bytes. Unresolved external image reads fail. This API is synchronous and output is held in memory. Each render creates an engine, and previews run a separate layout. Set your own size and concurrency limits. Preview resolution ranges from 36 to 300 DPI. Use previews for layout review and inspect the final PDF before printing.

The builder accepts up to 128 uniquely named assets totaling 64 MiB. Use `.font("Brand.ttf", fontBytes)` with the internal font family in CSS. HTML input is limited to 16 MiB and CSS to 4 MiB, measured in UTF-8. The API reports invalid input as `IllegalArgumentException` and rendering failures as `PdfException`.

[Fullbleed engine](https://github.com/fullbleed-engine/fullbleed-official) · [MIT](LICENSE) · [Third-party notices](THIRD_PARTY_LICENSES.md)
