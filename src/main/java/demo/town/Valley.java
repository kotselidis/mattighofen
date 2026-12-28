package demo.town;

import uk.ac.manchester.tornado.api.KernelContext;
import uk.ac.manchester.tornado.api.math.TornadoMath;
import uk.ac.manchester.tornado.api.types.arrays.FloatArray;
import uk.ac.manchester.tornado.api.types.arrays.IntArray;

/** Draws the valley: for each pixel, where a ray from the eye meets the measured heights. Meters, x to the east, y to the north, z above the sea. */
final class Valley {

    static final int WIDTH = 1600, HEIGHT = 896;
    static final int SIDE = 3000, PHOTO = 2 * SIDE, SMALL = SIDE / 8, BIG = (SIDE + 63) / 64; // cells of 1, 0.5, 8 and 64 meters
    static final int FAR = 1400, CELL = 8; // the land around, and its meters per cell
    static final int SHEET_W = 2400, SHEET_H = 866; // the engraving
    /** Eye (0-2), right, up, ahead (3-11), focal length and how far the middle is moved down, in pixels (12, 13), how far the pixel is moved for smooth edges (14, 15), how many pictures are added up already (16), to how far from the square the houses stand (17), how much is still the sheet of 1721 (18), its houses (19), ink (20), Wening's eye (21-23), the way he looks: x, y (24, 25), his focal length in pixels of the sheet (26), the row of his horizon (27), how far away his houses are put up (28), the sun (29-31), how far his picture is pulled to the real sizes (32), how much is the map of the 1820s (33), how high its houses stand (34). */
    static final int VIEW = 35;
    /** From meters to pixels of the sheet: this puts the four corners of the pond on the map of the 1820s on the four corners of Wening's pond. */
    static final float U_X = 4.9876623f, U_Y = -4.3730800f, U = 1173.4925642f, V_X = 0.6364332f, V_Y = -0.5122466f, V = 504.5638349f, W_X = 0.0032678f, W_Y = -0.00068862f;
    /** The row of the sheet at the feet of the houses, their height above the sea, and how much too high he drew them. */
    static final float FEET = 640f, FOOT = 446f, TALL = 1.92f;
    private static final float HALF = SIDE / 2f, NEVER = 1e9f;

    private Valley() {
    }

    static float clamp(float v) {
        return TornadoMath.max(0f, TornadoMath.min(1f, v));
    }

    static float mix(float a, float b, float f) {
        return a + (b - a) * f;
    }

    static float smooth(float from, float to, float v) {
        float f = clamp((v - from) / (to - from));
        return f * f * (3f - 2f * f);
    }

    static float hash(int x, int y) {
        int h = x * 374761393 + y * 668265263;
        h = (h ^ (h >>> 13)) * 1274126177;
        return ((h ^ (h >>> 16)) & 0xffff) / 65536f;
    }

    /** How high a thing stands now. @param reach the houses of today stand up to so many meters from the square @param old how high the houses of the map stand */
    static float tall(int thing, float reach, float old) {
        float when = ((thing >> 8) & 255) * 8f;
        float grown = when < 1f ? 1f : smooth(0f, 60f, reach - when);
        return TornadoMath.max((thing & 255) * 0.25f * grown, ((thing >> 17) & 255) * 0.25f * old);
    }

    /** Lets the houses and trees stand as far as it is their time. In a thing: its height in quarter meters, meters from the square / 8, 1 for a house, and the height of a house on the old map. */
    static void build(KernelContext ctx, FloatArray view, FloatArray ground, IntArray things, FloatArray top) {
        int id = ctx.globalIdx;
        if (id < SIDE * SIDE) {
            top.set(id, ground.get(id) + tall(things.get(id), view.get(17), view.get(34)));
        }
    }

    /** The highest place in each block and right around it. */
    static void highest(KernelContext ctx, FloatArray from, FloatArray to, int wide, int blocks, int size) {
        int id = ctx.globalIdx;
        if (id < blocks * blocks) {
            int x = (id % blocks) * size;
            int y = (id / blocks) * size;
            float most = 0f;
            for (int j = -1; j <= size; j++) {
                for (int i = -1; i <= size; i++) {
                    int cx = TornadoMath.max(0, TornadoMath.min(wide - 1, x + i));
                    int cy = TornadoMath.max(0, TornadoMath.min(wide - 1, y + j));
                    most = TornadoMath.max(most, from.get(cy * wide + cx));
                }
            }
            to.set(id, most);
        }
    }

