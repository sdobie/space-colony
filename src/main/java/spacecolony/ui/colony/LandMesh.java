package spacecolony.ui.colony;

import spacecolony.voxel.Mesh;
import spacecolony.world.ColonyMap;
import spacecolony.world.SimplexNoise;
import spacecolony.world.Terrain;

/** Turns a {@link ColonyMap} into coloured ground, cliffs and water, and scatters what grows on it. */
final class LandMesh {
    private LandMesh() {}

    private static final int N = ColonyMap.SIZE, PLAIN = ColonyMap.PLAIN;
    private static final float STEP = ColonyMap.STEP;

    static Mesh ground(ColonyMap land, Look look) {
        SimplexNoise noise = new SimplexNoise(land.seed());
        Mesh m = new Mesh();
        int sub = 4;
        float s = 1f / sub;
        for (int x = 0; x < N; x++) for (int z = 0; z < N; z++) {
            if (land.gone(x, z)) continue;
            int h = land.height(x, z);
            boolean wet = land.water(x, z), shore = !wet && beside(land, x, z, true);
            for (int i = 0; i < sub; i++) for (int k = 0; k < sub; k++) {
                int gx = x * sub + i, gz = z * sub + k;
                double r = Mesh.hash(gx, 3, gz), patch = noise.fractal(gx * .035, gz * .035, 3, 3, .5, 2);
                int c, mat = Mesh.PLAIN;
                if (!land.living()) {
                    c = paint(land, look, noise, x, z, gx, gz, h, r, patch);
                    if (c < 0) { c &= 0xffffff; mat = Mesh.GLOW; }
                } else if (wet) c = 0xB9A070;
                else if (shore) c = Mesh.mix(0xC4AE7C, 0x8CA254, r > .75 ? .5 : 0);
                else if (h > PLAIN + 9) c = Mesh.mix(0xA8A49A, 0xE9ECEE, h > PLAIN + 13 ? .8 : .15);
                else {
                    c = Mesh.mix(look.top(), look.topAlt(), Math.max(0, Math.min(1, .5 + patch * 1.3)));
                    if (h > PLAIN + 5) c = Mesh.mix(c, 0x97946F, .45);
                }
                if (land.ore(x, z) && r > .8 && land.terrain() != Terrain.DECK) c = r > .92 ? look.oreAlt() : look.ore();
                if (mat == Mesh.PLAIN) c = Mesh.shade(c, (.955 + .09 * r) * (1 - corner(land, x, z, h, i, k, sub)));
                m.face(Mesh.PY, x + i * s, h * STEP, z + k * s, s, s, c, mat);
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
        int o = land.height(x + dx, z + dz), low = o >= 0 ? o : land.terrain() == Terrain.DECK ? PLAIN - 3
            : land.terrain() == Terrain.ROCK ? 1 - (int) (11 * Mesh.hash(x / 2, 4, z / 2) + 3 * Mesh.hash(x, 5, z)) : -5;
        boolean wet = land.water(x, z), ore = land.ore(x, z);
        for (int l = low; l < h; l++) for (int i = 0; i < 4; i++) for (int j = 0; j < 2; j++) {
            int along = (dx != 0 ? z : x) * 4 + i, up = l * 2 + j, below = h * 2 - up;
            double r = Mesh.hash(along, up, dir + 40);
            int c = below == 1 && !wet ? look.edge() : below <= 3 && h <= PLAIN + 6 ? look.soil() : (l & 1) == 0 ? look.rock() : look.rockAlt();
            if (l < 2) c = Mesh.shade(c, Math.max(.45, .8 + Math.min(0, l) * .04));
            if (land.lava(x, z)) c = below < 2 ? 0xC8481C : look.rockAlt();
            if (land.terrain() == Terrain.DECK) c = below == 1 ? look.edge() : along % 8 == 0 ? look.rockAlt() : below == 3 ? 0x3A4048 : look.soil();
            if (ore && land.terrain() != Terrain.DECK && below > (h - low > 1 ? 2 : 0) && r > .72) c = r > .88 ? look.oreAlt() : look.ore();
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
            if (!land.firm(x, z) || cleared[x][z] || land.living() && h > PLAIN + 9) continue;
            double r = Mesh.hash(x, 8, z);
            float fx = x + .3f + (float) Mesh.hash(x, 1, z) * .4f, fz = z + .3f + (float) Mesh.hash(x, 2, z) * .4f, y = h * STEP;
            if (!land.living()) {
                thing(m, land, look, x, z, fx, y, fz, r);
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

    /** Ground colour away from Earth; negative for what glows. */
    private static int paint(ColonyMap land, Look look, SimplexNoise noise, int x, int z, int gx, int gz, int h, double r, double patch) {
        if (land.lava(x, z)) {
            double crust = noise.fractal(gx * .12, gz * .12, 9, 2, .5, 2);
            return crust > .22 ? 0x3A2620 : 0x80000000 | Mesh.mix(0xFFB23E, 0xD8401A, Math.clamp(.5 + crust * 1.6 + (r - .5) * .3, 0, 1));
        }
        int c = Mesh.mix(look.top(), look.topAlt(), Math.clamp(.5 + patch * 1.3, 0, 1));
        boolean town = h == PLAIN && x > 13 && x < 47 && z > 15 && z < 38;
        switch (land.terrain()) {
            case CANYON -> {
                // Ripples of sand, darker in the canyon and on the mesas
                double ripple = Math.sin(gz * .55 + 3 * noise.fractal(gx * .03, gz * .03, 2, 2, .5, 2) + gx * .12);
                if (h == PLAIN && ripple > .72) c = Mesh.shade(c, 1.1);
                if (h < PLAIN) c = Mesh.mix(c, 0x6E3524, .45);
                if (h > PLAIN + 3) c = Mesh.mix(c, 0xD79266, .35);
            }
            case LAVA -> {
                double crack = Math.abs(noise.fractal(gx * .03, gz * .03, 5, 2, .5, 2));
                if (crack < .012 && !town && h <= PLAIN + 2) return 0x80000000 | (r > .5 ? 0xF0702A : 0xD24E1C);
                if (crack < .03) c = Mesh.shade(c, .72);
                if (h < PLAIN) c = 0x3E332B;
            }
            case VOLCANO -> {
                double spot = noise.fractal(gx * .045, gz * .045, 8, 2, .5, 2);
                if (spot > .3) c = Mesh.mix(c, 0xF2EBC8, .7);
                else if (spot < -.34) c = Mesh.mix(c, 0xB4532C, .6);
                if (h > PLAIN + 9) c = Mesh.mix(c, 0x4A3A30, .7);
            }
            case ICE -> {
                double a = Math.abs(noise.fractal(gx * .018, gz * .018, 6, 2, .5, 2)), b = Math.abs(noise.fractal(gx * .03, gz * .012, 16, 2, .5, 2));
                if (a < .016 || b < .012) c = Mesh.mix(c, 0x9A5E48, .62);
                else if (a < .035) c = Mesh.mix(c, 0xB98E78, .28);
                if (h < PLAIN) c = 0x3F7BA6;
            }
            case DECK -> {
                // Plates with dark seams, and grilles over the vents
                boolean seam = gx % 16 == 0 || gz % 16 == 0;
                c = seam ? look.rockAlt() : ((gx / 16 + gz / 16) % 2 == 0 ? look.top() : look.topAlt());
                int px = gx / 16, pz = gz / 16;
                double plate = Mesh.hash(px, 3, pz);
                if (!seam && !town) {
                    if (plate > .84) c = (gx + gz) % 2 == 0 ? 0x4A525C : 0x5A636D; // open grating
                    else if (plate > .72) c = Mesh.mix(0x2E8C8A, c, .25);
                    else if (plate < .07 && (gx + gz) % 8 < 4) c = 0xE8A02C; // keep clear
                } else if (!seam && plate > .9) c = Mesh.shade(c, .9);
                if (land.ore(x, z)) c = gx % 2 == 0 ? 0x2A3038 : r > .6 ? look.oreAlt() : look.ore();
                else if (h > PLAIN && (gx + gz) % 16 < 1) c = look.edge();
            }
            default -> {
                if (h < PLAIN) c = Mesh.shade(c, .8);
                c = Mesh.shade(c, pocks(land.seed(), gx * .25, gz * .25));
            }
        }
        return c;
    }

    /** Old small craters, painted: a bright rim on the sunny side, a dark floor. One at most to each patch of seven tiles. */
    private static double pocks(long seed, double x, double z) {
        int px = (int) Math.floor(x / 7), pz = (int) Math.floor(z / 7), id = (int) (seed % 1000);
        double size = Mesh.hash(px, id, pz);
        if (size < .25) return 1;
        size = .6 + 2 * size * size;
        double cx = (px + .5) * 7 + (Mesh.hash(px, id + 1, pz) - .5) * 2.4, cz = (pz + .5) * 7 + (Mesh.hash(px, id + 2, pz) - .5) * 2.4;
        double dx = x - cx, dz = z - cz, d = Math.hypot(dx, dz) / size;
        if (d > 1.15) return 1;
        double facing = (dx - dz) / (size * 1.42); // the sun shines towards -x and +z
        return d > .82 ? 1.1 + .14 * facing : .8 - .12 * facing;
    }

    /** What lies about on a world where nothing grows. */
    private static void thing(Mesh m, ColonyMap land, Look look, int x, int z, float fx, float y, float fz, double r) {
        float s = .25f + (float) Mesh.hash(x, 5, z) * .6f;
        boolean town = x > 12 && x < 48 && z > 14 && z < 39;
        switch (land.terrain()) {
            case ICE -> {
                if (r > (town ? .985 : .93)) { // spires
                    float w = .22f + s * .35f;
                    for (int i = 0; i < 5; i++) m.box(fx - w / 2 + i * .03f, y + i * s * .55f, fz - w / 2, w * (1 - i * .18f), s * .56f, w * (1 - i * .18f), Mesh.mix(0x8FC4E2, 0xF2FAFF, i / 4.0), Mesh.PLAIN);
                } else if (r > .87) m.box(fx, y, fz, .3f * s + .1f, .12f, .25f * s + .1f, 0xCFE6F2, Mesh.PLAIN);
                return;
            }
            case VOLCANO -> {
                if (r > (town ? .98 : .94)) { // sulphur mounds
                    for (int i = 0; i < 3; i++) m.box(fx - s * (.6f - i * .18f), y + i * s * .22f, fz - s * (.5f - i * .15f), s * (1.2f - i * .36f), s * .23f, s * (1 - i * .3f), i == 2 ? 0xF6EFC4 : i == 1 ? 0xEBD25A : 0xC88A34, Mesh.PLAIN);
                    return;
                }
            }
            case LAVA -> {
                if (r > (town ? .985 : .94)) { // basalt columns
                    for (int i = 0; i < 5; i++) {
                        float a = .2f, dx = (i % 3 - 1) * .21f, dz = (i / 3) * .21f;
                        m.box(fx + dx, y, fz + dz, a, .3f + (float) Mesh.hash(x + i, 7, z) * 1.3f, a, Mesh.shade(0x4A4138, .85 + .3 * Mesh.hash(x, i, z)), Mesh.PLAIN);
                    }
                    return;
                }
            }
            case DECK -> {
                if (town || land.ore(x, z)) { if (r > .985) m.box(fx, y, fz, .3f, .3f, .3f, look.edge(), Mesh.PLAIN); return; }
                boolean rim = land.gone(x + 1, z) || land.gone(x - 1, z) || land.gone(x, z + 1) || land.gone(x, z - 1);
                if (rim) { // a rail with lights
                    m.box(x + .44f, y, z + .44f, .12f, .6f, .12f, 0xF4F2EC, Mesh.PLAIN);
                    if ((x + z) % 3 == 0) m.box(x + .41f, y + .6f, z + .41f, .18f, .14f, .18f, 0x7CF2E0, Mesh.GLOW);
                } else if (r > .965) { // tanks
                    for (int i = 0; i < 4; i++) m.box(fx - .3f, y + i * .3f, fz - .3f, .6f, .28f, .6f, i == 2 ? look.edge() : 0xF6EFE0, Mesh.PLAIN);
                } else if (r > .95) { // masts
                    m.box(fx, y, fz, .1f, 2.4f, .1f, 0x98A4AF, Mesh.PLAIN);
                    m.box(fx - .25f, y + 1.9f, fz, .6f, .08f, .1f, 0x98A4AF, Mesh.PLAIN);
                    m.box(fx - .02f, y + 2.4f, fz - .02f, .14f, .14f, .14f, 0xFF5A48, Mesh.GLOW);
                }
                return;
            }
            default -> { }
        }
        if (r > (town ? .96 : .92)) {
            m.box(fx - s / 2, y, fz - s / 2, s, s * .7f, s * .85f, look.rock(), Mesh.PLAIN);
            m.box(fx - s * .3f, y + s * .7f, fz - s * .3f, s * .55f, s * .25f, s * .5f, look.rockAlt(), Mesh.PLAIN);
        } else if (r > .86) m.box(fx, y, fz, .16f, .1f, .13f, look.rockAlt(), Mesh.PLAIN);
    }

    /** Four gas bags that hold a platform up, just outside its rim, each with a ring of light. */
    static Mesh floats(ColonyMap land) {
        Mesh m = new Mesh();
        if (land.terrain() != Terrain.DECK) return m;
        for (float[] c : new float[][] {{9, 6}, {50, 6}, {9, 42}, {50, 42}}) for (int i = 0; i < 24; i++) for (int k = 0; k < 24; k++) for (int j = 0; j < 16; j++) {
            double r = Math.sqrt(sq(i - 11.5) + sq(k - 11.5) + sq((j - 7.5) * 1.5));
            if (r > 11.8 || r < 10) continue;
            m.box(c[0] - 4.2f + i * .35f, -5.5f + j * .5f, c[1] - 4.2f + k * .35f, .35f, .5f, .35f, j == 8 ? 0xE8842C : j == 7 ? 0x3A4048 : Mesh.shade(0xF6EFE0, .9 + .012 * j), Mesh.PLAIN);
        }
        return m;
    }

    private static double sq(double v) { return v * v; }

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
