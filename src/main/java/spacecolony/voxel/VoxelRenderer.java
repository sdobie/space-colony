package spacecolony.voxel;

import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.util.Arrays;
import java.util.List;
import java.util.stream.IntStream;

/**
 * A multi-threaded software renderer for {@link Mesh} faces: depth-buffered fill, then one
 * lighting pass per pixel with sun shadows, water and haze. Plain Java, no graphics library.
 * The still scene is kept between frames, so a still camera only redraws what moves. Methods are
 * synchronized: a drawing thread and a picking thread can share one.
 */
public final class VoxelRenderer {
    private static final int SHADOW = 2048;
    private static final int THREADS = Math.max(1, Math.min(12, Runtime.getRuntime().availableProcessors()));

    private int w, h;
    private float[] depth, staticDepth;
    private int[] col, staticCol;
    private int[] out;
    private final float[] shadow = new float[SHADOW * SHADOW];
    private final int[] shadowCol = new int[SHADOW * SHADOW];

    // The camera of the last still scene: position, then right, up and forward
    private float camX, camY, camZ, rx, ry, rz, ux, uy, uz, fx, fy, fz, focal;

    // Sun: a fixed late-morning direction (pointing at the ground)
    private float sx = -.62f, sy = -.74f, sz = .34f;
    private final float[] sr = new float[3], su = new float[3];
    private final float sunScale, sunCx, sunCy;

    private Light light = Light.day(0x70A8D6, 0xD0E0EC);

    private final Batch[] batches = new Batch[THREADS];
    { for (int i = 0; i < THREADS; i++) batches[i] = new Batch(); }

    /** For a square map {@code size} tiles across, whose shadows must all fit. */
    public VoxelRenderer(int size) {
        float mid = size / 2f;
        sunScale = SHADOW / (size * 1.5f);
        float l = (float) Math.sqrt(sx * sx + sy * sy + sz * sz);
        sx /= l; sy /= l; sz /= l;
        // right = sun x up, up = right x sun
        float a = sz, c = -sx, m = (float) Math.sqrt(a * a + c * c);
        sr[0] = a / m; sr[1] = 0; sr[2] = c / m;
        su[0] = sr[1] * sz - sr[2] * sy; su[1] = sr[2] * sx - sr[0] * sz; su[2] = sr[0] * sy - sr[1] * sx;
        sunCx = mid * sr[0] + mid * sr[2] + 2 * sr[1];
        sunCy = mid * su[0] + mid * su[2] + 2 * su[1];
    }

    public synchronized void size(int w, int h) {
        if (w == this.w && h == this.h) return;
        this.w = w; this.h = h;
        depth = new float[w * h]; staticDepth = new float[w * h];
        col = new int[w * h]; staticCol = new int[w * h];
    }

    private void aim(Camera c) {
        double cp = Math.cos(c.pitch()), sp = Math.sin(c.pitch()), cy = Math.cos(c.yaw()), syw = Math.sin(c.yaw());
        fx = (float) (-syw * cp); fy = (float) -sp; fz = (float) (-cy * cp);
        rx = (float) cy; ry = 0; rz = (float) -syw;
        ux = ry * fz - rz * fy; uy = rz * fx - rx * fz; uz = rx * fy - ry * fx;
        if (uy < 0) { ux = -ux; uy = -uy; uz = -uz; }
        camX = (float) (c.x() - fx * c.dist()); camY = (float) (c.y() - fy * c.dist()); camZ = (float) (c.z() - fz * c.dist());
        focal = (float) (h / 2.0 / Math.tan(Camera.FOV / 2));
    }

    /** How the next frames are lit. Costs nothing to change: the still scene is kept unlit. */
    public synchronized void light(Light l) { light = l; }

    public int width() { return w; }
    public int height() { return h; }

