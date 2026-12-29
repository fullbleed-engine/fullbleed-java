package dev.fullbleed;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * A reusable, immutable configuration for rendering trusted HTML and print CSS.
 * Each call creates its own native engine. Instances can be shared across threads.
 * Render results belong to the caller. No markup is sent to a service.
 *
 * <pre>{@code
 * var renderer = Fullbleed.builder().title("Receipt").language("en")
 *     .css("@page { size: A5; margin: 12mm }").build();
 * byte[] pdf = renderer.render("<h1>" + Fullbleed.escape(customer) + "</h1>");
 * }</pre>
 */
public final class Fullbleed {
    /** Java binding version. */
    public static final String VERSION = "0.1.0";
    /** Embedded Fullbleed engine version. */
    public static final String ENGINE_VERSION = "2.5.66";
    private static final int MIB = 1 << 20;
    private static final Pattern NAME = Pattern.compile("[a-zA-Z0-9][a-zA-Z0-9._-]{0,127}");
    private static final Set<String> RESERVED = Set.of(
        "Inter-Variable.ttf", "DMSerifDisplay-Regular.ttf", "DMSerifDisplay-Italic.ttf",
        "BebasNeue-Regular.ttf");
    private final byte[][] config;
    private final int fonts;

    private Fullbleed(Builder builder) {
        fonts = builder.fonts.size();
        config = new byte[3 + 2 * (fonts + builder.images.size())][];
        config[0] = builder.css;
        config[1] = builder.title;
        config[2] = builder.language;
        int i = 3;
        for (var assets : List.of(builder.fonts, builder.images)) {
            for (var entry : assets.entrySet()) {
                config[i++] = entry.getKey().getBytes(StandardCharsets.US_ASCII);
                config[i++] = entry.getValue();
            }
        }
    }

    /**
     * Start configuring a renderer.
     * @return a new builder with built-in fonts and no user assets */
    public static Builder builder() {
        return new Builder();
    }

    /**
     * Render a PDF using default styles.
     * @param html trusted HTML fragment or document
     * @return a complete PDF
     * @throws PdfException on rendering failure
     */
    public static byte[] pdf(String html) {
        return pdf(html, "");
    }

    /**
     * Render a PDF with a stylesheet.
     * @param html trusted HTML fragment or document
     * @param css print CSS
     * @return a complete PDF
     * @throws PdfException on rendering failure
     */
    public static byte[] pdf(String html, String css) {
        return builder().css(css).build().render(html);
    }

    /**
     * Encode plain text for an HTML text node. Use only with text, never URLs, CSS or markup.
     * @param text text to display
     * @return HTML-escaped text
     */
    public static String escape(String text) {
        return Objects.requireNonNull(text, "text").replace("&", "&amp;")
            .replace("<", "&lt;").replace(">", "&gt;")
            .replace("\"", "&quot;").replace("'", "&#39;");
    }

    /**
     * Render one document with the configured styles, metadata and assets.
     * @param html trusted HTML fragment or document up to 16 MiB in UTF-8
     * @return a complete PDF
     * @throws IllegalArgumentException for blank, malformed or oversized input
     * @throws PdfException on rendering failure
     */
    public byte[] render(String html) {
        return run(html, 0)[0];
    }

    /**
     * Render layout previews at the given resolution. All pages are held in memory.
     * @param html trusted HTML fragment or document
     * @param dpi dots per inch from 36 through 300
     * @return one PNG per page in document order
     * @throws IllegalArgumentException for invalid input or resolution
     * @throws PdfException on rendering failure
     */
    public List<byte[]> preview(String html, int dpi) {
        if (dpi < 36 || dpi > 300) {
            throw new IllegalArgumentException("dpi must be between 36 and 300");
        }
        return List.of(run(html, dpi));
    }

    private byte[][] run(String html, int dpi) {
        byte[] markup = encode("html", html, 16 * MIB, true);
        try {
            return Native.render(markup, config, fonts, dpi);
        } catch (RuntimeException ex) {
            throw new PdfException(ex.getMessage(), ex);
        }
    }

    private static byte[] encode(String field, String value, int limit, boolean required) {
        Objects.requireNonNull(value, field);
        if (required && value.isBlank()) {
            throw new IllegalArgumentException(field + " must contain text");
        }
        if (value.length() > limit) {
            throw new IllegalArgumentException(field + " exceeds " + limit + " bytes");
        }
        if (value.indexOf('\0') >= 0 || !StandardCharsets.UTF_8.newEncoder().canEncode(value)) {
            throw new IllegalArgumentException(field + " contains NUL or invalid Unicode");
        }
        var data = value.getBytes(StandardCharsets.UTF_8);
        if (data.length > limit) {
            throw new IllegalArgumentException(field + " exceeds " + limit + " UTF-8 bytes");
        }
        return data;
    }

    /**
     * Mutable configuration for trusted templates. Supply up to 128 uniquely named
     * assets totaling at most 64 MiB. Names start with an ASCII letter or digit,
     * followed by up to 127 ASCII letters, digits, dots, underscores or hyphens.
     * Built-in font names are reserved.
     */
    public static final class Builder {
        private final Map<String, byte[]> images = new LinkedHashMap<>();
        private final Map<String, byte[]> fonts = new LinkedHashMap<>();
        private byte[] css = new byte[0];
        private byte[] title = new byte[0];
        private byte[] language = new byte[0];
        private int total;

        private Builder() {}

        /**
         * Replace the stylesheet. The default body font is Inter.
         * @param value print CSS, up to 4 MiB
         * @return this builder
         */
        public Builder css(String value) {
            css = encode("css", value, 4 * MIB, false);
            return this;
        }

        /**
         * Set PDF title metadata.
         * @param value nonblank title up to 4096 UTF-8 bytes
         * @return this builder
         */
        public Builder title(String value) {
            title = encode("title", value, 4096, true);
            return this;
        }

        /**
         * Set the document language.
         * @param tag language tag such as en-US, up to 128 UTF-8 bytes
         * @return this builder
         */
        public Builder language(String tag) {
            language = encode("language", tag, 128, true);
            return this;
        }

        /**
         * Register image bytes for a matching HTML image source.
         * @param name simple filename, for example logo.png
         * @param data image bytes, copied on registration
         * @return this builder
         */
        public Builder image(String name, byte[] data) {
            return add(images, name, data);
        }

        /**
         * Register a font. Use its internal family name in CSS.
         * @param name simple filename, for example Brand.ttf
         * @param data font bytes, copied on registration
         * @return this builder
         */
        public Builder font(String name, byte[] data) {
            return add(fonts, name, data);
        }

        private Builder add(Map<String, byte[]> assets, String name, byte[] data) {
            Objects.requireNonNull(data, "data");
            if (!NAME.matcher(name).matches() || RESERVED.contains(name)
                    || images.containsKey(name) || fonts.containsKey(name)) {
                throw new IllegalArgumentException("Expected a unique, simple asset filename");
            }
            if (data.length == 0 || data.length > 64 * MIB - total
                    || images.size() + fonts.size() >= 128) {
                throw new IllegalArgumentException("Empty asset or asset limits exceeded");
            }
            assets.put(name, data.clone());
            total += data.length;
            return this;
        }

        /**
         * Snapshot the configuration.
         * @return a renderer unaffected by subsequent builder changes */
        public Fullbleed build() {
            return new Fullbleed(this);
        }
    }
}
