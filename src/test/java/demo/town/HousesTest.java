package demo.town;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class HousesTest {

    private final Houses houses = new Houses(Land.read());

    private static float[] view(double time) {
        return new Journey(0, -60, 456, 24, 45, 700, 1200, 0, time).view(0, 0);
    }

    @Test
    void aClickOnAPinFindsItsHouse() {
        var view = new Journey(20, -190, 456, 0, 88, 1100, 1200, 0, 2).view(0, 0); // from above, where no tree hides a house
        int seen = 0;
        for (var story : houses.stories()) {
            var there = houses.of(story, view);
            assertNotNull(there.today(), story.name());
            var pin = Houses.pin(story.key(), "", there.x(), there.y(), there.z(), view);
            if (pin == null || story.key().equals("castle")) { // the middle of the castle is a courtyard
                continue;
            }
            seen++;
            var found = houses.look(view, pin.x(), pin.y());
            assertNotNull(found, story.name());
            assertEquals(there.today(), found.today(), story.name());
            assertEquals(story, found.story(), story.name());
        }
        assertTrue(seen == 8, "only " + seen);
    }

    @Test
    void theAddressesBelongToTheStories() {
        for (var story : houses.stories()) {
            var today = houses.of(story, view(2)).today();
            if (!today.address().isEmpty()) {
                assertEquals(story.address(), today.address(), story.name());
            }
        }
    }

    @Test
    void aHouseOfTheMapSaysHowItIsBuilt() {
        var view = view(1);
        var inn = houses.stories().stream().filter(s -> s.key().equals("inn")).findFirst().orElseThrow();
        var there = houses.of(inn, view);
        var at = Houses.pin("", "", there.x(), there.y(), there.z(), view);
        assertEquals(1, houses.look(view, at.x(), at.y()).old(), "the inn is red, so stone");
    }

    @Test
    void theHousesOfTheOldMapAreGoneToday() {
        var view = view(2);
        for (double u = 0.02; u < 1; u += 0.02) {
            for (double v = 0.02; v < 1; v += 0.02) {
                var found = houses.look(view, u, v);
                assertTrue(found == null || found.today() != null);
            }
        }
    }

    @Test
    void theSkyIsNoHouse() {
        assertNull(houses.look(new Journey(0, 0, 460, 0, 5, 700, 1200, 0, 2).view(0, 0), 0.5, 0.01));
        assertEquals(4028, houses.count());
    }
}
