package codechicken.multipart.handler;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;

/** The historical message prefix must keep producing the same chat text, without the prefix. */
class MultipartCPHDisconnectReasonTest {

    @Test
    void legacyPrefixIsStripped() {
        RuntimeException error = new RuntimeException("DC: Client multipart @1,2,3 not found");

        assertEquals("Client multipart @1,2,3 not found", MultipartCPH.legacyDisconnectReason(error));
    }

    @Test
    void otherFailuresStayFailures() {
        assertNull(MultipartCPH.legacyDisconnectReason(new RuntimeException("boom")));
        assertNull(MultipartCPH.legacyDisconnectReason(new RuntimeException()));
    }
}
