package dev.fullbleed;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Locale;

final class Native {
    private Native() {}

    static {
        try {
            load();
        } catch (IOException | NoSuchAlgorithmException e) {
            throw new UnsatisfiedLinkError("Fullbleed native library unavailable. " + e);
        }
    }

    static native byte[][] render(byte[] html, byte[][] config, int fonts, int dpi);

    private static byte[] resource(String path) throws IOException {
        try (InputStream stream = Native.class.getResourceAsStream(path)) {
            if (stream == null) {
                throw new IOException("JAR does not include " + path);
            }
            return stream.readAllBytes();
        }
    }

    private static String digest(byte[] bytes) throws NoSuchAlgorithmException {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    }

    private static void load() throws IOException, NoSuchAlgorithmException {
        String name = System.getProperty("os.name").toLowerCase(Locale.ROOT);
        String os;
        if (name.startsWith("windows")) {
            os = "windows";
        } else if (name.equals("linux")) {
            os = "linux";
        } else if (name.equals("mac os x")) {
            os = "macos";
        } else {
            throw new UnsatisfiedLinkError("Unsupported OS for Fullbleed: " + name);
        }
        String cpu = System.getProperty("os.arch").toLowerCase(Locale.ROOT);
        String arch = switch (cpu) {
            case "amd64", "x86_64" -> "x86_64";
            case "aarch64", "arm64" -> "aarch64";
            default -> throw new UnsatisfiedLinkError("Unsupported JVM architecture: " + cpu);
        };
        String filename = System.mapLibraryName("fullbleed_java");
        String path = "/dev/fullbleed/native/" + os + "-" + arch + "/" + filename;
        byte[] bytes = resource(path);
        String expected = new String(resource(path + ".sha256"), StandardCharsets.US_ASCII).strip();
        if (!digest(bytes).equals(expected)) {
            throw new IOException("Checksum mismatch for " + path);
        }

        if (os.equals("windows")) {
            // Windows locks loaded DLLs. Reuse one copy per binary in this user's home.
            Path dir = Files.createDirectories(Path.of(System.getProperty("user.home"),
                ".cache", "fullbleed", "java", expected));
            Path dll = dir.resolve(filename).toAbsolutePath();
            if (!Files.exists(dll)) {
                Path staging = Files.createTempFile(dir, "staging-", ".dll");
                try {
                    Files.write(staging, bytes);
                    try {
                        Files.move(staging, dll);
                    } catch (FileAlreadyExistsException race) {
                        // Another JVM installed the same binary. Verify it below.
                    }
                } finally {
                    Files.deleteIfExists(staging);
                }
            }
            if (!digest(Files.readAllBytes(dll)).equals(expected)) {
                throw new IOException("Remove the damaged Fullbleed cache file at " + dll);
            }
            System.load(dll.toString());
            return;
        }
        Path dir = Files.createTempDirectory("fullbleed-");
        Path lib = dir.resolve(filename).toAbsolutePath();
        try {
            Files.write(lib, bytes, StandardOpenOption.CREATE_NEW);
            System.load(lib.toString());
        } finally {
            Files.deleteIfExists(lib);
            Files.deleteIfExists(dir);
        }
    }
}
