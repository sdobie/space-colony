package spacecolony.ui.colony;

import spacecolony.voxel.Mesh;
import spacecolony.world.ColonyMap;
import spacecolony.world.SimplexNoise;

/** Turns a {@link ColonyMap} into coloured ground, cliffs and water, and scatters what grows on it. */
final class LandMesh {
    private LandMesh() {}

    private static final int N = ColonyMap.SIZE, PLAIN = ColonyMap.PLAIN;
    private static final float STEP = ColonyMap.STEP;

    /** Ground, cliff and sky colours of a world. Plan 18 gives each its own landscape. */
    record Look(int top, int topAlt, int edge, int soil, int rock, int rockAlt, int skyTop, int skyLow) {
        static Look of(String bodyId) {
            return switch (bodyId) {
                case "earth"   -> new Look(0x7CA548, 0x628F3C, 0x6E9B3C, 0x8F6B45, 0x9C8F7E, 0x8E8272, 0x70A8D6, 0xD0E0EC);
                case "mars"    -> dusty(0xC0774C, 0xA9623C, 0x9A5638, 0xC9A07E, 0xE8CDB0);
                case "venus"   -> dusty(0xC9A45C, 0xB48D48, 0x9C7A42, 0xD2A65A, 0xEED9A0);
                case "io"      -> dusty(0xD8C660, 0xC2A24A, 0xA88A4C, 0x14161E, 0x3A3A40);
                case "jovian"  -> dusty(0xD0B08C, 0xBC9674, 0xA88468, 0xB98F68, 0xEBD6B8);
                case "europa"  -> dusty(0xDCE6EC, 0xC4D5E0, 0xA9BFCE, 0x0E1420, 0x39485C);
                case "mercury" -> dusty(0xA0958A, 0x8B8178, 0x7A7068, 0x0C0D12, 0x34322F);
                default        -> dusty(0x8F8D8A, 0x7D7B79, 0x6C6A69, 0x0A0C14, 0x2C2E36);
            };
        }
        private static Look dusty(int top, int alt, int rock, int skyTop, int skyLow) {
            return new Look(top, alt, alt, Mesh.shade(alt, .88), rock, Mesh.shade(rock, .9), skyTop, skyLow);
        }
    }

    static Mesh ground(ColonyMap land, Look look) {
        SimplexNoise noise = new SimplexNoise(land.seed());
        Mesh m = new Mesh();
        int sub = 4;
        float s = 1f / sub;
        for (int x = 0; x < N; x++) for (int z = 0; z < N; z++) {
            int h = land.height(x, z);
            boolean wet = land.water(x, z), shore = !wet && beside(land, x, z, true);
            for (int i = 0; i < sub; i++) for (int k = 0; k < sub; k++) {
                int gx = x * sub + i, gz = z * sub + k;
                double r = Mesh.hash(gx, 3, gz), patch = noise.fractal(gx * .035, gz * .035, 3, 3, .5, 2);
                int c;
                if (wet) c = 0xB9A070;
                else if (shore) c = Mesh.mix(0xC4AE7C, 0x8CA254, r > .75 ? .5 : 0);
                else if (land.living() && h > PLAIN + 9) c = Mesh.mix(0xA8A49A, 0xE9ECEE, h > PLAIN + 13 ? .8 : .15);
                else {
                    c = Mesh.mix(look.top, look.topAlt, Math.max(0, Math.min(1, .5 + patch * 1.3)));
                    if (land.living() && h > PLAIN + 5) c = Mesh.mix(c, 0x97946F, .45);
                }
                if (land.ore(x, z) && r > .8) c = r > .92 ? 0xE28A3E : 0xC26A34;
                c = Mesh.shade(c, (.955 + .09 * r) * (1 - corner(land, x, z, h, i, k, sub)));
                m.face(Mesh.PY, x + i * s, h * STEP, z + k * s, s, s, c, Mesh.PLAIN);
            }
            side(m, land, look, x, z, h, Mesh.PX, 1, 0);
            side(m, land, look, x, z, h, Mesh.NX, -1, 0);
            side(m, land, look, x, z, h, Mesh.PZ, 0, 1);
            side(m, land, look, x, z, h, Mesh.NZ, 0, -1);
            if (wet) {
                float y = ColonyMap.WATER_Y;
                m.face(Mesh.PY, x, y, z, 1, 1, beside(land, x, z, false) ? 0x4BA6C4 : 0x2F86B4, Mesh.WATER);
                if (x == N - 1) m.face(Mesh.PX, x + 1, 1, z, y - 1, 1, 0x3A8FBA, Mesh.PLAIN);
                if (x == 0) m.face(Mesh.NX, x, 1, z, y - 1, 1, 0x3A8FBA, Mesh.PLAIN);
                if (z == N - 1) m.face(Mesh.PZ, x, 1, z + 1, 1, y - 1, 0x3A8FBA, Mesh.PLAIN);
            }
        }
        return m;
    }

