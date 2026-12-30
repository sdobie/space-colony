package spacecolony.prototype;

import spacecolony.world.SimplexNoise;

/** Earth Hub's ground: terraced hills with ore at the back, a river across the front. */
final class Terrain {
    static final int N = 56;
    static final float STEP = .5f;
    static final int PLAIN = 5;
    static final float WATER_Y = 2.12f;
    final int[][] height = new int[N][N];
    final boolean[][] water = new boolean[N][N], ore = new boolean[N][N], path = new boolean[N][N];
    private final SimplexNoise noise;

    Terrain(long seed) {
        noise = new SimplexNoise(seed);
        for (int x = 0; x < N; x++) for (int z = 0; z < N; z++) {
            double n = noise.fractal(x * .055, z * .055, 0, 4, .5, 2);
            double back = Math.max(0, (20 - z) / 20.0) + Math.max(0, (13 - x) / 13.0) * .9;
            double v = Math.pow(back, 1.25) * 11 + n * 3.4 - 1.2;
            if (v > 2) v = 2 + 3 * Math.round((v - 2) / 3) + Math.max(-.4, Math.min(.6, n)); // broad terraces with real cliffs
            int h = PLAIN + (int) Math.max(0, Math.round(v));
            double river = 42 + 4.2 * Math.sin(x / 8.0) + n;
            double d = Math.abs(z - river);
            if (d < 2.7) { h = 2; water[x][z] = true; }
            else if (d < 5 || z > river) h = Math.min(h, PLAIN + (z > river + 5 ? (int) Math.max(0, Math.round(n * 4)) : 0));
            if (x > 13 && x < 47 && z > 15 && z < 38 && !water[x][z]) h = PLAIN;
            height[x][z] = h;
            ore[x][z] = h > PLAIN && noise.fractal(x * .16, z * .16, 7, 2, .5, 2) > .22;
        }
    }

    float y(int x, int z) { return height[x][z] * STEP; }
    int h(int x, int z) { return x < 0 || z < 0 || x >= N || z >= N ? -1 : height[x][z]; }

    Mesh mesh() {
        Mesh m = new Mesh();
        int sub = 4;
        float s = 1f / sub;
        for (int x = 0; x < N; x++) for (int z = 0; z < N; z++) {
            int h = height[x][z];
            float y = h * STEP;
            boolean shore = !water[x][z] && nearWater(x, z);
            for (int i = 0; i < sub; i++) for (int k = 0; k < sub; k++) {
                int gx = x * sub + i, gz = z * sub + k;
                double r = Mesh.hash(gx, 3, gz), patch = noise.fractal(gx * .035, gz * .035, 3, 3, .5, 2);
                int c;
                if (water[x][z]) c = 0xB9A070;
                else if (path[x][z]) c = (gx + (gz / 2 % 2) * 2) % 4 == 0 ? 0xA3A29B : r > .5 ? 0xB9B7AF : 0xB0AEA6; // paving slabs
                else if (shore) c = Mesh.mix(0xC4AE7C, 0x8CA254, r > .75 ? .5 : 0);
                else if (h > PLAIN + 9) c = Mesh.mix(0xA8A49A, 0xE9ECEE, h > PLAIN + 13 ? .8 : .15);
                else { c = Mesh.mix(0x7CA548, 0x628F3C, Math.max(0, Math.min(1, .5 + patch * 1.3))); if (h > PLAIN + 5) c = Mesh.mix(c, 0x97946F, .45); }
                double ao = 1 - occl(x, z, h, i, k, sub);
                c = Mesh.shade(c, (.955 + .09 * r) * ao);
                m.face(Mesh.PY, x + i * s, y, z + k * s, s, s, c, Mesh.PLAIN);
            }
            side(m, x, z, h, Mesh.PX, 1, 0); side(m, x, z, h, Mesh.NX, -1, 0); side(m, x, z, h, Mesh.PZ, 0, 1); side(m, x, z, h, Mesh.NZ, 0, -1);
            if (water[x][z]) {
                boolean deep = !shoreWater(x, z);
                m.face(Mesh.PY, x, WATER_Y, z, 1, 1, deep ? 0x2F86B4 : 0x4BA6C4, Mesh.WATER);
                if (x == N - 1) m.face(Mesh.PX, x + 1, 1, z, WATER_Y - 1, 1, 0x3A8FBA, Mesh.PLAIN);
                if (z == N - 1) m.face(Mesh.PZ, x, 1, z + 1, 1, WATER_Y - 1, 0x3A8FBA, Mesh.PLAIN);
            }
        }
        return m;
    }

    /** Cliff faces, banded by layer: turf, soil, rock, with ore showing in the seams. */
    private void side(Mesh m, int x, int z, int h, int dir, int dx, int dz) {
        int o = h(x + dx, z + dz);
        int low = o < 0 ? -5 : o;
        for (int l = low; l < h; l++) for (int i = 0; i < 4; i++) for (int j = 0; j < 2; j++) {
            int along = (dx != 0 ? z : x) * 4 + i, up = l * 2 + j;
            double r = Mesh.hash(along, up, dir + 40);
            int below = h * 2 - up;
            int c = below == 1 && !water[x][z] ? 0x6E9B3C : below <= 3 && h <= PLAIN + 6 ? 0x8F6B45 : (l & 1) == 0 ? 0x9C8F7E : 0x8E8272;
            if (l < 2) c = (l & 1) == 0 ? 0x7D6C5B : 0x716152;
            if (ore[x][z] && below > 2 && r > .72) c = r > .88 ? 0xE28A3E : 0xC26A34;
            c = Mesh.shade(c, .92 + .14 * Mesh.hash(along, up, 77));
            if (o >= 0 && l == low && j == 0) c = Mesh.shade(c, .82);
            float y = (l + j * .5f) * STEP, a = i * .25f;
            switch (dir) {
                case Mesh.PX -> m.face(dir, x + 1, y, z + a, .25f, .25f, c, 0);
                case Mesh.NX -> m.face(dir, x, y, z + a, .25f, .25f, c, 0);
                case Mesh.PZ -> m.face(dir, x + a, y, z + 1, .25f, .25f, c, 0);
                default -> m.face(dir, x + a, y, z, .25f, .25f, c, 0);
            }
        }
    }

    private double occl(int x, int z, int h, int i, int k, int sub) {
        double o = 0;
        if (i == 0 && h(x - 1, z) > h) o += .16;
        if (i == sub - 1 && h(x + 1, z) > h) o += .16;
        if (k == 0 && h(x, z - 1) > h) o += .16;
        if (k == sub - 1 && h(x, z + 1) > h) o += .16;
        return Math.min(.26, o);
    }

    boolean nearWater(int x, int z) {
        for (int a = -1; a <= 1; a++) for (int b = -1; b <= 1; b++) if (wet(x + a, z + b)) return true;
        return false;
    }
    private boolean shoreWater(int x, int z) {
        for (int a = -1; a <= 1; a++) for (int b = -1; b <= 1; b++) { int i = x + a, k = z + b; if (i >= 0 && k >= 0 && i < N && k < N && !water[i][k]) return true; }
        return false;
    }
    boolean wet(int x, int z) { return x >= 0 && z >= 0 && x < N && z < N && water[x][z]; }
}
