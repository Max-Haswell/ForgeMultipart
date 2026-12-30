package codechicken.multipart;

/**
 * Signals a client/server desync that is expected to end the connection with a plain chat reason instead of a crash.
 * <p>
 * The message keeps the historical {@value #PREFIX} prefix, and the client packet handler still accepts a plain
 * {@link RuntimeException} carrying that prefix. Jars built against earlier releases, and mods that throw the prefix
 * themselves, therefore keep the old disconnect behavior; {@link #reason()} is the supported way to read the text.
 */
public class MultipartDisconnectException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    /** Message prefix understood by the client packet handler since the first release. */
    public static final String PREFIX = "DC: ";

    private final String reason;

    /**
     * @param reason chat text shown on the client; the stored message is {@value #PREFIX} followed by this text
     */
    public MultipartDisconnectException(String reason) {
        super(PREFIX + reason);
        this.reason = reason;
    }

    /** The chat text without the {@value #PREFIX} prefix. */
    public String reason() {
        return reason;
    }
}