    /** The point of the still scene drawn at a pixel, just inside its surface, or null for sky. */
    public synchronized double[] pick(int px, int py) {
        if (staticDepth == null || px < 0 || py < 0 || px >= w || py >= h) return null;
        float iz = staticDepth[py * w + px];
        if (iz <= 0) return null;
        float a = (px + .5f - w / 2f) / focal, b = -(py + .5f - h / 2f) / focal, z = 1 / iz + .01f;
        return new double[] { camX + (fx + rx * a + ux * b) * z, camY + (fy + uy * b) * z, camZ + (fz + rz * a + uz * b) * z };
    }

    /** Transformed faces, one per worker thread. */
    private static final class Batch {
        float[] v = new float[11 * 4096];
        int[] c = new int[4096];
        int n;
        void grow() { if (n == c.length) { c = Arrays.copyOf(c, n * 2); v = Arrays.copyOf(v, n * 22); } }
    }

    /** Draws the static scene's shadows; call when a building or tree appears or goes. */
    public synchronized void renderShadows(List<Mesh> meshes) {
        Arrays.fill(shadow, 0f);
        fill(meshes, true, shadow, shadowCol, SHADOW, SHADOW);
    }

    /** Draws everything that stays put, as {@code camera} sees it. */
    public synchronized void renderStatic(List<Mesh> meshes, Camera camera) {
        aim(camera);
        Arrays.fill(staticDepth, 0f);
        fill(meshes, false, staticDepth, staticCol, w, h);
    }

    /**
     * The still scene with {@code moving} on top, lit, at {@code time} seconds (for the water).
     * Draws into {@code reuse} when it is the right size, else a new image.
     */
    public synchronized BufferedImage renderFrame(List<Mesh> moving, double time, BufferedImage reuse) {
        BufferedImage image = reuse != null && reuse.getWidth() == w && reuse.getHeight() == h ? reuse
            : new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        out = ((DataBufferInt) image.getRaster().getDataBuffer()).getData();
        System.arraycopy(staticDepth, 0, depth, 0, depth.length);
        System.arraycopy(staticCol, 0, col, 0, col.length);
        fill(moving, false, depth, col, w, h);
        IntStream.range(0, THREADS * 4).parallel().forEach(b -> light(h * b / (THREADS * 4), h * (b + 1) / (THREADS * 4), (float) time));
        return image;
    }

    private void fill(List<Mesh> meshes, boolean sun, float[] db, int[] cb, int bw, int bh) {
        int total = 0;
        for (Mesh m : meshes) total += m.n;
        final int all = total;
        IntStream.range(0, THREADS).parallel().forEach(t -> {
            Batch b = batches[t];
            b.n = 0;
            int from = (int) ((long) all * t / THREADS), to = (int) ((long) all * (t + 1) / THREADS), base = 0;
            for (Mesh m : meshes) {
                int lo = Math.max(from, base) - base, hi = Math.min(to, base + m.n) - base;
                if (lo < hi) transform(m, lo, hi, sun, b, bw, bh);
                base += m.n;
            }
        });
        int bands = THREADS * 2;
        IntStream.range(0, bands).parallel().forEach(i -> {
            int y0 = bh * i / bands, y1 = bh * (i + 1) / bands;
            for (Batch b : batches) for (int q = 0; q < b.n; q++) span(b, q, y0, y1, db, cb, bw);
        });
    }