    /** @param x, y in cells, from the north-west corner */
    static float height(FloatArray map, int wide, float x, float y) {
        float gx = TornadoMath.max(0f, TornadoMath.min(wide - 1.01f, x - 0.5f));
        float gy = TornadoMath.max(0f, TornadoMath.min(wide - 1.01f, y - 0.5f));
        int ix = (int) gx;
        int iy = (int) gy;
        float fx = gx - ix;
        float fy = gy - iy;
        int at = iy * wide + ix;
        return (map.get(at) * (1f - fx) + map.get(at + 1) * fx) * (1f - fy) + (map.get(at + wide) * (1f - fx) + map.get(at + wide + 1) * fx) * fy;
    }

    /** How far it is to the edge of a block. */
    static float leave(float x, float y, float dx, float dy, float size) {
        float bx = TornadoMath.floor(x / size) * size;
        float by = TornadoMath.floor(y / size) * size;
        float tx = dx > 1e-6f ? (bx + size - x) / dx : (dx < -1e-6f ? (bx - x) / dx : NEVER);
        float ty = dy > 1e-6f ? (by + size - y) / dy : (dy < -1e-6f ? (by - y) / dy : NEVER);
        return TornadoMath.max(0f, TornadoMath.min(tx, ty)) + 0.02f;
    }

    /** Follows a ray over the inner square. @param fine how much a step may grow per meter of distance @return meters to what it meets, or minus the meters to where it leaves the square */
    static float march(FloatArray top, FloatArray small, FloatArray big, float ox, float oy, float oz, float dx, float dy, float dz, float from, float fine) {
        float x0 = ox + HALF;
        float y0 = HALF - oy;
        float ey = -dy;
        float flat = TornadoMath.max(0.02f, TornadoMath.sqrt(dx * dx + dy * dy));
        float t = from;
        float last = from;
        float found = 0f;
        int state = 0;
        for (int i = 0; i < 900 && state == 0; i++) {
            float x = x0 + t * dx;
            float y = y0 + t * ey;
            float z = oz + t * dz;
            if (x < 1f || y < 1f || x > SIDE - 1f || y > SIDE - 1f || (z > 620f && dz >= 0f)) {
                state = 2;
            } else {
                float out = leave(x, y, dx, ey, 64f);
                float low = TornadoMath.min(z, z + out * dz);
                if (low > big.get(((int) y / 64) * BIG + (int) x / 64)) {
                    t += out;
                    last = t;
                } else {
                    out = leave(x, y, dx, ey, 8f);
                    low = TornadoMath.min(z, z + out * dz);
                    if (low > small.get(((int) y / 8) * SMALL + (int) x / 8)) {
                        t += out;
                        last = t;
                    } else if (z <= height(top, SIDE, x, y)) {
                        state = 1;
                    } else {
                        last = t;
                        t += TornadoMath.max(0.35f, fine * t) / TornadoMath.max(flat, TornadoMath.abs(dz));
                    }
                }
            }
        }
        if (state == 1) {
            float a = last;
            float b = t;
            for (int k = 0; k < 6; k++) {
                float m = 0.5f * (a + b);
                if (oz + m * dz <= height(top, SIDE, x0 + m * dx, y0 + m * ey)) {
                    b = m;
                } else {
                    a = m;
                }
            }
            found = b;
        } else {
            found = -t;
        }
        return found;
    }

