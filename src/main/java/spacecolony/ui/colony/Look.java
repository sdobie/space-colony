package spacecolony.ui.colony;

import spacecolony.voxel.Light;
import spacecolony.voxel.Mesh;

/**
 * The colours of a world (Plan 18): its ground and cliffs, its sky, the haze in its air, how strong
 * and what colour its sun is, and what its buildings are made of. {@code airless}: a black sky with
 * stars all day. {@code giant}: what hangs in the sky, or null.
 */
record Look(int top, int topAlt, int edge, int soil, int rock, int rockAlt, int ore, int oreAlt,
            int skyTop, int skyLow, int air, double haze, double sun, int sunlight, boolean airless,
            Light.Giant giant, Style style) {

    private static final int ORE = 0xC26A34, BRIGHT_ORE = 0xE28A3E;
    /** Low over the hills behind the town, half risen. */
    private static final Light.Giant JOVIAN = Light.Giant.at(-.42, .14, -.88, .25, 0xE6CFA8, 0xB9825A);

    static Look of(String bodyId) {
        return switch (bodyId) {
            case "earth" -> new Look(0x7CA548, 0x628F3C, 0x6E9B3C, 0x8F6B45, 0x9C8F7E, 0x8E8272, ORE, BRIGHT_ORE,
                0x70A8D6, 0xD0E0EC, 0xD0E0EC, 0, 1, 0xFFFFFF, false, null, Style.EARTH);
            case "mars" -> new Look(0xC2744A, 0xA85A38, 0xB0613C, 0x9A4E32, 0xB87850, 0x8A4630, 0x5E4A58, 0x8C7C94,
                0xB99078, 0xEBCBA8, 0xD9A27A, .16, .96, 0xFFE9D2, false, null, Style.MARS);
            case "venus" -> new Look(0x8E7650, 0x75603F, 0x6B563A, 0x54452F, 0x4A3F34, 0x3A322B, 0xC9A648, 0xE8CE6A,
                0xC79A48, 0xEFD390, 0xE0B868, .42, .86, 0xFFE2A4, false, null, Style.VENUS);
            case "io" -> new Look(0xDCC75A, 0xC9A63E, 0xB98C3A, 0xA87436, 0x7E5E3A, 0x5E4632, 0xC2502E, 0xE67A3A,
                0x07080E, 0x1C1A22, 0x1C1A22, 0, .9, 0xFFF4DC, true, JOVIAN, Style.IO);
            case "europa" -> new Look(0xDDE8EE, 0xC2D6E2, 0xAFCBDC, 0x8FB7D0, 0x7FACC9, 0x6797B8, 0x8C5A48, 0xB87C5E,
                0x060A14, 0x1A2638, 0x1A2638, 0, .84, 0xEFF6FF, true, JOVIAN, Style.EUROPA);
            case "jovian" -> new Look(0xAEB7BE, 0x9EA8B0, 0xE8842C, 0xD8DADB, 0x8D969E, 0x7A838C, 0x2F6C78, 0x49A0AC,
                0xA87C5C, 0xF1DCBC, 0xE6C9A0, .22, .92, 0xFFEFD6, false, null, Style.JOVIAN);
            case "belt-a", "belt-b", "belt-c" -> new Look(0x7D756E, 0x67605B, 0x6E6660, 0x5C5550, 0x554E4A, 0x464040, 0x9C7B3C, 0xD2AC5A,
                0x05060B, 0x0C0E16, 0x0C0E16, 0, .96, 0xFFFBF2, true, null, Style.ROCK);
            default -> new Look(0xA29A92, 0x8C847D, 0x857D76, 0x766F69, 0x6F6862, 0x5F5954, ORE, BRIGHT_ORE,
                0x07080C, 0x1B1A1C, 0x1B1A1C, 0, 1.12, 0xFFF6E6, true, null, Style.ROCK);
        };
    }

    /** The sun's colour channel {@code shift} (16, 8 or 0) as a multiplier. */
    double sunlight(int shift) { return ((sunlight >> shift) & 255) / 255.0 * sun; }

    int ore(double r) { return r > .9 ? oreAlt : Mesh.mix(ore, oreAlt, r * .3); }
}