    private void transform(Mesh m, int lo, int hi, boolean sun, Batch b, int bw, int bh) {
        float[] p = m.pos;
        float[] X = new float[4], Y = new float[4], Z = new float[4];
        float cx = bw / 2f, cy = bh / 2f;
        for (int i = lo; i < hi; i++) {
            int k = i * 5, c = m.col[i], dir = (c >> 24) & 7;
            float x = p[k], y = p[k + 1], z = p[k + 2], du = p[k + 3], dv = p[k + 4];
            boolean front;
            if (sun) front = switch (dir) {
                case Mesh.PX -> sx < 0; case Mesh.NX -> sx > 0; case Mesh.PY -> true; case Mesh.NY -> false;
                case Mesh.PZ -> sz < 0; default -> sz > 0; };
            else front = switch (dir) {
                case Mesh.PX -> camX > x; case Mesh.NX -> camX < x; case Mesh.PY -> camY > y; case Mesh.NY -> camY < y;
                case Mesh.PZ -> camZ > z; default -> camZ < z; };
            if (!front || (sun && ((c >> 27) & 7) == Mesh.GHOST)) continue;
            boolean ok = true;
            for (int v = 0; v < 4; v++) {
                boolean a1 = v == 1 || v == 2, a2 = v >= 2;
                float px = x, py = y, pz = z;
                switch (dir) {
                    case Mesh.PX, Mesh.NX -> { if (a1) py += du; if (a2) pz += dv; }
                    case Mesh.PY, Mesh.NY -> { if (a1) px += du; if (a2) pz += dv; }
                    default -> { if (a1) px += du; if (a2) py += dv; }
                }
                if (sun) {
                    X[v] = (px * sr[0] + py * sr[1] + pz * sr[2] - sunCx) * sunScale + cx;
                    Y[v] = (px * su[0] + py * su[1] + pz * su[2] - sunCy) * sunScale + cy;
                    Z[v] = 500 - (px * sx + py * sy + pz * sz);
                } else {
                    float qx = px - camX, qy = py - camY, qz = pz - camZ;
                    float vz = qx * fx + qy * fy + qz * fz;
                    if (vz < .5f) { ok = false; break; }
                    float iz = 1 / vz, f = focal * iz;
                    X[v] = cx + (qx * rx + qz * rz) * f;
                    Y[v] = cy - (qx * ux + qy * uy + qz * uz) * f;
                    Z[v] = iz;
                }
            }
            if (!ok) continue;
            float minX = Math.min(Math.min(X[0], X[1]), Math.min(X[2], X[3])), maxX = Math.max(Math.max(X[0], X[1]), Math.max(X[2], X[3]));
            float minY = Math.min(Math.min(Y[0], Y[1]), Math.min(Y[2], Y[3])), maxY = Math.max(Math.max(Y[0], Y[1]), Math.max(Y[2], Y[3]));
            if (maxX < 0 || minX > bw || maxY < 0 || minY > bh) continue;
            float ax = X[1] - X[0], ay = Y[1] - Y[0], az = Z[1] - Z[0], bx = X[3] - X[0], by = Y[3] - Y[0], bz = Z[3] - Z[0];
            float det = ax * by - ay * bx;
            if (Math.abs(det) < 1e-6f) continue;
            float A = (az * by - ay * bz) / det, B = (ax * bz - az * bx) / det;
            b.grow();
            int o = b.n * 11;
            for (int v = 0; v < 4; v++) { b.v[o + v] = X[v]; b.v[o + 4 + v] = Y[v]; }
            b.v[o + 8] = A; b.v[o + 9] = B; b.v[o + 10] = Z[0] - A * X[0] - B * Y[0];
            b.c[b.n++] = c;
        }
    }

    private static void span(Batch b, int q, int y0, int y1, float[] db, int[] cb, int bw) {
        float[] v = b.v;
        int o = q * 11;
        float minY = Math.min(Math.min(v[o + 4], v[o + 5]), Math.min(v[o + 6], v[o + 7]));
        float maxY = Math.max(Math.max(v[o + 4], v[o + 5]), Math.max(v[o + 6], v[o + 7]));
        int ya = Math.max(y0, (int) Math.ceil(minY - .5f)), yb = Math.min(y1, (int) Math.ceil(maxY - .5f));
        if (ya >= yb) return;
        float A = v[o + 8], B = v[o + 9], C = v[o + 10];
        int c = b.c[q];
        boolean ghost = ((c >> 27) & 7) == Mesh.GHOST;
        for (int y = ya; y < yb; y++) {
            float yc = y + .5f, xl = Float.MAX_VALUE, xr = -Float.MAX_VALUE;
            for (int e = 0; e < 4; e++) {
                int f = (e + 1) & 3;
                float p = v[o + 4 + e], r = v[o + 4 + f];
                if ((p <= yc) == (r <= yc)) continue;
                float x = v[o + e] + (yc - p) / (r - p) * (v[o + f] - v[o + e]);
                if (x < xl) xl = x;
                if (x > xr) xr = x;
            }
            int xa = Math.max(0, (int) Math.ceil(xl - .5f)), xb = Math.min(bw, (int) Math.ceil(xr - .5f));
            int i = y * bw + xa;
            float z = A * (xa + .5f) + B * yc + C;
            for (int x = xa; x < xb; x++, i++, z += A) {
                if (z > db[i] && (!ghost || ((x + y) & 1) == 0)) { db[i] = z; cb[i] = c; }
            }
        }
    }