    /** Cliff faces, banded by layer: turf, soil, rock, with ore showing in the seams. */
    private static void side(Mesh m, ColonyMap land, Look look, int x, int z, int h, int dir, int dx, int dz) {
        int o = land.height(x + dx, z + dz), low = o < 0 ? -5 : o;
        boolean wet = land.water(x, z), ore = land.ore(x, z);
        for (int l = low; l < h; l++) for (int i = 0; i < 4; i++) for (int j = 0; j < 2; j++) {
            int along = (dx != 0 ? z : x) * 4 + i, up = l * 2 + j, below = h * 2 - up;
            double r = Mesh.hash(along, up, dir + 40);
            int c = below == 1 && !wet ? look.edge : below <= 3 && h <= PLAIN + 6 ? look.soil : (l & 1) == 0 ? look.rock : look.rockAlt;
            if (l < 2) c = Mesh.shade(c, .8);
            if (ore && below > (h - low > 1 ? 2 : 0) && r > .72) c = r > .88 ? 0xE28A3E : 0xC26A34;
            c = Mesh.shade(c, .92 + .14 * Mesh.hash(along, up, 77));
            if (o >= 0 && l == low && j == 0) c = Mesh.shade(c, .82);
            float y = (l + j * .5f) * STEP, a = i * .25f;
            switch (dir) {
                case Mesh.PX -> m.face(dir, x + 1, y, z + a, .25f, .25f, c, Mesh.PLAIN);
                case Mesh.NX -> m.face(dir, x, y, z + a, .25f, .25f, c, Mesh.PLAIN);
                case Mesh.PZ -> m.face(dir, x + a, y, z + 1, .25f, .25f, c, Mesh.PLAIN);
                default -> m.face(dir, x + a, y, z, .25f, .25f, c, Mesh.PLAIN);
            }
        }
    }

    private static double corner(ColonyMap land, int x, int z, int h, int i, int k, int sub) {
        double o = 0;
        if (i == 0 && land.height(x - 1, z) > h) o += .16;
        if (i == sub - 1 && land.height(x + 1, z) > h) o += .16;
        if (k == 0 && land.height(x, z - 1) > h) o += .16;
        if (k == sub - 1 && land.height(x, z + 1) > h) o += .16;
        return Math.min(.26, o);
    }

    /** Whether any of the nine tiles around (x, z) is water, or is dry land. */
    private static boolean beside(ColonyMap land, int x, int z, boolean water) {
        for (int a = -1; a <= 1; a++) for (int b = -1; b <= 1; b++)
            if (ColonyMap.inside(x + a, z + b) && land.water(x + a, z + b) == water) return true;
        return false;
    }

    /** Pale slabs just above the ground on every {@code true} tile. */
    static Mesh paving(ColonyMap land, boolean[][] path) {
        Mesh m = new Mesh();
        for (int x = 0; x < N; x++) for (int z = 0; z < N; z++) if (path[x][z]) {
            float y = land.y(x, z) + .02f;
            for (int i = 0; i < 4; i++) for (int k = 0; k < 4; k++) {
                int gx = x * 4 + i, gz = z * 4 + k;
                int c = (gx + (gz / 2 % 2) * 2) % 4 == 0 ? 0xA3A29B : Mesh.hash(gx, 3, gz) > .5 ? 0xB9B7AF : 0xB0AEA6;
                m.face(Mesh.PY, x + i * .25f, y, z + k * .25f, .25f, .25f, c, Mesh.PLAIN);
            }
        }
        return m;
    }