    /** Goes on over the land around. @return meters, or minus one for the sky */
    static float beyond(FloatArray far, float ox, float oy, float oz, float dx, float dy, float dz, float from) {
        float half = FAR * CELL / 2f;
        float x0 = (ox + half) / CELL;
        float y0 = (half - oy) / CELL;
        float t = from;
        float last = from;
        float found = -1f;
        int state = 0;
        for (int i = 0; i < 700 && state == 0; i++) {
            float x = x0 + t * dx / CELL;
            float y = y0 - t * dy / CELL;
            float z = oz + t * dz;
            if (x < 1f || y < 1f || x > FAR - 1f || y > FAR - 1f || (z > 760f && dz >= 0f)) {
                state = 2;
            } else if (z <= height(far, FAR, x, y)) {
                state = 1;
            } else {
                last = t;
                t += TornadoMath.max(5f, 0.004f * t);
            }
        }
        if (state == 1) {
            float a = last;
            float b = t;
            for (int k = 0; k < 5; k++) {
                float m = 0.5f * (a + b);
                if (oz + m * dz <= height(far, FAR, x0 + m * dx / CELL, y0 - m * dy / CELL)) {
                    b = m;
                } else {
                    a = m;
                }
            }
            found = b;
        }
        return found;
    }

    /** One color of a photo, as light. @param from where it begins @param shift 16 for red, 8 for green, 0 for blue */
    static float photo(IntArray map, int from, int wide, float x, float y, int shift) {
        float gx = TornadoMath.max(0f, TornadoMath.min(wide - 1.01f, x - 0.5f));
        float gy = TornadoMath.max(0f, TornadoMath.min(wide - 1.01f, y - 0.5f));
        int ix = (int) gx;
        int iy = (int) gy;
        float fx = gx - ix;
        float fy = gy - iy;
        int at = from + iy * wide + ix;
        float a = ((map.get(at) >> shift) & 255) * (1f - fx) + ((map.get(at + 1) >> shift) & 255) * fx;
        float b = ((map.get(at + wide) >> shift) & 255) * (1f - fx) + ((map.get(at + wide + 1) >> shift) & 255) * fx;
        float v = (a * (1f - fy) + b * fy) / 255f;
        return v * v;
    }

    /** How white the sheet is there, 0 to 1. Around it there is nothing: 1. */
    static float sheet(FloatArray sheet, float u, float v) {
        float white = 1f;
        if (u > 1f && v > 1f && u < SHEET_W - 2f && v < SHEET_H - 2f) {
            int ix = (int) u;
            int iy = (int) v;
            float fx = u - ix;
            float fy = v - iy;
            int at = iy * SHEET_W + ix;
            white = (sheet.get(at) * (1f - fx) + sheet.get(at + 1) * fx) * (1f - fy) + (sheet.get(at + SHEET_W) * (1f - fx) + sheet.get(at + SHEET_W + 1) * fx) * fy;
        }
        return white;
    }

    /** Lines that are as wide as it is dark. They lie on the land, and there are about as many of them near and far. */
    static float hatch(float along, float pixel, float dark) {
        float wide = 5f * pixel;
        float period = TornadoMath.pow(2f, TornadoMath.floor(TornadoMath.log(wide) / 0.6931472f) + 1f);
        float f = along / period;
        f = TornadoMath.abs(f - TornadoMath.floor(f) - 0.5f) * 2f;
        float soft = 2f * pixel / period;
        return clamp((dark - f) / soft + 0.5f);
    }

