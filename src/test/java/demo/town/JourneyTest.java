package demo.town;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

class JourneyTest {

    @Test
    void itBeginsWhereWeningStoodAndEndsToday() {
        assertArrayEquals(Journey.WENING, Journey.after(0).eye(), 1e-6);
        assertEquals(1, Journey.after(0).sheet());
        assertEquals(0, Journey.after(0).reach());
        var end = Journey.after(Journey.LONG);
        assertEquals(2, end.time());
        assertEquals(0, end.sheet() + end.drawn() + end.ink() + end.map() + end.old());
        assertTrue(end.reach() > 2300, "all houses stand");
        for (double s = 0; s < Journey.LONG; s += 0.1) {
            assertTrue(Journey.after(s + 0.1).time() >= Journey.after(s).time());
        }
    }

    @Test
    void theMapHasItsOwnTime() {
        var then = Journey.after(30);
        assertEquals(1, then.time());
        assertEquals(1, then.map());
        assertEquals(1, then.old());
        assertEquals(0, then.sheet() + then.drawn() + then.ink() + then.reach());
    }

    /** What he drew, in pixels of the sheet, and where it is on the map of the 1820s, in meters. */
    @Test
    void weningSawTheTownFromHere() {
        double[][] places = {{-88, 135, 600}, {-62, 114, 732}, {25, 44, 1122}, {75, -285, 2220}, {-102, -50, 1260}, {-100, -232, 2028}, {-155, -260, 2286}, {-155, -65, 1272}};
        double a = Math.toRadians(Journey.YAW);
        for (double[] p : places) {
            double dx = p[0] - Journey.WENING[0], dy = p[1] - Journey.WENING[1];
            double u = Valley.SHEET_W / 2.0 + Journey.FOCAL * (dx * Math.cos(a) - dy * Math.sin(a)) / (dx * Math.sin(a) + dy * Math.cos(a));
            assertEquals(p[2], u, 60, "a place at " + p[0] + ", " + p[1]);
        }
    }

    @Test
    void hisPondLiesOnThePondOfTheMap() {
        double[][] corners = {{-102, -50, 1260, 663.6}, {-100, -232, 2028, 672}, {-155, -260, 2286, 801.6}, {-155, -65, 1272, 816}};
        for (double[] c : corners) {
            double w = 1 + Valley.W_X * c[0] + Valley.W_Y * c[1];
            assertEquals(c[2], (Valley.U + Valley.U_X * c[0] + Valley.U_Y * c[1]) / w, 1);
            assertEquals(c[3], (Valley.V + Valley.V_X * c[0] + Valley.V_Y * c[1]) / w, 1);
        }
    }

    @Test
    void theNarratorHasTimeForEachLine() throws Exception {
        JsonNode lines;
        try (var in = Journey.class.getResourceAsStream("/META-INF/resources/voice/lines.json")) {
            lines = new ObjectMapper().readTree(in);
        }
        double free = 0;
        var ids = new java.util.HashSet<String>();
        for (var line : lines) {
            String id = line.get("id").asString();
            ids.add(id);
            assertTrue(Journey.class.getResource("/META-INF/resources/voice/" + id + ".mp3") != null, id);
            if (line.has("at")) {
                double at = line.get("at").asDouble();
                assertTrue(at > free, id + " comes too early");
                free = at + line.get("seconds").asDouble();
            }
        }
        for (var story : new Houses(Land.read()).stories()) {
            assertTrue(ids.contains(story.key()), story.key());
        }
    }
}
