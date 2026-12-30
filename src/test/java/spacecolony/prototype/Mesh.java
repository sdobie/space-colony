package spacecolony.prototype;

import java.util.Arrays;

/**
 * Axis-aligned coloured rectangles: every face in the voxel world. Six floats per face
 * (corner, then the two extents and a spare) plus a packed colour whose top byte holds the
 * face direction and material.
 */
final class Mesh {
    /** Face directions. */
    static final int PX = 0, NX = 1, PY = 2, NY = 3, PZ = 4, NZ = 5;
    /** Materials, packed above the direction. */
    static final int PLAIN = 0, WATER = 1, GLOW = 2, GHOST = 3;

    float[] pos = new float[5 * 256];
    int[] col = new int[256];
    int n;

    void face(int dir, float x, float y, float z, float du, float dv, int rgb, int material) {
        if (n == col.length) {
            col = Arrays.copyOf(col, n * 2);
            pos = Arrays.copyOf(pos, n * 10);
        }
        int i = n * 5;
        pos[i] = x; pos[i + 1] = y; pos[i + 2] = z; pos[i + 3] = du; pos[i + 4] = dv;
        col[n++] = (rgb & 0xffffff) | dir << 24 | material << 27;
    }

    /** All six faces of a box. */
    void box(float x, float y, float z, float w, float h, float d, int rgb, int material) {
        face(PX, x + w, y, z, h, d, rgb, material);
        face(NX, x, y, z, h, d, rgb, material);
        face(PY, x, y + h, z, w, d, rgb, material);
        face(NY, x, y, z, w, d, rgb, material);
        face(PZ, x, y, z + d, w, h, rgb, material);
        face(NZ, x, y, z, w, h, rgb, material);
    }

    void add(Mesh m, float ox, float oy, float oz) {
        for (int i = 0; i < m.n; i++) {
            int p = i * 5, c = m.col[i];
            face((c >> 24) & 7, m.pos[p] + ox, m.pos[p + 1] + oy, m.pos[p + 2] + oz,
                m.pos[p + 3], m.pos[p + 4], c, (c >> 27) & 3);
        }
    }

    static int shade(int rgb, double f) {
        int r = (int) Math.min(255, ((rgb >> 16) & 255) * f), g = (int) Math.min(255, ((rgb >> 8) & 255) * f),
            b = (int) Math.min(255, (rgb & 255) * f);
        return r << 16 | g << 8 | b;
    }

    static int mix(int a, int b, double t) {
        int r = (int) (((a >> 16) & 255) * (1 - t) + ((b >> 16) & 255) * t);
        int g = (int) (((a >> 8) & 255) * (1 - t) + ((b >> 8) & 255) * t);
        int bl = (int) ((a & 255) * (1 - t) + (b & 255) * t);
        return r << 16 | g << 8 | bl;
    }

    /** Repeatable noise in [0, 1). */
    static double hash(int x, int y, int z) {
        int h = x * 374761393 + y * 668265263 + z * 1274126177;
        h = (h ^ (h >>> 13)) * 1274126177;
        return ((h ^ (h >>> 16)) & 0xffff) / 65536.0;
    }
}
