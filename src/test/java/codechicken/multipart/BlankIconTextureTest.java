package codechicken.multipart;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.awt.image.BufferedImage;
import java.io.InputStream;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;

/**
 * The multipart block names its texture after CodeChickenLib's blank icon, which is a synthetic texture called
 * {@code blank_16}. Tools that resolve a block's icon name to a file - GTNH-Web-Map, for one - look for that name
 * inside the mod jar, so the jar ships a transparent one. CodeChickenLib still replaces the atlas entry with its own
 * blank icon in game, so the file only exists for those tools.
 */
class BlankIconTextureTest {

    private static final String PATH = "/assets/minecraft/textures/blocks/blank_16.png";

    @Test
    void theBlankIconIsAShippedTransparentSixteenPixelTexture() throws Exception {
        try (InputStream in = BlankIconTextureTest.class.getResourceAsStream(PATH)) {
            assertNotNull(in, PATH + " is missing from the jar");

            BufferedImage image = ImageIO.read(in);
            assertNotNull(image, PATH + " is not a readable image");
            assertEquals(16, image.getWidth());
            assertEquals(16, image.getHeight());
            for (int y = 0; y < image.getHeight(); y++) {
                for (int x = 0; x < image.getWidth(); x++) {
                    assertEquals(0, image.getRGB(x, y) >>> 24, "pixel " + x + "," + y + " is not transparent");
                }
            }
        }
    }
}
