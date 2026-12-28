package demo.town;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.imageio.ImageIO;
import tools.jackson.databind.ObjectMapper;

/** What is known about each house, and which one is at a place of the picture. */
final class Houses {

    /** @param height of the roof in meters, measured @param area in square meters @param old on the map of the 1820s: 0 no house found, 1 stone, 2 wood, 3 only on a part of the place */
    public record House(String address, String name, double height, int area, int old) {
    }

    public record Line(String when, String what) {
    }

    /** @param number its number on the old map, which is still in use, or 0 @param since the time of the journey when it can be read */
    public record Story(String key, String name, String address, int number, double x, double y, double since, String link, List<Line> lines) {
    }

    /** @param today the house that stands here today, if any @param old how the house of the old map is built here: 0 none, 1 stone, 2 wood */
    record Found(House today, int old, Story story, double x, double y, double z) {
    }

    /** A place in the picture, from 0 to 1. */
    public record Pin(String key, String name, double x, double y) {
    }

    private static final int SIDE = Valley.SIDE, HALF = SIDE / 2;

    private final Land land;
    private final House[] houses;
    private final List<Story> stories;
    private final Map<Integer, Story> told = new HashMap<>();
    private final int[] ids, kinds;

    Houses(Land land) {
        this.land = land;
        var json = new ObjectMapper();
        try (var in = Houses.class.getResourceAsStream("/data/houses.json"); var more = Houses.class.getResourceAsStream("/data/stories.json")) {
            houses = json.readValue(in, House[].class);
            stories = List.of(json.readValue(more, Story[].class));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        ids = numbers("houses.png", 0);
        kinds = numbers("old.png", 1);
        for (var story : stories) {
            told.put(near(story.x, story.y), story);
        }
        told.remove(0);
    }

    private static int[] numbers(String name, int band) {
        try (var in = Houses.class.getResourceAsStream("/data/" + name)) {
            BufferedImage image = ImageIO.read(in);
            return image.getRaster().getSamples(0, 0, SIDE, SIDE, band, (int[]) null);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    List<Story> stories() {
        return stories;
    }

    House house(int id) {
        return houses[id];
    }

    int count() {
        return houses.length - 1;
    }

    private static int cell(double x, double y) {
        return Math.clamp((int) (HALF - y), 0, SIDE - 1) * SIDE + Math.clamp((int) (x + HALF), 0, SIDE - 1);
    }

    /** The middle of a house can be a courtyard. */
    private int near(double x, double y) {
        for (int r = 0; r < 25; r++) {
            for (int a = 0; a < 16; a++) {
                int id = ids[cell(x + r * Math.cos(a * Math.PI / 8), y + r * Math.sin(a * Math.PI / 8))];
                if (id > 0) {
                    return id;
                }
            }
        }
        return 0;
    }

    private double stands(int cell, float[] view) {
        return Valley.tall(land.things().get(cell), view[17], view[34]);
    }

    /** Follows the ray through a place of the picture, as the GPU does. @param view the numbers of the picture @return null if there is no house */
    Found look(float[] view, double u, double v) {
        double right = (u - 0.5) * Valley.WIDTH / view[12], up = ((0.5 - v) * Valley.HEIGHT + view[13]) / view[12];
        double[] d = new double[3];
        double size = 0;
        for (int i = 0; i < 3; i++) {
            d[i] = view[9 + i] + right * view[3 + i] + up * view[6 + i];
            size += d[i] * d[i];
        }
        size = Math.sqrt(size);
        for (double t = 1; t < 5000; t += 0.4) {
            double x = view[0] + t * d[0] / size, y = view[1] + t * d[1] / size, z = view[2] + t * d[2] / size;
            if (Math.abs(x) > HALF - 2 || Math.abs(y) > HALF - 2) {
                continue;
            }
            int cell = cell(x, y);
            if (z <= land.ground().get(cell) + stands(cell, view)) {
                return at(cell, view, x, y, z);
            }
        }
        return null;
    }

    private Found at(int cell, float[] view, double x, double y, double z) {
        int best = -1;
        for (int j = -1; j <= 1; j++) {
            for (int i = -1; i <= 1; i++) {
                int c = cell + j * SIDE + i;
                if ((ids[c] > 0 || kinds[c] > 0 && view[34] > 0.5) && stands(c, view) > 1.5 && (best < 0 || stands(c, view) > stands(best, view))) {
                    best = c;
                }
            }
        }
        if (best < 0) {
            return null;
        }
        int id = ids[best];
        return new Found(id > 0 ? houses[id] : null, kinds[best] / 100, told.get(id), x, y, z);
    }

    Found of(Story story, float[] view) {
        int id = near(story.x, story.y);
        return new Found(id > 0 ? houses[id] : null, 0, story, story.x, story.y, roof(story.x, story.y, view));
    }

    private double roof(double x, double y, float[] view) {
        int cell = cell(x, y);
        double most = 0;
        for (int j = -4; j <= 4; j++) {
            for (int i = -4; i <= 4; i++) {
                int c = cell + j * SIDE + i;
                if (ids[c] == ids[cell]) { // not the neighbor's roof
                    most = Math.max(most, stands(c, view));
                }
            }
        }
        return land.ground().get(cell) + most;
    }

    /** The stories that can be read now. */
    List<Pin> pins(float[] view, double time) {
        return stories.stream().filter(s -> time >= s.since).map(s -> pin(s.key, s.name, s.x, s.y, roof(s.x, s.y, view) + 6, view)).filter(p -> p != null).toList();
    }

    /** @return null if the place is not in the picture */
    static Pin pin(String key, String name, double x, double y, double z, float[] view) {
        double[] d = {x - view[0], y - view[1], z - view[2]};
        double right = 0, up = 0, ahead = 0;
        for (int i = 0; i < 3; i++) {
            right += d[i] * view[3 + i];
            up += d[i] * view[6 + i];
            ahead += d[i] * view[9 + i];
        }
        if (ahead < 5) {
            return null;
        }
        double u = 0.5 + view[12] * right / ahead / Valley.WIDTH, v = 0.5 + (view[13] - view[12] * up / ahead) / Valley.HEIGHT;
        return u < 0 || v < 0 || u > 1 || v > 1 ? null : new Pin(key, name, u, v);
    }
}