    static void draw(KernelContext ctx, FloatArray view, FloatArray top, FloatArray small, FloatArray big, FloatArray ground, IntArray things, IntArray photo, FloatArray far, IntArray farPhoto, FloatArray sheet, FloatArray skyline, FloatArray light, FloatArray depth) {
        int id = ctx.globalIdx;
        if (id < WIDTH * HEIGHT) {
            float ox = view.get(0);
            float oy = view.get(1);
            float oz = view.get(2);
            float focal = view.get(12);
            float sx = (id % WIDTH + 0.5f + view.get(14) - WIDTH / 2f) / focal;
            float sy = (HEIGHT / 2f + view.get(13) - (id / WIDTH + 0.5f + view.get(15))) / focal;
            float dx = view.get(9) + sx * view.get(3) + sy * view.get(6);
            float dy = view.get(10) + sx * view.get(4) + sy * view.get(7);
            float dz = view.get(11) + sx * view.get(5) + sy * view.get(8);
            float one = 1f / TornadoMath.sqrt(dx * dx + dy * dy + dz * dz);
            dx *= one;
            dy *= one;
            dz *= one;
            float inks = view.get(20);
            float lx = view.get(29);
            float ly = view.get(30);
            float lz = view.get(31);

            float t = march(top, small, big, ox, oy, oz, dx, dy, dz, 0.5f, 0.0008f);
            int near = 1;
            if (t <= 0f) {
                near = 0;
                t = beyond(far, ox, oy, oz, dx, dy, dz, TornadoMath.max(1f, -t));
            }

            // the sky of today, and paper
            float up = clamp(dz * 2.2f);
            float skyR = mix(0.62f, 0.13f, up);
            float skyG = mix(0.72f, 0.29f, up);
            float skyB = mix(0.80f, 0.60f, up);
            float r = skyR;
            float g = skyG;
            float b = skyB;
            float ink = 0f;
            float flat = 0f; // 1 where the sheet lies on the ground
            float x = ox + t * dx;
            float y = oy + t * dy;
            float z = oz + t * dz;
            if (t > 0f) {
                float pixel = t / focal;
                float nx = 0f;
                float ny = 0f;
                float bare = 1f;
                int house = 0;
                float old = view.get(33) * (1f - smooth(0f, 160f, view.get(17) - TornadoMath.sqrt((x - 24f) * (x - 24f) + (y + 130f) * (y + 130f))));
                if (near == 1) {
                    float cx = x + HALF;
                    float cy = HALF - y;
                    float e = TornadoMath.max(0.5f, 0.7f * pixel);
                    nx = (height(top, SIDE, cx - e, cy) - height(top, SIDE, cx + e, cy)) / (2f * e);
                    ny = (height(top, SIDE, cx, cy + e) - height(top, SIDE, cx, cy - e)) / (2f * e);
                    int cell = TornadoMath.min(SIDE - 1, (int) cy) * SIDE + TornadoMath.min(SIDE - 1, (int) cx);
                    house = (things.get(cell) >> 16) & 1;
                    if (old > 0.5f) {
                        house = ((things.get(cell) >> 17) & 255) > 0 || ((things.get(cell) >> 8) & 255) == 0 ? 1 : 0;
                    }
                    bare = 1f - clamp((top.get(cell) - ground.get(cell) - 0.4f) * 2f);
                    r = mix(photo(photo, 0, PHOTO, 2f * cx, 2f * cy, 16), photo(photo, PHOTO * PHOTO, PHOTO, 2f * cx, 2f * cy, 16), old);
                    g = mix(photo(photo, 0, PHOTO, 2f * cx, 2f * cy, 8), photo(photo, PHOTO * PHOTO, PHOTO, 2f * cx, 2f * cy, 8), old);
                    b = mix(photo(photo, 0, PHOTO, 2f * cx, 2f * cy, 0), photo(photo, PHOTO * PHOTO, PHOTO, 2f * cx, 2f * cy, 0), old);
                } else {
                    float cx = (x + FAR * CELL / 2f) / CELL;
                    float cy = (FAR * CELL / 2f - y) / CELL;
                    nx = (height(far, FAR, cx - 1f, cy) - height(far, FAR, cx + 1f, cy)) / (2f * CELL);
                    ny = (height(far, FAR, cx, cy + 1f) - height(far, FAR, cx, cy - 1f)) / (2f * CELL);
                    r = mix(photo(farPhoto, 0, FAR, cx, cy, 16), photo(farPhoto, FAR * FAR, FAR, cx, cy, 16), old);
                    g = mix(photo(farPhoto, 0, FAR, cx, cy, 8), photo(farPhoto, FAR * FAR, FAR, cx, cy, 8), old);
                    b = mix(photo(farPhoto, 0, FAR, cx, cy, 0), photo(farPhoto, FAR * FAR, FAR, cx, cy, 0), old);
                }
                float slope = TornadoMath.sqrt(nx * nx + ny * ny);
                float n = 1f / TornadoMath.sqrt(1f + slope * slope);
                float sun = TornadoMath.max(0f, (nx * lx + ny * ly + lz) * n);
                if (near == 1 && sun > 0f) {
                    float lift = 0.25f + 0.001f * t;
                    if (march(top, small, big, x + nx * n * lift, y + ny * n * lift, z + lift, lx, ly, lz, 0.6f, 0.004f) > 0f) {
                        sun = 0f;
                    }
                }
                float wall = smooth(1.1f, 2.2f, slope);
                // ink: lines where it is dark, and the shape of the land
                float dark = clamp(0.85f - 0.95f * sun) * (house == 1 ? 1f : 0.8f);
                if (house == 0 && bare < 0.5f) {
                    dark = TornadoMath.max(dark, 0.30f + 0.35f * hash((int) (x * 0.7f + 9000f), (int) (y * 0.7f + 9000f)));
                }
                if (near == 0) {
                    dark = clamp(slope * 1.6f) * 0.7f;
                }
                ink = wall > 0.5f ? hatch(z, pixel, dark) : hatch(0.8f * x + 0.6f * y, pixel, dark);
                float steps = z / 2f; // a line for each two meters of height
                steps = TornadoMath.abs(steps - TornadoMath.floor(steps + 0.5f)) * 2f;
                float line = slope < 0.004f ? 0f : clamp(1.2f - steps / TornadoMath.max(1e-4f, pixel * slope * 1.4f / TornadoMath.max(0.05f, -dz)));
                ink = TornadoMath.max(ink, 0.45f * line * bare * clamp(1.5f - pixel * 0.6f));
                ink *= 1f - 0.75f * clamp(t / 4500f);

                if (house == 1) {
                    r = mix(r, 0.66f, wall * 0.85f);
                    g = mix(g, 0.60f, wall * 0.85f);
                    b = mix(b, 0.50f, wall * 0.85f);
                } else {
                    r *= 1f - 0.35f * wall;
                    g *= 1f - 0.35f * wall;
                    b *= 1f - 0.35f * wall;
                }
                float day = 1.35f * sun;
                float grey = 0.3f * r + 0.59f * g + 0.11f * b; // the photo is pale
                r = TornadoMath.max(0f, mix(grey, r, 1.55f)) * (0.40f + 1.42f * day);
                g = TornadoMath.max(0f, mix(grey, g, 1.55f)) * (0.47f + 1.20f * day);
                b = TornadoMath.max(0f, mix(grey, b, 1.40f)) * (0.58f + 0.82f * day);
                r = mix(r, r * 0.80f, old); // paper is brighter than fields
                g = mix(g, g * 0.80f, old);
                b = mix(b, b * 0.80f, old);
                float haze = 1f - TornadoMath.exp(-t / 11000f);
                r = mix(r, 0.62f, haze);
                g = mix(g, 0.70f, haze);
                b = mix(b, 0.78f, haze);
            }

            // what Wening saw in this direction: his fields lie on the ground, and his houses stand up
            float wx = view.get(21);
            float wy = view.get(22);
            float wz = view.get(23);
            float ax = view.get(24);
            float ay = view.get(25);
            float wf = view.get(26);
            float away = view.get(28);
            float houses = view.get(19);
            float real = view.get(32);
            if (t > 0f && houses > 0f && bare(things, x, y) == 1) {
                float s = (x - wx) * ax + (y - wy) * ay;
                if (s > 10f && s < away) {
                    float u = SHEET_W / 2f + wf * ((x - wx) * ay - (y - wy) * ax) / s;
                    float v = view.get(27) - wf * (z - wz) / s;
                    float w = 1f + W_X * x + W_Y * y;
                    if (w > 0.1f) {
                        u = mix(u, (U + U_X * x + U_Y * y) / w, real);
                        v = mix(v, (V + V_X * x + V_Y * y) / w, real);
                    } else if (real > 0f) {
                        u = -1f;
                    }
                    if (u > 36f && u < SHEET_W - 36f && v < SHEET_H - 36f && v > FEET * real) {
                        flat = houses;
                        ink = mix(ink, 1f - sheet(sheet, u, v), houses);
                    }
                }
            }
            float toward = dx * ax + dy * ay;
            float side = (ox - wx) * ax + (oy - wy) * ay;
            float card = TornadoMath.abs(toward) > 1e-5f ? (away - side) / toward : -1f;
            float shown = t > 0f ? t : NEVER;
            if (houses > 0f && card > 0.5f && card < shown) {
                float px = ox + card * dx;
                float py = oy + card * dy;
                float u = SHEET_W / 2f + wf * ((px - wx) * ay - (py - wy) * ax) / away;
                float v = view.get(27) - wf * (oz + card * dz - wz) / away;
                v = mix(v, FEET - TALL * wf * (oz + card * dz - FOOT) / away, real);
                if (u > 36f && u < SHEET_W - 36f && v < SHEET_H - 36f && v > skyline.get((int) u) && hash((int) (u / 3f), (int) (v / 3f)) < houses) {
                    ink = 1f - sheet(sheet, u, v);
                    flat = 1f;
                    shown = card;
                }
            }
            float whole = view.get(18);
            if (whole > 0f) {
                float u = toward > 0.01f ? SHEET_W / 2f + wf * (dx * ay - dy * ax) / toward : -1f;
                float v = toward > 0.01f ? view.get(27) - wf * dz / toward : -1f;
                ink = mix(ink, 1f - sheet(sheet, u, v), whole);
                flat = TornadoMath.max(flat, whole);
            }
            float paper = TornadoMath.max(inks, flat);
            float grain = 0.985f + 0.03f * hash(id % WIDTH / 2, id / WIDTH / 2);
            light.set(3 * id, mix(r, mix(0.86f * grain, 0.030f, ink), paper));
            light.set(3 * id + 1, mix(g, mix(0.79f * grain, 0.022f, ink), paper));
            light.set(3 * id + 2, mix(b, mix(0.64f * grain, 0.016f, ink), paper));
            depth.set(id, flat > 0.5f ? -1f : 1f / shown);
        }
    }

