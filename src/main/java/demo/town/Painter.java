package demo.town;

import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.util.List;
import uk.ac.manchester.tornado.api.GridScheduler;
import uk.ac.manchester.tornado.api.KernelContext;
import uk.ac.manchester.tornado.api.TaskGraph;
import uk.ac.manchester.tornado.api.TornadoExecutionPlan;
import uk.ac.manchester.tornado.api.WorkerGrid1D;
import uk.ac.manchester.tornado.api.enums.DataTransferMode;
import uk.ac.manchester.tornado.api.exceptions.TornadoExecutionPlanException;
import uk.ac.manchester.tornado.api.types.arrays.FloatArray;
import uk.ac.manchester.tornado.api.types.arrays.IntArray;

/** Has the GPU draw the pictures. */
final class Painter implements AutoCloseable {

    private static final int PIXELS = Valley.WIDTH * Valley.HEIGHT, LOCAL = 64, ENOUGH = 48;

    private final Land land = Land.read();
    private final Houses houses = new Houses(land);
    private final FloatArray view = new FloatArray(Valley.VIEW);
    private final IntArray picture = new IntArray(PIXELS);
    private final TornadoExecutionPlan plan;
    private Journey before;
    private int pictures;
    private byte[] ready;
    private float[] numbers;

    Painter() {
        var top = new FloatArray(Valley.SIDE * Valley.SIDE);
        var small = new FloatArray(Valley.SMALL * Valley.SMALL);
        var big = new FloatArray(Valley.BIG * Valley.BIG);
        var light = new FloatArray(3 * PIXELS);
        var depth = new FloatArray(PIXELS);
        var sum = new FloatArray(3 * PIXELS);
        var graph = new TaskGraph("town")
                .transferToDevice(DataTransferMode.FIRST_EXECUTION, land.ground(), land.things(), land.photo(), land.far(), land.farPhoto(), land.sheet(), land.skyline(), top, small, big, light, depth, sum)
                .transferToDevice(DataTransferMode.EVERY_EXECUTION, view)
                .task("build", Valley::build, new KernelContext(), view, land.ground(), land.things(), top)
                .task("small", Valley::highest, new KernelContext(), top, small, Valley.SIDE, Valley.SMALL, 8)
                .task("big", Valley::highest, new KernelContext(), small, big, Valley.SMALL, Valley.BIG, 8)
                .task("draw", Valley::draw, new KernelContext(), view, top, small, big, land.ground(), land.things(), land.photo(), land.far(), land.farPhoto(), land.sheet(), land.skyline(), light, depth)
                .task("develop", Valley::develop, new KernelContext(), view, light, depth, sum, picture)
                .transferToHost(DataTransferMode.EVERY_EXECUTION, picture);
        var grids = new GridScheduler();
        threads(grids, "town.build", Valley.SIDE * Valley.SIDE);
        threads(grids, "town.small", Valley.SMALL * Valley.SMALL);
        threads(grids, "town.big", Valley.BIG * Valley.BIG);
        for (String task : List.of("draw", "develop")) {
            threads(grids, "town." + task, PIXELS);
        }
        plan = new TornadoExecutionPlan(graph.snapshot());
        plan.withGridScheduler(grids);
    }

    private static void threads(GridScheduler grids, String task, int total) {
        var grid = new WorkerGrid1D((total + LOCAL - 1) / LOCAL * LOCAL);
        grid.setLocalWork(LOCAL, 1, 1);
        grids.addWorkerGrid(task, grid);
    }

    /** While nothing moves, each picture makes the edges smoother, until that is good enough. */
    byte[] paint(Journey now) {
        if (now.equals(before) && pictures >= ENOUGH) {
            return ready;
        }
        pictures = now.equals(before) ? pictures + 1 : 0;
        before = now;
        double[] eye = now.eye();
        numbers = now.view(ground(eye[0], eye[1]) + 3, pictures);
        for (int i = 0; i < numbers.length; i++) {
            view.set(i, numbers[i]);
        }
        plan.execute();
        ready = new byte[4 * PIXELS];
        MemorySegment.copy(picture.getSegment(), ValueLayout.JAVA_BYTE, 0, ready, 0, ready.length);
        return ready;
    }

    Houses houses() {
        return houses;
    }

    /** Where the last picture was seen from. */
    float[] numbers() {
        return numbers;
    }

    double ground(double x, double y) {
        int half = Valley.SIDE / 2;
        int cx = Math.clamp((int) (x + half), 0, Valley.SIDE - 1), cy = Math.clamp((int) (half - y), 0, Valley.SIDE - 1);
        return land.ground().get(cy * Valley.SIDE + cx);
    }

    static String gpu() {
        var device = TornadoExecutionPlan.getDevice(0, 0);
        return device.getPhysicalDevice().getDeviceName().strip() + ", " + device.getTornadoVMBackend().name();
    }

    @Override
    public void close() {
        try {
            plan.close();
        } catch (TornadoExecutionPlanException e) {
            throw new IllegalStateException(e);
        }
    }
}
