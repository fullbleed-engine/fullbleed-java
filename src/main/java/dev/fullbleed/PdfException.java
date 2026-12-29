package dev.fullbleed;

/** A native engine configuration or rendering error. */
public final class PdfException extends RuntimeException {
    private static final long serialVersionUID = 1L;

    PdfException(String message, Throwable cause) {
        super(message, cause);
    }
}
