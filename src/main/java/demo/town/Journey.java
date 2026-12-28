package demo.town;

/** Where the camera is, and which time it is: 0 is 1721, 1 the 1820s, 2 today. */
record Journey(double x, double y, double z, double yaw, double pitch, double away, double focal, double shift, double time) {

    /** Where Michael Wening probably stood. Eight places in his picture and on the map of the 1820s fit from here: the abbey, the church, the castle, the south end of the square, and the four corners of the pond. A ninth, the north end of the square, does not. His height is an estimate. */
    static final double[] WENING = {-588, -187, 465};
    static final double YAW = 72.6, FOCAL = 1753 * 1.2, HORIZON = 412 * 1.2, HOUSES = 540; // degrees from north, pixels of the sheet, meters
    private static final double SCALE = 1500.0 / Valley.SHEET_W;

    /** The whole sheet fills the picture. */
    static final Journey SHEET = at(WENING, YAW, 0, HOUSES, FOCAL * SCALE, (HORIZON - Valley.SHEET_H / 2.0) * SCALE - 42, 0);

    /** Seconds, and where the camera is then. */
    private static final double[] WHEN = {0, 4, 13, 21, 30, 38, 48, 58, 66};
    private static final Journey[] WHERE = {SHEET, SHEET,
        new Journey(-75, -60, 462, 66, 10, 340, 1100, 0, 0.35),
        new Journey(-50, -80, 460, 48, 19, 430, 1150, 0, 0.55),
        new Journey(5, -90, 456, 24, 44, 720, 1200, 0, 1),
        new Journey(15, -110, 456, 4, 33, 620, 1200, 20, 1.18),
        new Journey(0, -60, 456, -14, 27, 820, 1200, 20, 1.55),
        new Journey(10, -60, 455, -28, 22, 930, 1150, 60, 1.88),
        new Journey(10, -40, 455, -40, 15, 760, 1100, 90, 2)};
    static final double LONG = WHEN[WHEN.length - 1];

    private static Journey at(double[] eye, double yaw, double pitch, double away, double focal, double shift, double time) {
        double a = Math.toRadians(yaw);
        return new Journey(eye[0] + away * Math.sin(a), eye[1] + away * Math.cos(a), eye[2], yaw, pitch, away, focal, shift, time);
    }

    static Journey after(double seconds) {
        int i = 0;
        while (i < WHEN.length - 2 && seconds >= WHEN[i + 1]) {
            i++;
        }
        double f = Math.clamp((seconds - WHEN[i]) / (WHEN[i + 1] - WHEN[i]), 0, 1);
        return WHERE[i].toward(WHERE[i + 1], f * f * (3 - 2 * f));
    }

    Journey toward(Journey o, double f) {
        double turn = Math.IEEEremainder(o.yaw - yaw, 360);
        return new Journey(x + (o.x - x) * f, y + (o.y - y) * f, z + (o.z - z) * f, yaw + turn * f, pitch + (o.pitch - pitch) * f, away * Math.pow(o.away / away, f), focal + (o.focal - focal) * f, shift + (o.shift - shift) * f, time + (o.time - time) * f);
    }

    Journey in(double other) {
        return new Journey(x, y, z, yaw, pitch, away, focal, shift, other);
    }

    static double smooth(double from, double to, double v) {
        double f = Math.clamp((v - from) / (to - from), 0, 1);
        return f * f * (3 - 2 * f);
    }

    /** How much of the picture is only the sheet. */
    double sheet() {
        return 1 - smooth(0.005, 0.10, time);
    }

    /** How far his pond and his houses are pulled to their real places and sizes. */
    double real() {
        return smooth(0.09, 0.30, time);
    }

    /** How much of Wening's houses still stands. */
    double drawn() {
        return 1 - smooth(0.52, 0.72, time);
    }

    /** How much of the land is the map of the 1820s. */
    double map() {
        return smooth(0.54, 0.82, time) * (1 - smooth(1.5, 1.8, time));
    }

    /** How high the houses of the map stand. */
    double old() {
        return smooth(0.72, 0.98, time) * (1 - smooth(1.2, 1.36, time));
    }

    /** The houses of today stand up to so many meters from the square. */
    double reach() {
        return time < 1.2 ? 0 : 2400 * Math.pow((time - 1.2) / 0.68, 1.7);
    }

    double ink() {
        return 1 - smooth(0.56, 0.86, time);
    }

    /** @return the numbers that Valley wants, with the ground below the camera so that it stays above */
    float[] view(double floor, int pictures) {
        double a = Math.toRadians(yaw), p = Math.toRadians(pitch);
        double[] ahead = {Math.sin(a) * Math.cos(p), Math.cos(a) * Math.cos(p), -Math.sin(p)}, right = {Math.cos(a), -Math.sin(a), 0};
        double[] up = {right[1] * ahead[2], -right[0] * ahead[2], right[0] * ahead[1] - right[1] * ahead[0]};
        double[] eye = eye();
        double s = 1 / Math.sqrt(0.55 * 0.55 + 0.62 * 0.62 + 0.62 * 0.62), w = Math.toRadians(YAW);
        double[] all = {eye[0], eye[1], Math.max(eye[2], floor), right[0], right[1], right[2], up[0], up[1], up[2], ahead[0], ahead[1], ahead[2], focal, shift,
            pictures == 0 ? 0 : part(pictures, 2) - 0.5, pictures == 0 ? 0 : part(pictures, 3) - 0.5, pictures, reach(), sheet(), drawn(), ink(),
            WENING[0], WENING[1], WENING[2], Math.sin(w), Math.cos(w), FOCAL, HORIZON, HOUSES, -0.62 * s, -0.55 * s, 0.62 * s, real(), map(), old()};
        var view = new float[Valley.VIEW];
        for (int i = 0; i < view.length; i++) {
            view[i] = (float) all[i];
        }
        return view;
    }

    double[] eye() {
        double a = Math.toRadians(yaw), p = Math.toRadians(pitch);
        return new double[] {x - away * Math.sin(a) * Math.cos(p), y - away * Math.cos(a) * Math.cos(p), z + away * Math.sin(p)};
    }

    /** Numbers between 0 and 1 that are spread well. */
    private static double part(int i, int base) {
        double f = 1, all = 0;
        for (; i > 0; i /= base) {
            f /= base;
            all += f * (i % base);
        }
        return all;
    }
}
