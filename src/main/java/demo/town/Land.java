package demo.town;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.UncheckedIOException;
import javax.imageio.ImageIO;
import uk.ac.manchester.tornado.api.types.arrays.FloatArray;
import uk.ac.manchester.tornado.api.types.arrays.IntArray;

/** What is known about the town: measured heights, an aerial photo, the outlines of the houses, the map of the 1820s, and the engraving. The map follows the photo in the same array. tools/prepare.py made the files. */
record Land(FloatArray ground, IntArray things, IntArray photo, FloatArray far, IntArray farPhoto, FloatArray sheet, FloatArray skyline) {

    static Land read() {
        var white = whites(image("wening.jpg"));
        return new Land(heights("ground.png"), houses(), colors("photo.jpg", "map.jpg"), heights("far.png"), colors("far.jpg", "farmap.jpg"), white, skyline(white));
    }

    private static BufferedImage image(String name) {
        try (var in = Land.class.getResourceAsStream("/data/" + name)) {
            return ImageIO.read(in);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static FloatArray heights(String name) {
        var raster = image(name).getRaster();
        int w = raster.getWidth(), h = raster.getHeight();
        var all = new FloatArray(w * h);
        var row = new int[w];
        for (int y = 0; y < h; y++) {
            raster.getSamples(0, y, w, 1, 0, row);
            for (int x = 0; x < w; x++) {
                all.set(y * w + x, 400 + row[x] / 50f);
            }
        }
        return all;
    }

    /** Red, green, blue: one picture after the other. */
    private static IntArray colors(String... names) {
        IntArray all = null;
        for (int n = 0; n < names.length; n++) {
            var image = image(names[n]);
            int w = image.getWidth(), h = image.getHeight();
            all = all == null ? new IntArray(names.length * w * h) : all;
            var row = new int[w];
            for (int y = 0; y < h; y++) {
                image.getRGB(0, y, w, 1, row, 0, w);
                for (int x = 0; x < w; x++) {
                    all.set((n * h + y) * w + x, row[x] & 0xffffff);
                }
            }
        }
        return all;
    }

    /** The height is in the lowest bits, then the distance, whether it is a house, and the height of a house on the old map. */
    private static IntArray houses() {
        var all = colors("things.png");
        var old = colors("old.png");
        for (int i = 0; i < all.getSize(); i++) {
            int c = all.get(i);
            all.set(i, (c >> 16) | c & 0xff00 | (c & 1) << 16 | (old.get(i) >> 16) << 17);
        }
        return all;
    }

    private static FloatArray whites(BufferedImage image) {
        int w = image.getWidth(), h = image.getHeight();
        var all = new FloatArray(w * h);
        var row = new int[w];
        for (int y = 0; y < h; y++) {
            image.getRaster().getSamples(0, y, w, 1, 0, row);
            for (int x = 0; x < w; x++) {
                all.set(y * w + x, row[x] / 255f);
            }
        }
        return all;
    }

    /** The first dark place below the clouds, for each column of the sheet. The spire of the church reaches higher than the lowest cloud. */
    private static FloatArray skyline(FloatArray white) {
        var line = new FloatArray(Valley.SHEET_W);
        for (int x = 0; x < Valley.SHEET_W; x++) {
            int y = Math.min(384, 234 + 8 * Math.abs(x - 734));
            while (y < 640 && white.get(y * Valley.SHEET_W + x) > 0.5f) {
                y++;
            }
            line.set(x, y - 1);
        }
        return line;
    }
}
