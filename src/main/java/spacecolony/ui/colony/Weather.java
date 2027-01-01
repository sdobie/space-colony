package spacecolony.ui.colony;

import spacecolony.voxel.Mesh;
import spacecolony.world.ColonyMap;

/** What moves on a world with nobody doing it (Plan 18): dust on the wind, plumes, geysers, drifting rocks, clouds. */
final class Weather {
    private Weather() {}

    private static final int N = ColonyMap.SIZE;

    /** {@code time} runs with the animation. */
    static void draw(Mesh m, ColonyMap land, Look look, double time) {
        switch (land.terrain()) {
            case CANYON -> { dust(m, land, time, 0xD9996E, 46); devil(m, land, time); }
            case LAVA -> { dust(m, land, time, 0xD8B878, 30); sparks(m, land, time); }
            case VOLCANO -> plume(m, land, time);
            case ICE -> geysers(m, land, time);
            case ROCK -> drift(m, look, time);
            case DECK -> clouds(m, time);
            default -> { }
        }
    }

    private static double frac(double v) { return v - Math.floor(v); }

    /** Streaks of dust along the wind, low over the ground. */
    private static void dust(Mesh m, ColonyMap land, double t, int rgb, int count) {
        for (int i = 0; i < count; i++) {
            double way = frac(t * (.035 + .03 * Mesh.hash(i, 1, 21)) + Mesh.hash(i, 2, 21));
            double x = way * N, z = Mesh.hash(i, 3, 21) * N + Math.sin(way * 9 + i) * 1.5;
            int tx = (int) x, tz = (int) Math.floor(z);
            if (!ColonyMap.inside(tx, tz)) continue;
            float s = (float) (.10 + .10 * Mesh.hash(i, 4, 21)) * (float) Math.min(1, 6 * Math.min(way, 1 - way));
            if (s < .03) continue;
            m.box((float) x, land.y(tx, tz) + .15f + (float) Mesh.hash(i, 5, 21) * 1.3f, (float) z, s * 5, s * .5f, s, rgb, Mesh.PLAIN);
        }
    }

    /** One thin whirlwind that wanders across the plain in front of town. */
    private static void devil(Mesh m, ColonyMap land, double t) {
        double way = frac(t / 70);
        if (way > .6) return;
        double grow = Math.min(1, 8 * Math.min(way, .6 - way)), cx = 4 + way / .6 * 48, cz = 46 + 5 * Math.sin(way * 14);
        int tx = (int) cx, tz = Math.clamp((int) cz, 0, N - 1);
        float y = land.y(tx, tz);
        for (int i = 0; i < 60; i++) {
            double up = i / 60.0, a = t * 5 + i * .9, r = (.15 + up * 1.1) * grow;
            float s = (float) ((.16 + .2 * up) * grow);
            m.box((float) (cx + Math.cos(a) * r + Math.sin(t * .8 + up * 3) * up * .8) - s / 2, y + (float) (up * 7 * grow), (float) (cz + Math.sin(a) * r) - s / 2,
                s, s, s, Mesh.mix(0xB8714A, 0xDDAA82, up), Mesh.PLAIN);
        }
    }

    /** Embers off the lava. */
    private static void sparks(Mesh m, ColonyMap land, double t) {
        for (int i = 0, lit = 0; i < 400 && lit < 26; i++) {
            int x = (int) (Mesh.hash(i, 1, 22) * N), z = (int) (Mesh.hash(i, 2, 22) * N);
            if (!land.lava(x, z)) continue;
            lit++;
            double age = frac(t * .22 + Mesh.hash(i, 3, 22));
            float s = (float) (.1 * (1 - age));
            m.box((float) (x + .5 + Math.sin(i + age * 5) * .4), (float) (land.y(x, z) + age * 2.2), z + .5f, s, s, s, age < .5 ? 0xFFC860 : 0xF0702A, Mesh.GLOW);
        }
    }

    /** Io's volcano: a fountain of fire under a tall umbrella of sulphur. */
    private static void plume(Mesh m, ColonyMap land, double t) {
        sparks(m, land, t);
        float cx = 9.5f, cz = 8.5f, y = land.y(9, 8);
        for (int i = 0; i < 36; i++) {
            double age = frac(t * .5 + Mesh.hash(i, 1, 23)), a = Mesh.hash(i, 2, 23) * 6.28, out = age * (.6 + 2.2 * Mesh.hash(i, 3, 23));
            float s = (float) (.34 * (1 - age * .6));
            m.box((float) (cx + Math.cos(a) * out) - s / 2, (float) (y + 9 * age - 8 * age * age), (float) (cz + Math.sin(a) * out) - s / 2, s, s, s,
                Mesh.mix(0xFFE08A, 0xE8501E, age), Mesh.GLOW);
        }
        for (int i = 0; i < 110; i++) {
            double age = frac(t * .05 + Mesh.hash(i, 4, 23)), a = Mesh.hash(i, 5, 23) * 6.28, out = Math.pow(age, 1.6) * (3 + 8 * Mesh.hash(i, 6, 23));
            double up = 15 * (1 - Math.pow(1 - Math.min(1, age * 1.5), 2)) - Math.max(0, age - .6) * 14;
            float s = (float) ((.35 + 1.3 * age) * Math.min(1, (1 - age) * 4));
            if (s < .1) continue;
            m.box((float) (cx + Math.cos(a) * out) - s / 2, (float) (y + up), (float) (cz + Math.sin(a) * out) - s / 2, s, s * .7f, s, Mesh.mix(0xC9A24A, 0xEFE6B4, age), Mesh.PLAIN);
        }
    }

