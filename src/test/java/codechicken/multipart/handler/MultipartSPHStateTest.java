package codechicken.multipart.handler;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.minecraft.entity.player.EntityPlayer;

import org.junit.jupiter.api.Test;

/**
 * Watch entries are keyed by entity ID and only watch events remove them, so the lifecycle hooks have to drop them:
 * Forge does not fire an unwatch event for every chunk of a disconnecting player, and the next world restarts entity
 * IDs from the beginning. Real players need a running server, which the functional suite covers; these cases drive the
 * maps directly.
 */
class MultipartSPHStateTest {

    @Test
    void forgettingAPlayerDropsBothWatchMaps() throws Exception {
        Map<Integer, Set<?>> chunkWatchers = state("chunkWatchers");
        Map<Integer, List<?>> newWatchers = state("newWatchers");
        chunkWatchers.put(4242, new HashSet<>());
        newWatchers.put(4242, new ArrayList<>());
        try {
            MultipartSPH.forgetPlayer(4242);

            assertFalse(chunkWatchers.containsKey(4242));
            assertFalse(newWatchers.containsKey(4242));
        } finally {
            chunkWatchers.remove(4242);
            newWatchers.remove(4242);
        }
    }

    @Test
    void forgettingANullPlayerIsIgnored() {
        assertDoesNotThrow(() -> MultipartSPH.forgetPlayer((EntityPlayer) null));
    }

    @Test
    void stoppingTheServerDropsTransientStateOfEveryKind() throws Exception {
        Map<Integer, Set<?>> chunkWatchers = state("chunkWatchers");
        Map<Integer, List<?>> newWatchers = state("newWatchers");
        Map<Object, Object> updateMap = rawState("updateMap");
        Object worldKey = new Object();
        chunkWatchers.put(4243, new HashSet<>());
        newWatchers.put(4243, new ArrayList<>());
        updateMap.put(worldKey, new HashMap<>());
        try {
            MultipartSPH.onServerStopped();

            assertFalse(chunkWatchers.containsKey(4243));
            assertFalse(newWatchers.containsKey(4243));
            assertFalse(updateMap.containsKey(worldKey));
        } finally {
            chunkWatchers.remove(4243);
            newWatchers.remove(4243);
            updateMap.remove(worldKey);
        }
    }

    @SuppressWarnings("unchecked")
    private static <V> Map<Integer, V> state(String name) throws Exception {
        Field field = MultipartSPH.class.getDeclaredField(name);
        field.setAccessible(true);
        return (Map<Integer, V>) field.get(null);
    }

    @SuppressWarnings("unchecked")
    private static Map<Object, Object> rawState(String name) throws Exception {
        Field field = MultipartSPH.class.getDeclaredField(name);
        field.setAccessible(true);
        return (Map<Object, Object>) field.get(null);
    }
}