    static int bare(IntArray things, float x, float y) {
        int is = 0;
        if (x > -HALF && y > -HALF && x < HALF - 1f && y < HALF - 1f) {
            int thing = things.get((int) (HALF - y) * SIDE + (int) (x + HALF));
            is = ((thing >> 8) & 255) > 0 ? 1 : 0;
        }
        return is;
    }

    /** Draws the edges in ink, adds up the pictures while nothing moves, and makes them ready for the page. */
    static void develop(KernelContext ctx, FloatArray view, FloatArray light, FloatArray depth, FloatArray sum, IntArray picture) {
        int id = ctx.globalIdx;
        if (id < WIDTH * HEIGHT) {
            int x = id % WIDTH;
            int y = id / WIDTH;
            float line = 0f;
            float d = depth.get(id);
            if (d >= 0f && x > 0 && y > 0 && x < WIDTH - 1 && y < HEIGHT - 1) {
                float a = depth.get(id - 1);
                float b = depth.get(id + 1);
                float c = depth.get(id - WIDTH);
                float e = depth.get(id + WIDTH);
                if (a >= 0f && b >= 0f && c >= 0f && e >= 0f) {
                    float bend = TornadoMath.max(TornadoMath.abs(a + b - 2f * d), TornadoMath.abs(c + e - 2f * d));
                    line = clamp((bend / TornadoMath.max(d, 1e-5f) - 0.006f) * 90f) * TornadoMath.max(view.get(20), 0.6f * view.get(33) * clamp(1f - view.get(17) / 600f)) * 0.85f;
                }
            }
            float many = view.get(16);
            float edge = 1f - 0.22f * TornadoMath.pow((x - WIDTH / 2f) * (x - WIDTH / 2f) / (WIDTH * WIDTH / 4f) * 0.6f + (y - HEIGHT / 2f) * (y - HEIGHT / 2f) / (HEIGHT * HEIGHT / 4f) * 0.4f, 1.5f);
            int color = 0xff000000;
            for (int k = 0; k < 3; k++) {
                float v = light.get(3 * id + k) * (1f - line);
                float before = many > 0f ? sum.get(3 * id + k) : 0f;
                v = (before * many + v) / (many + 1f);
                sum.set(3 * id + k, v);
                v = v * edge;
                v = v * (1f + v * 0.06f);
                int c = (int) (255f * TornadoMath.sqrt(clamp(v)) + 0.5f);
                color |= c << (8 * k);
            }
            picture.set(id, color);
        }
    }
}