    /** Two geysers on Europa that take turns, and a fall of glittering ice. */
    private static void geysers(Mesh m, ColonyMap land, double t) {
        for (int g = 0; g < 2; g++) {
            int x = g == 0 ? 7 : 48, z = g == 0 ? 47 : 9;
            double beat = frac(t / 26 + g * .5);
            if (beat > .45) continue;
            double force = Math.min(1, 9 * Math.min(beat, .45 - beat));
            for (int i = 0; i < 60; i++) {
                double age = frac(t * .45 + Mesh.hash(i, g, 24)), a = Mesh.hash(i, 2, 24) * 6.28, out = age * age * 2.2 * Mesh.hash(i, 3, 24);
                float s = (float) ((.14 + .5 * age) * Math.min(1, (1 - age) * 4) * force);
                if (s < .05) continue;
                m.box((float) (x + Math.cos(a) * out) - s / 2, (float) (land.y(x, z) + force * (14 * age - 7 * age * age)), (float) (z + Math.sin(a) * out) - s / 2, s, s, s,
                    Mesh.mix(0xFFFFFF, 0xBFE0F2, age), Mesh.PLAIN);
            }
        }
        for (int i = 0; i < 40; i++) {
            double way = frac(t * .05 + Mesh.hash(i, 5, 24));
            m.box((float) (Mesh.hash(i, 6, 24) * N + way * 3), (float) (9 - way * 7), (float) (Mesh.hash(i, 7, 24) * N), .06f, .06f, .06f, 0xF4FBFF, Mesh.GLOW);
        }
    }

    /** Small rocks that keep an asteroid company. */
    private static void drift(Mesh m, Look look, double t) {
        for (int i = 0; i < 16; i++) {
            double a = Mesh.hash(i, 1, 25) * 6.28 + t * (.006 + .008 * Mesh.hash(i, 2, 25)), r = 36 + 18 * Mesh.hash(i, 3, 25);
            float s = (float) (.7 + 2.4 * Math.pow(Mesh.hash(i, 4, 25), 2)), x = (float) (29 + Math.cos(a) * r), z = (float) (27 + Math.sin(a) * r),
                y = (float) (-7 + 16 * Mesh.hash(i, 5, 25) + Math.sin(t * .2 + i) * .5);
            m.box(x - s / 2, y, z - s / 2, s, s * .7f, s * .9f, look.rock(), Mesh.PLAIN);
            m.box(x - s * .3f, y + s * .7f, z - s * .35f, s * .6f, s * .25f, s * .6f, look.topAlt(), Mesh.PLAIN);
            m.box(x + s * .5f, y + s * .15f, z - s * .2f, s * .25f, s * .4f, s * .5f, look.rockAlt(), Mesh.PLAIN);
        }
    }

    /** The tops of Jovian's clouds, sliding by under the platform in bands. */
    private static void clouds(Mesh m, double t) {
        for (int band = 0; band < 14; band++) for (int i = 0; i < 15; i++) {
            int id = band * 15 + i;
            double speed = (band % 3 == 0 ? -.5 : .8) * (.6 + Mesh.hash(band, 1, 26)), span = 190;
            double x = frac((i * 12.7 + 9 * Mesh.hash(id, 2, 26) + t * speed) / span) * span - 67, z = -62 + band * 12 + 6 * Mesh.hash(id, 3, 26);
            float w = (float) (11 + 9 * Mesh.hash(id, 4, 26)), h = (float) (1.5 + 3 * Mesh.hash(id, 5, 26)), d = (float) (9 + 5 * Mesh.hash(id, 6, 26));
            float in = (float) Math.min(1, .15 * Math.min(x + 67, span - 67 - x)); // grow in and out at the ends
            if (in < .1) continue;
            int c = Mesh.mix(band % 2 == 0 ? 0xEBD3AE : 0xC99C74, 0xF8ECD6, .55 * Mesh.hash(id, 7, 26));
            m.box((float) x - w * in / 2, -17 + h * .3f, (float) z, w * in, h * in, d, c, Mesh.PLAIN);
            m.box((float) x - w * in * .32f, -17 + h * 1.25f * in, (float) z + d * .2f, w * in * .6f, h * .5f * in, d * .6f, Mesh.mix(c, 0xFFFFFF, .3), Mesh.PLAIN);
        }
    }
}
