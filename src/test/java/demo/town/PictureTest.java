package demo.town;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

/** Draws the journey. With -Dpictures=folder it also keeps the pictures. */
class PictureTest {

    @Test
    void thePicturesOfTheJourney() throws Exception {
        Main.prepareGpu();
        try (var painter = new Painter()) {
            for (int second : new int[] {0, 7, 9, 13, 17, 21, 25, 30, 38, 42, 45, 48, 53, 58, 66}) {
                var now = Journey.after(second);
                byte[] picture = painter.paint(now);
                long start = System.nanoTime();
                for (int i = 0; i < 10; i++) {
                    picture = painter.paint(now);
                }
                System.out.printf("after %d s: %.1f ms%n", second, (System.nanoTime() - start) / 1e7);
                assertTrue(spread(picture) > 15, "a picture at " + second);
                keep(picture, "at" + second);
            }
        }
    }

    private static double spread(byte[] picture) {
        double sum = 0, squares = 0;
        int n = picture.length / 4;
        for (int i = 0; i < n; i++) {
            int g = picture[4 * i + 1] & 255;
            sum += g;
            squares += g * g;
        }
        return Math.sqrt(squares / n - sum / n * (sum / n));
    }

    private static void keep(byte[] picture, String name) throws Exception {
        String folder = System.getProperty("pictures", "");
        if (folder.isBlank()) {
            return;
        }
        var image = new BufferedImage(Valley.WIDTH, Valley.HEIGHT, BufferedImage.TYPE_INT_RGB);
        var pixels = ByteBuffer.wrap(picture).order(ByteOrder.BIG_ENDIAN).asIntBuffer();
        for (int i = 0; i < pixels.capacity(); i++) {
            image.setRGB(i % Valley.WIDTH, i / Valley.WIDTH, pixels.get(i) >>> 8);
        }
        Files.createDirectories(Path.of(folder));
        ImageIO.write(image, "png", Path.of(folder, name + ".png").toFile());
        assertEquals(Valley.WIDTH * Valley.HEIGHT, pixels.capacity());
    }
}
