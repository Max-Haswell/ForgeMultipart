package codechicken.multipart;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Field;

import net.minecraft.entity.Entity;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;
import net.minecraft.world.WorldProvider;
import net.minecraft.world.WorldProviderSurface;
import net.minecraft.world.chunk.IChunkProvider;
import net.minecraft.world.storage.ISaveHandler;
import net.minecraft.world.storage.SaveHandlerMP;

import org.junit.jupiter.api.Test;

/**
 * A client that joins a server gets a client world, whose save handler is a {@link SaveHandlerMP}: it is not a
 * {@code SaveHandler} and it has no world directory. The tick scheduler used to cast the handler, so joining a server
 * crashed the client with a {@code ClassCastException} before the world was shown.
 */
class TickSchedulerClientWorldTest {

    @Test
    void aClientWorldLoadsWithoutASaveDirectory() throws Exception {
        TickScheduler.WorldTickScheduler scheduler = new TickScheduler.WorldTickScheduler(clientWorld());

        assertDoesNotThrow(scheduler::load);
        // Without a file the scheduler starts from the world clock, exactly as for a world that never saved.
        assertEquals(42L, scheduler.saveTag().getLong("schedTime"));
    }

    @Test
    void aClientWorldSavesNothing() throws Exception {
        TickScheduler.WorldTickScheduler scheduler = new TickScheduler.WorldTickScheduler(clientWorld());

        assertDoesNotThrow(scheduler::save);
    }

    @Test
    void onlyAServerWorldKeepsScheduledTicksInTheWorldSave() throws Exception {
        ClientWorld world = clientWorld();
        assertFalse(new TickScheduler.WorldTickScheduler(world).persists());

        world.isRemote = false;
        assertTrue(new TickScheduler.WorldTickScheduler(world).persists());
    }

    private static ClientWorld clientWorld() throws Exception {
        ClientWorld world = allocateInstance(ClientWorld.class);
        world.isRemote = true;
        world.provider = new WorldProviderSurface();
        world.provider.dimensionId = 0;
        return world;
    }

    private static <T> T allocateInstance(Class<T> type) throws Exception {
        Class<?> unsafe = Class.forName("sun.misc.Unsafe");
        Field field = unsafe.getDeclaredField("theUnsafe");
        field.setAccessible(true);
        return (T) unsafe.getMethod("allocateInstance", Class.class).invoke(field.get(null), type);
    }

    /** Allocated without its constructor, which needs a running game. */
    private static final class ClientWorld extends World {

        private ClientWorld() {
            super(null, null, (WorldProvider) null, null, null);
        }

        @Override
        public ISaveHandler getSaveHandler() {
            return new SaveHandlerMP();
        }

        @Override
        public long getTotalWorldTime() {
            return 42L;
        }

        @Override
        public TileEntity getTileEntity(int x, int y, int z) {
            return null;
        }

        @Override
        protected IChunkProvider createChunkProvider() {
            return null;
        }

        @Override
        protected int func_152379_p() {
            return 0;
        }

        @Override
        public Entity getEntityByID(int id) {
            return null;
        }
    }
}
