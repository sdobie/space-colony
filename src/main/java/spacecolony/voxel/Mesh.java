package spacecolony.voxel;

import java.util.Arrays;

/**
 * Axis-aligned coloured rectangles: every face in the voxel world. Five floats per face
 * (corner, then the two extents) plus a packed colour whose top byte holds the face direction
 * and material. Not thread-safe while it grows; safe to share once built.
 */
public final class Mesh {
    /** Face directions. */
    public static final int PX = 0, NX = 1, PY = 2, NY = 3, PZ = 4, NZ = 5;
    /** Materials, packed above the direction. */
    public static final int PLAIN = 0, WATER = 1, GLOW = 2, GHOST = 3,
        /** A window with its light on while there is power, and one that lights up in the evening. */
        LAMP = 4, EVENING = 5;

    /** x, y, z, first extent, second extent. */
    float[] pos = new float[5 * 256];
    int[] col = new int[256];
    int n;

    public void face(int dir, float x, float y, float z, float du, float dv, int rgb, int material) {
        if (n == col.length) {
            col = Arrays.copyOf(col, n * 2);
            pos = Arrays.copyOf(pos, n * 10);
        }
        int i = n * 5;
        pos[i] = x; pos[i + 1] = y; pos[i + 2] = z; pos[i + 3] = du; pos[i + 4] = dv;
        col[n++] = (rgb & 0xffffff) | dir << 24 | material << 27;
    }

    public int faces() { return n; }

    /** Corner of face {@code i} on axis 0..2, or its extent for 3 and 4. */
    public float at(int i, int k) { return pos[i * 5 + k]; }
    public int rgb(int i) { return col[i] & 0xffffff; }
    public int dir(int i) { return (col[i] >> 24) & 7; }
    public int material(int i) { return (col[i] >> 27) & 7; }

    /** This mesh as a see-through copy, tinted {@code t} of the way to {@code rgb}. */
    public Mesh ghost(int rgb, double t) {
        Mesh g = new Mesh();
        for (int i = 0; i < n; i++)
            g.face(dir(i), at(i, 0), at(i, 1), at(i, 2), at(i, 3), at(i, 4),
                mix(shade(rgb(i), dir(i) == PY ? 1 : .8), rgb, t), GHOST);
        return g;
    }

    /** All six faces of a box. */
    public void box(float x, float y, float z, float w, float h, float d, int rgb, int material) {
        face(PX, x + w, y, z, h, d, rgb, material);
        face(NX, x, y, z, h, d, rgb, material);
        face(PY, x, y + h, z, w, d, rgb, material);
        face(NY, x, y, z, w, d, rgb, material);
        face(PZ, x, y, z + d, w, h, rgb, material);
        face(NZ, x, y, z, w, h, rgb, material);
    }

    public void add(Mesh m, float ox, float oy, float oz) {
        for (int i = 0; i < m.n; i++) {
            int p = i * 5, c = m.col[i];
            face((c >> 24) & 7, m.pos[p] + ox, m.pos[p + 1] + oy, m.pos[p + 2] + oz,
                m.pos[p + 3], m.pos[p + 4], c, (c >> 27) & 7);
        }
    }

    public static int shade(int rgb, double f) {
        int r = (int) Math.min(255, ((rgb >> 16) & 255) * f), g = (int) Math.min(255, ((rgb >> 8) & 255) * f),
            b = (int) Math.min(255, (rgb & 255) * f);
        return r << 16 | g << 8 | b;
    }

    public static int mix(int a, int b, double t) {
        int r = (int) (((a >> 16) & 255) * (1 - t) + ((b >> 16) & 255) * t);
        int g = (int) (((a >> 8) & 255) * (1 - t) + ((b >> 8) & 255) * t);
        int bl = (int) ((a & 255) * (1 - t) + (b & 255) * t);
        return r << 16 | g << 8 | bl;
    }

    /** Repeatable noise in [0, 1). */
    public static double hash(int x, int y, int z) {
        int h = x * 374761393 + y * 668265263 + z * 1274126177;
        h = (h ^ (h >>> 13)) * 1274126177;
        return ((h ^ (h >>> 16)) & 0xffff) / 65536.0;
    }
}