    private static final float[] SKY_LIGHT = { .50f, .46f, .66f, .3f, .48f, .52f };

    private void light(int y0, int y1, float time) {
        float[] sunOn = { Math.max(0, -sx), Math.max(0, sx), Math.max(0, -sy), 0, Math.max(0, -sz), Math.max(0, sz) };
        float half = SHADOW / 2f;
        final Light l = light;
        final int skyTop = l.skyTop(), skyLow = l.skyLow(), hr = (l.hazeColour() >> 16) & 255, hg = (l.hazeColour() >> 8) & 255, hb = l.hazeColour() & 255;
        final float dust = l.haze(), lamps = l.lamps(), power = l.power(), stars = l.stars();
        final Light.Giant giant = l.giant();
        for (int y = y0; y < y1; y++) {
            float b = -(y + .5f - h / 2f) / focal, g = (float) y / h;
            int sky = Mesh.mix(skyTop, skyLow, g);
            float dx0 = fx + ux * b, dy = fy + uy * b, dz0 = fz + uz * b;
            for (int x = 0, i = y * w; x < w; x++, i++) {
                float iz = depth[i];
                if (iz <= 0) { out[i] = stars <= 0 && giant == null ? sky : sky(sky, stars, giant, dx0 + rx * (x + .5f - w / 2f) / focal, dy, dz0 + rz * (x + .5f - w / 2f) / focal); continue; }
                int c = col[i], dir = (c >> 24) & 7, mat = (c >> 27) & 7;
                if (mat == Mesh.GLOW || mat == Mesh.GHOST) { out[i] = c & 0xffffff; continue; }
                float a = (x + .5f - w / 2f) / focal, z = 1 / iz;
                float px = camX + (dx0 + rx * a) * z, py = camY + dy * z, pz = camZ + (dz0 + rz * a) * z;
                float shine = 0;
                if (mat >= Mesh.LAMP) {
                    // Rooms half a tile across, found from just behind the glass.
                    float in = .06f;
                    double room = Mesh.hash((int) Math.floor((px + (dir == 0 ? -in : dir == 1 ? in : 0)) * 2), (int) Math.floor(py * 1.4f),
                        (int) Math.floor((pz + (dir == 4 ? -in : dir == 5 ? in : 0)) * 2) + 400);
                    boolean on = room < power;
                    if (mat == Mesh.LAMP) { if (on) { out[i] = c & 0xffffff; continue; } c = DARK_ROOM | c & 0xff000000; }
                    else if (on) shine = Math.max(0, Math.min(1, lamps * 2.4f - (float) (room / Math.max(.01f, power)) * 1.4f));
                }
                float lit = sunOn[dir], sh = 0;
                if (lit > 0) {
                    float e = .05f;
                    float qx = px + (dir == 0 ? e : dir == 1 ? -e : 0), qy = py + (dir == 2 ? e : 0), qz = pz + (dir == 4 ? e : dir == 5 ? -e : 0);
                    float u = (qx * sr[0] + qz * sr[2] - sunCx) * sunScale + half - .5f;
                    float v = (qx * su[0] + qy * su[1] + qz * su[2] - sunCy) * sunScale + half - .5f;
                    float d = 500.04f - (qx * sx + qy * sy + qz * sz);
                    int iu = (int) u, iv = (int) v;
                    if (iu >= 0 && iv >= 0 && iu < SHADOW - 1 && iv < SHADOW - 1) {
                        float fu = u - iu, fv = v - iv;
                        int k = iv * SHADOW + iu;
                        sh = (shadow[k] > d ? 0 : (1 - fu) * (1 - fv)) + (shadow[k + 1] > d ? 0 : fu * (1 - fv))
                           + (shadow[k + SHADOW] > d ? 0 : (1 - fu) * fv) + (shadow[k + SHADOW + 1] > d ? 0 : fu * fv);
                    } else sh = 1;
                }
                float amb = SKY_LIGHT[dir], s = lit * sh;
                float r = ((c >> 16) & 255) * (amb * l.skyR() + s * l.sunR()), gg = ((c >> 8) & 255) * (amb * l.skyG() + s * l.sunG()),
                    bl = (c & 255) * (amb * l.skyB() + s * l.sunB());
                if (mat == Mesh.WATER) {
                    // Blocky ripples, eight to a tile, drifting with the current.
                    int wx = (int) Math.floor(px * 8), wz = (int) Math.floor(pz * 8);
                    double ripple = Math.sin(wx * .55 + time * 1.7) + Math.sin(wz * .8 - time * 1.3) + Math.sin((wx + wz) * .33 + time);
                    if (ripple > 2.1 && sh > .5f) { float k = 75 * l.sunG(); r += k; gg += k; bl += k * .9f; }
                    else { float k = (float) ripple * 5 * l.skyG(); r += k; gg += k; bl += k; }
                }
                if (shine > 0) { r += (255 - r) * shine; gg += (214 - gg) * shine; bl += (140 - bl) * shine; }
                float haze = Math.max(0, Math.min(.28f, (z - 50) / 160f));
                r += (((skyLow >> 16) & 255) - r) * haze; gg += (((skyLow >> 8) & 255) - gg) * haze; bl += ((skyLow & 255) - bl) * haze;
                if (dust > 0) { float k = dust * Math.min(.62f, .16f + z / 150f); r += (hr - r) * k; gg += (hg - gg) * k; bl += (hb - bl) * k; }
                out[i] = clamp(r) << 16 | clamp(gg) << 8 | clamp(bl);
            }
        }
    }

