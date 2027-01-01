package spacecolony.ui.colony;

import spacecolony.voxel.Light;
import spacecolony.voxel.Mesh;

/**
 * The light over a colony (Plan 17). A game day is far too short to show as a day, so sun and moon
 * follow the animation clock, which runs faster at higher speeds and stops with the game.
 */
final class Daylight {
    private Daylight() {}

    /** Seconds of animation from one morning to the next. */
    static final double ROUND = 100;
    private static final double DUSK = .60, NIGHT = .69, DAWN = .88;
    private static final int DUST = 0xB08A5E;

    /** How dark it is at {@code clock}: 0 by day, 1 at night, gently between. */
    static double night(double clock) {
        double p = clock / ROUND - Math.floor(clock / ROUND);
        if (p < DUSK) return 0;
        if (p < NIGHT) return ease((p - DUSK) / (NIGHT - DUSK));
        return p < DAWN ? 1 : 1 - ease((p - DAWN) / (1 - DAWN));
    }

    private static double ease(double t) { return t * t * (3 - 2 * t); }

    /**
     * {@code dust}: 0 for clear air, up to 1. {@code flare}: a solar flare is lighting up the sky.
     * {@code power}: the share of what the town needs that it has.
     */
    static Light at(double clock, Look look, double dust, boolean flare, double power) {
        double n = night(clock), glow = 4 * n * (1 - n); // low sun, morning and evening
        double sky0 = look.airless() ? .84 : 1, sun = (1 - n) * (1 - .25 * glow) + n * .30;
        double r = 1.06 + .16 * glow - .50 * n, g = 1 - .20 * glow - .28 * n, b = .84 - .30 * glow + .22 * n;
        double sky = (1 - .36 * n) * sky0;
        double sr = .94 - .20 * n + .06 * glow, sg = 1 - .08 * n, sb = 1.10 + .20 * n;
        int top = Mesh.mix(Mesh.mix(look.skyTop(), 0x0B1430, .92 * n), 0x6C5A8E, look.airless() ? 0 : .35 * glow);
        int low = Mesh.mix(Mesh.mix(look.skyLow(), 0x24365C, .88 * n), 0xF2A468, look.airless() ? 0 : .62 * glow);
        if (dust > 0) {
            int air = Mesh.shade(DUST, 1 - .72 * n);
            sun *= 1 - .45 * dust;
            top = Mesh.mix(top, air, .75 * dust);
            low = Mesh.mix(low, air, .85 * dust);
        }
        if (flare) {
            // Slow curtains of colour: never faster than one change in three seconds.
            double wave = .5 + .5 * Math.sin(clock * 1.1), slow = .5 + .5 * Math.sin(clock * .47 + 1);
            int curtain = Mesh.mix(0x42D79A, 0xA45CE0, wave);
            top = Mesh.mix(top, curtain, .35 + .25 * slow);
            low = Mesh.mix(low, curtain, .18 + .12 * slow);
            sg += .14 * (1 - wave) * (.6 + .4 * slow);
            sr += .14 * wave - .05 * (1 - wave);
            sb += .18 * wave;
            sun *= .88;
        }
        double s = .80 * sun;
        return new Light((float) (r * s * look.sunlight(16)), (float) (g * s * look.sunlight(8)), (float) (b * s * look.sunlight(0)), (float) (sr * sky), (float) (sg * sky), (float) (sb * sky),
            top, low, Mesh.shade(Mesh.mix(look.air(), DUST, dust > 0 ? dust / (dust + look.haze()) : 0), 1 - .72 * n), (float) Math.max(dust, look.haze()), (float) n, (float) Math.clamp(power, 0, 1), (float) ((look.airless() ? .55 + .45 * n : look.haze() > .1 ? n * .4 : n) * (1 - dust)), look.giant());
    }
}