    /** Trees, flowers and stones, or only boulders on a dead world, away from {@code cleared} tiles. */
    static Mesh scatter(ColonyMap land, Look look, boolean[][] cleared) {
        Mesh m = new Mesh();
        SimplexNoise n = new SimplexNoise(land.seed() + 99);
        for (int x = 0; x < N; x++) for (int z = 0; z < N; z++) {
            int h = land.height(x, z);
            if (land.water(x, z) || cleared[x][z] || h > PLAIN + 9) continue;
            double r = Mesh.hash(x, 8, z);
            float fx = x + .3f + (float) Mesh.hash(x, 1, z) * .4f, fz = z + .3f + (float) Mesh.hash(x, 2, z) * .4f, y = h * STEP;
            if (!land.living()) {
                if (r > .93) {
                    float s = .25f + (float) Mesh.hash(x, 5, z) * .6f;
                    m.box(fx - s / 2, y, fz - s / 2, s, s * .7f, s * .85f, look.rock, Mesh.PLAIN);
                    m.box(fx - s * .3f, y + s * .7f, fz - s * .3f, s * .55f, s * .25f, s * .5f, look.rockAlt, Mesh.PLAIN);
                } else if (r > .86) m.box(fx, y, fz, .16f, .1f, .13f, look.rockAlt, Mesh.PLAIN);
                continue;
            }
            double want = n.fractal(x * .09, z * .09, 5, 3, .5, 2) + (h > PLAIN ? .08 : -.22);
            if (r < want * 1.25 && !beside(land, x, z, true))
                tree(m, fx, y, fz, .8f + (float) Mesh.hash(x, 5, z) * .55f, Mesh.hash(x, 6, z) > (h > PLAIN ? .3 : .65), x * 91 + z);
            else if (r > .955) m.box(fx - .15f, y, fz - .15f, .35f, .2f, .3f, 0x9E9A8E, Mesh.PLAIN);
            else if (r > .87) {
                m.box(fx, y, fz, .13f, .16f, .13f, 0x7DB548, Mesh.PLAIN);
                if (r > .92) m.box(fx + .02f, y + .16f, fz + .02f, .09f, .07f, .09f, r > .94 ? 0xF0C64A : 0xE98FB0, Mesh.PLAIN);
            }
        }
        return m;
    }

    private static void tree(Mesh m, float x, float y, float z, float s, boolean pine, int id) {
        double r = Mesh.hash(id, 4, 4);
        if (pine) {
            m.box(x - .07f * s, y, z - .07f * s, .14f * s, .45f * s, .14f * s, 0x6B4A2C, Mesh.PLAIN);
            int c = Mesh.mix(0x2F6B3A, 0x47853F, r);
            float w = .95f * s, yy = y + .35f * s;
            for (int i = 0; i < 5; i++) {
                m.box(x - w / 2, yy, z - w / 2, w, .3f * s, w, Mesh.shade(c, .82 + i * .08), Mesh.PLAIN);
                yy += .3f * s;
                w -= .19f * s;
            }
        } else {
            m.box(x - .08f * s, y, z - .08f * s, .16f * s, .7f * s, .16f * s, 0x7A5634, Mesh.PLAIN);
            int c = r > .93 ? 0xD98A3A : Mesh.mix(0x5C9433, 0x8DB53C, r);
            m.box(x - .5f * s, y + .62f * s, z - .42f * s, s, .5f * s, .84f * s, Mesh.shade(c, .88), Mesh.PLAIN);
            m.box(x - .4f * s, y + .55f * s, z - .52f * s, .8f * s, .6f * s, 1.04f * s, Mesh.shade(c, .94), Mesh.PLAIN);
            m.box(x - .34f * s, y + 1.05f * s, z - .34f * s, .68f * s, .34f * s, .68f * s, Mesh.shade(c, 1.06), Mesh.PLAIN);
        }
    }
}
