package demo.town;

import io.quarkus.runtime.ShutdownEvent;
import io.quarkus.runtime.StartupEvent;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Singleton;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;

/** Travels through time. Only one thread talks to the GPU. */
@Singleton
public class Show {

    private static final Logger LOG = Logger.getLogger("Town");

    /** What the visitor did since the last picture. @param play from the start, or stop @param at seconds of the journey @param turn degrees: around, and up @param move part of the picture's height: to the right, and up @param zoom times as near @param go a place @param look at a place of the picture, from 0 to 1 @param story the key of one @param close the house */
    public record Wish(Boolean play, Double at, double[] turn, double[] move, Double zoom, String go, double[] look, String story, Boolean close) {
    }

    /** @param at seconds of the journey, of so many @param free the visitor has taken the camera @param took milliseconds for the last picture @param pins houses with a story @param found the house that the visitor looks at @param mark where that is */
    public record State(double at, double of, double time, boolean playing, boolean free, double took, String gpu, List<Houses.Pin> pins, Houses.Found found, Houses.Pin mark) {
    }

    record Frame(State state, byte[] picture) {
    }

    @ConfigProperty(name = "quarkus.http.port")
    int port;

    private final ExecutorService one = Executors.newSingleThreadExecutor(Thread.ofPlatform().daemon().name("gpu").factory());
    private volatile String trouble;
    private volatile boolean ready;
    private Painter painter;
    private String gpu;
    private double at, goal;
    private boolean playing;
    private Journey free, wanted; // the visitor's camera, and where it goes
    private long last;
    private Houses.Found found;

    void start(@Observes StartupEvent event) {
        one.submit(() -> {
            try {
                painter = new Painter();
                painter.paint(Journey.SHEET);
                gpu = Painter.gpu();
                ready = true;
                LOG.infof("Ready: http://localhost:%d", port);
            } catch (Throwable e) {
                trouble = "The GPU does not work: " + e.getMessage();
                LOG.error(trouble, e);
            }
        });
    }

    boolean ready() {
        return ready;
    }

    String doing() {
        return trouble == null ? "Unrolling the old sheet" : trouble;
    }

    Frame frame(Wish wish) throws Exception {
        return one.submit(() -> {
            long now = System.nanoTime();
            double seconds = Math.min(0.1, (now - last) / 1e9);
            last = now;
            if (wish != null) {
                obey(wish);
            }
            var where = step(seconds);
            long start = System.nanoTime();
            var picture = painter.paint(where);
            double took = (System.nanoTime() - start) / 1e6;
            var view = painter.numbers();
            var mark = found == null || found.story() != null ? null : Houses.pin("", "", found.x(), found.y(), found.z(), view);
            return new Frame(new State(at, Journey.LONG, where.time(), playing, free != null, took, gpu, painter.houses().pins(view, where.time()), found, mark), picture);
        }).get();
    }

    private void obey(Wish wish) {
        var houses = painter.houses();
        if (Boolean.TRUE.equals(wish.close)) {
            found = null;
        }
        if (wish.look != null && wish.look.length == 2) {
            found = houses.look(painter.numbers(), wish.look[0], wish.look[1]);
            playing &= found == null; // time to read
        }
        if (wish.story != null) {
            found = houses.stories().stream().filter(s -> s.key().equals(wish.story)).findFirst().map(s -> houses.of(s, painter.numbers())).orElse(null);
            goal = at;
            playing = false;
        }
        if (wish.play != null) {
            playing = wish.play;
            if (playing) {
                wanted = free = null;
                found = null;
                at = goal = at > Journey.LONG - 0.5 ? 0 : at;
            }
        }
        if (wish.at != null) {
            playing = false;
            found = null; // it may not stand at another time
            goal = Math.clamp(wish.at, 0, Journey.LONG);
        }
        if (wish.turn == null && wish.move == null && wish.zoom == null && wish.go == null) {
            return;
        }
        playing = false;
        if (free == null) {
            wanted = free = Journey.after(at);
        }
        var w = wanted;
        if (wish.go != null) {
            wanted = switch (wish.go) {
                case "wening" -> Journey.SHEET;
                case "above" -> new Journey(0, -40, 455, 0, 72, 1300, 1150, 0, 0);
                case "square" -> new Journey(22, -120, 456, 162, 27, 430, 1100, 30, 0);
                default -> w;
            };
            return;
        }
        double yaw = w.yaw(), pitch = w.pitch(), x = w.x(), y = w.y(), away = w.away();
        if (wish.turn != null) {
            yaw += wish.turn[0];
            pitch = Math.clamp(pitch + wish.turn[1], 2, 88);
        }
        if (wish.zoom != null) {
            away = Math.clamp(away / wish.zoom, 150, 1900);
        }
        if (wish.move != null) {
            double a = Math.toRadians(yaw), size = away * Valley.HEIGHT / w.focal();
            x += size * (wish.move[0] * Math.cos(a) + wish.move[1] * Math.sin(a));
            y += size * (wish.move[1] * Math.cos(a) - wish.move[0] * Math.sin(a));
        }
        wanted = new Journey(Math.clamp(x, -1100, 1100), Math.clamp(y, -1100, 1100), w.z(), yaw, pitch, away, w.focal(), w.shift(), 0);
    }

    private Journey step(double seconds) {
        if (playing) {
            goal = at = Math.min(Journey.LONG, at + seconds);
            playing = at < Journey.LONG;
        } else {
            at = Math.abs(goal - at) < 0.01 ? goal : at + (goal - at) * (1 - Math.exp(-seconds * 7));
        }
        var now = Journey.after(at);
        if (free == null) {
            return now;
        }
        var next = free.toward(wanted, 1 - Math.exp(-seconds * 5));
        double left = Math.abs(next.away() / wanted.away() - 1) + Math.hypot(next.x() - wanted.x(), next.y() - wanted.y()) / 100 + Math.abs(Math.IEEEremainder(next.yaw() - wanted.yaw(), 360)) + Math.abs(next.pitch() - wanted.pitch());
        free = left < 0.01 ? wanted : next;
        return free.in(now.time());
    }

    void stop(@Observes ShutdownEvent event) throws InterruptedException {
        one.submit(() -> {
            if (painter != null) {
                painter.close();
            }
        });
        one.shutdown();
        one.awaitTermination(5, TimeUnit.SECONDS);
    }
}
