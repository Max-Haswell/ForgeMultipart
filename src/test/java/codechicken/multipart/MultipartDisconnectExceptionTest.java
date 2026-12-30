package codechicken.multipart;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** The message keeps the legacy prefix that older jars and mods parse, and the reason exposes the text alone. */
class MultipartDisconnectExceptionTest {

    @Test
    void messageCarriesTheLegacyPrefixAndTheReasonDoesNot() {
        MultipartDisconnectException error = new MultipartDisconnectException("Client multipart @1,2,3 not found");

        assertEquals("DC: Client multipart @1,2,3 not found", error.getMessage());
        assertTrue(error.getMessage().startsWith(MultipartDisconnectException.PREFIX));
        assertEquals("Client multipart @1,2,3 not found", error.reason());
    }
}
