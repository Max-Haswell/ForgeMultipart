package codechicken.multipart;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** A part without a tile cannot own a deadline, so the failure has to name the cause instead of a bare NPE. */
class TickSchedulerBindingRegressionTest {

    @Test
    void schedulingForAnUnboundPartExplainsTheProblem() {
        UnboundPart part = new UnboundPart();

        IllegalStateException error = assertThrows(
                IllegalStateException.class,
                () -> TickScheduler.scheduleTick(part, 5));

        assertTrue(error.getMessage().contains("not bound to a tile in a world"), error.getMessage());
    }

    @Test
    void randomTickingForAnUnboundPartExplainsTheAction() {
        UnboundPart part = new UnboundPart();

        IllegalStateException error = assertThrows(
                IllegalStateException.class,
                () -> TickScheduler.loadRandomTick(part));

        assertTrue(error.getMessage().contains("start random ticking"), error.getMessage());
    }

    private static final class UnboundPart extends TMultiPart implements TRandomUpdateTick {

        @Override
        public String getType() {
            return "test:unbound-scheduled";
        }

        @Override
        public void randomUpdate() {}

        @Override
        public void onWorldJoin() {}
    }
}