    private static final int DARK_ROOM = 0x2C343C;

    /** The sky in this direction, with a star in it here and there, or a planet. */
    private static int sky(int sky, float stars, Light.Giant g, float x, float y, float z) {
        float k = 1 / (float) Math.sqrt(x * x + y * y + z * z);
        if (g != null) {
            float near = (x * g.x() + y * g.y() + z * g.z()) * k;
            if (near > g.cos()) {
                // Bands by height, each a little wavy, and night on the side away from the sun.
                float up = (y * k - g.y()) / g.sin(), side = (x * g.z() - z * g.x()) * k / g.sin();
                double wave = Math.sin(up * 13 + Math.sin(side * 5 + up * 9) * .5) * .5 + .5;
                int c = Mesh.mix(g.pale(), g.dark(), wave * .8);
                float sx = (side - .35f) / .2f, sy = (up + .3f) / .11f;
                if (sx * sx + sy * sy < 1) c = 0xB4532C;
                double edge = Math.min(1, (near - g.cos()) / (1 - g.cos()) * 9), lit = Math.clamp(.75 - side * .55 + up * .2, .12, 1);
                return Mesh.mix(sky, Mesh.shade(c, lit), edge);
            }
        }
        if (stars <= 0) return sky;
        k *= 620;
        double at = Mesh.hash((int) Math.floor(x * k), (int) Math.floor(y * k), (int) Math.floor(z * k));
        return at < .9988 ? sky : Mesh.mix(sky, 0xF4F6FF, stars * (at > .9995 ? 1 : .6));
    }

    private static int clamp(float v) { return v < 0 ? 0 : v > 255 ? 255 : (int) v; }
}
