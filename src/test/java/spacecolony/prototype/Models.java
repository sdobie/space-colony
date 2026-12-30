package spacecolony.prototype;

/** The prototype's building models, eight voxels to a tile, doors facing +z before turning. */
final class Models {
    private Models() {}

    enum Type {
        HABITAT("Habitat", 3, 3), FARM("Farm", 4, 4), PUMP("Water pump", 2, 3), SOLAR("Solar array", 3, 3),
        MINE("Mine", 3, 3), REFINERY("Refinery", 3, 3), FACTORY("Factory", 4, 3), LAB("Research lab", 3, 3),
        STORE("Storage yard", 2, 2), SPACEPORT("Spaceport", 8, 8);
        final String label; final int w, d;
        Type(String label, int w, int d) { this.label = label; this.w = w; this.d = d; }
    }

    static final int CREAM = 0xEADFC6, TERRA = 0xC4603A, STEEL = 0x97A3AE, DARK = 0x46505C, WOOD = 0xA8743F,
        DWOOD = 0x74502E, GLASS = 0x8CCBE0, LIT = 0xFFE09A | Vox.GLOW, SOIL = 0x6B4A30, LEAF = 0x6FA83C, WHEAT = 0xD9B44A,
        STONE = 0x9A958A, CONCRETE = 0xB9B7AE, WHITE = 0xF2F1EC, ORANGE = 0xE8842C, NAVY = 0x24406E, TEAL = 0x3C9C94;

    static Vox of(Type t) {
        return switch (t) {
            case HABITAT -> habitat(); case FARM -> farm(); case PUMP -> pump(); case SOLAR -> solar(); case MINE -> mine();
            case REFINERY -> refinery(); case FACTORY -> factory(); case LAB -> lab(); case STORE -> store(); case SPACEPORT -> spaceport();
        };
    }

    private static void windows(Vox v, int x, int y, int z, int n, int step, boolean alongX) {
        for (int i = 0; i < n; i++) {
            int a = i * step;
            if (alongX) v.box(x + a, y, z, 2, 2, 1, LIT); else v.box(x, y, z + a, 1, 2, 2, LIT);
        }
    }

    private static Vox habitat() {
        Vox v = new Vox(24, 26, 24);
        v.box(1, 0, 1, 22, 1, 22, STONE);
        // Main house: two storeys, timber frame
        v.box(3, 1, 3, 18, 12, 11, CREAM);
        for (int x : new int[] {3, 9, 14, 20}) v.box(x, 1, 13, 1, 12, 1, DWOOD);
        for (int z : new int[] {3, 8, 13}) v.box(20, 1, z, 1, 12, 1, DWOOD);
        v.box(3, 7, 13, 18, 1, 1, DWOOD).box(20, 7, 3, 1, 1, 11, DWOOD);
        v.gable(2, 13, 2, 20, 13, TERRA);
        for (int j = 0; j < 5; j++) v.box(3, 13 + j, 3 + j, 18, 1, 11 - 2 * j, CREAM);
        for (int j = 0; j * 2 < 13; j++) { v.box(2, 13 + j, 2 + j, 20, 1, 1, TERRA); v.box(2, 13 + j, 14 - j, 20, 1, 1, TERRA); }
        v.box(6, 15, 5, 3, 8, 3, STONE).box(6, 22, 5, 3, 1, 3, DARK);
        // Front wing
        v.box(4, 1, 14, 9, 7, 6, CREAM);
        for (int j = 0; j < 5; j++) v.box(3 + j, 8 + j, 13, 11 - 2 * j, 1, 8, j % 2 == 0 ? TERRA : Mesh.shade(TERRA, .92));
        v.box(7, 1, 19, 3, 5, 1, DWOOD);
        windows(v, 5, 9, 13, 1, 4, true); windows(v, 11, 9, 13, 1, 4, true); windows(v, 16, 9, 13, 1, 4, true);
        windows(v, 16, 3, 13, 1, 4, true);
        windows(v, 20, 9, 5, 2, 5, false); windows(v, 20, 3, 5, 2, 5, false);
        windows(v, 6, 9, 3, 3, 5, true); windows(v, 6, 3, 3, 3, 5, true); windows(v, 3, 9, 5, 2, 5, false);
        // Porch, garden and a bench
        v.box(14, 1, 15, 8, 1, 7, WOOD);
        v.box(15, 2, 20, 6, 1, 1, DWOOD).box(21, 2, 15, 1, 2, 6, WOOD);
        v.box(1, 1, 21, 5, 2, 2, LEAF); v.set(2, 3, 21, 0xE86A8A); v.set(4, 3, 22, 0xF3D35A);
        return v;
    }

    private static Vox farm() {
        Vox v = new Vox(32, 16, 32);
        v.box(0, 0, 0, 32, 1, 32, SOIL);
        for (int z = 1; z < 31; z += 3) for (int x = 1; x < 31; x++) {
            if (x > 19 && z < 14) continue;
            boolean wheat = z > 15;
            int hgt = 2 + (int) (Mesh.hash(x, z, 9) * 2) + (wheat ? 1 : 0);
            if (x % 10 == 0) continue;
            v.box(x, 1, z, 1, hgt, 2, wheat ? (Mesh.hash(x, 1, z) > .5 ? WHEAT : 0xC99F3A) : (Mesh.hash(x, 2, z) > .4 ? LEAF : 0x578E30));
        }
        for (int i = 0; i < 32; i += 4) { v.box(i, 1, 31, 1, 3, 1, WOOD); v.box(31, 1, i, 1, 3, 1, WOOD); }
        v.box(0, 2, 31, 32, 1, 1, WOOD).box(31, 2, 0, 1, 1, 32, WOOD).clear(9, 1, 31, 3, 3, 1);
        // Barn
        v.box(20, 1, 1, 10, 7, 11, 0xB0452F);
        for (int j = 0; j < 6; j++) v.box(19 + j, 8 + j, 0, 12 - 2 * j, 1, 13, j % 2 == 0 ? 0x5B5F66 : 0x666B73);
        v.box(23, 1, 11, 4, 5, 1, WHITE).box(24, 1, 11, 2, 4, 1, DWOOD);
        v.box(29, 3, 4, 1, 2, 2, LIT);
        return v;
    }

    /** Front row hangs over the water. */
    private static Vox pump() {
        Vox v = new Vox(16, 20, 24);
        v.box(1, 0, 0, 14, 1, 24, WOOD);
        for (int z = 17; z < 24; z += 5) v.box(1, 0, z, 1, 3, 1, DWOOD).box(14, 0, z, 1, 3, 1, DWOOD);
        v.box(2, 1, 2, 8, 8, 9, CREAM).box(2, 1, 10, 1, 8, 1, DWOOD).box(9, 1, 10, 1, 8, 1, DWOOD).box(9, 1, 2, 1, 8, 1, DWOOD);
        for (int j = 0; j < 5; j++) v.box(1 + j, 9 + j, 1, 10 - 2 * j, 1, 11, j % 2 == 0 ? TEAL : Mesh.shade(TEAL, .92));
        v.box(4, 1, 10, 3, 5, 1, DWOOD).box(9, 4, 5, 1, 2, 2, LIT);
        // Tank and pipe
        v.cyl(13, 1, 4, 2.6, 9, STEEL).cyl(13, 10, 4, 2, 1, DARK);
        v.box(12, 2, 6, 2, 2, 14, STEEL).box(12, 0, 19, 2, 3, 2, DARK);
        return v;
    }

    private static Vox solar() {
        Vox v = new Vox(24, 14, 24);
        v.box(0, 0, 0, 24, 1, 24, 0xA9A38F);
        for (int r = 0; r < 3; r++) {
            int z = 1 + r * 7;
            for (int j = 0; j < 5; j++) for (int x = 1; x < 23; x++) {
                boolean frame = x % 7 == 1 || j == 0 || j == 4;
                v.box(x, 3 + 4 - j, z + j, 1, 1, 1, frame ? 0xC9D2DA : (Mesh.hash(x, j, r) > .5 ? 0x2B5AA6 : 0x244C90));
                if ((x == 4 || x == 19) && j == 2) v.box(x, 1, z + j, 1, 4, 1, DARK);
            }
        }
        v.box(19, 1, 21, 4, 4, 2, STEEL).set(20, 3, 22, 0x7CFF9A | Vox.GLOW);
        return v;
    }

    private static Vox mine() {
        Vox v = new Vox(24, 32, 24);
        v.box(1, 0, 1, 22, 1, 22, 0x8B7E6A);
        // Headframe
        for (int j = 0; j < 22; j++) {
            int in = j / 7;
            v.box(4 + in, 1 + j, 4 + in, 2, 1, 2, WOOD).box(13 - in, 1 + j, 4 + in, 2, 1, 2, WOOD)
             .box(4 + in, 1 + j, 13 - in, 2, 1, 2, WOOD).box(13 - in, 1 + j, 13 - in, 2, 1, 2, WOOD);
        }
        for (int j : new int[] {7, 14, 21}) { int in = j / 7; v.box(4 + in, j, 4 + in, 11 - 2 * in, 1, 11 - 2 * in, DWOOD).clear(6 + in, j, 6 + in, 7 - 2 * in, 1, 7 - 2 * in); }
        v.box(6, 22, 6, 7, 1, 7, DWOOD);
        v.box(6, 1, 6, 7, 1, 7, 0x1B1A1C);
        // Winding house
        v.box(16, 1, 3, 7, 7, 9, 0x8F4B33);
        for (int j = 0; j < 4; j++) v.box(15 + j, 8 + j, 2, 9 - 2 * j, 1, 11, DARK);
        v.box(22, 3, 5, 1, 2, 2, LIT).box(18, 1, 11, 2, 4, 1, DWOOD);
        // Ore heap and rails
        for (int j = 0; j < 4; j++) v.box(15 + j, 1 + j, 15 + j, 8 - 2 * j, 1, 7 - 2 * j, j % 2 == 0 ? 0xB06A3C : 0x9A5B35);
        v.box(7, 1, 15, 1, 1, 8, STEEL).box(11, 1, 15, 1, 1, 8, STEEL);
        for (int z = 16; z < 23; z += 2) v.box(6, 1, z, 7, 1, 1, DWOOD).set(7, 1, z, STEEL);
        return v;
    }

    private static Vox refinery() {
        Vox v = new Vox(24, 34, 24);
        v.box(0, 0, 0, 24, 1, 24, CONCRETE);
        v.box(2, 1, 2, 13, 10, 11, 0x7F8B97).box(2, 11, 2, 13, 1, 11, DARK).box(2, 6, 12, 13, 1, 1, ORANGE).box(14, 6, 2, 1, 1, 11, ORANGE);
        windows(v, 4, 7, 12, 3, 4, true); windows(v, 14, 7, 4, 2, 4, false);
        v.box(6, 1, 12, 4, 4, 1, DARK).box(7, 1, 12, 2, 3, 1, 0xFF9A3C | Vox.GLOW);
        v.cyl(5, 12, 5, 2.1, 18, 0xA5523A).cyl(5, 26, 5, 2.1, 2, WHITE);
        v.cyl(11, 12, 5, 1.6, 12, 0xA5523A).cyl(11, 22, 5, 1.6, 1, WHITE);
        v.cyl(19.5, 1, 6, 3.4, 13, WHITE).cyl(19.5, 14, 6, 2.6, 1, STEEL).cyl(19.5, 5, 6, 3.4, 1, TEAL).cyl(19.5, 10, 6, 3.4, 1, TEAL);
        v.cyl(19.5, 1, 16, 3.4, 9, WHITE).cyl(19.5, 10, 16, 2.6, 1, STEEL).cyl(19.5, 5, 16, 3.4, 1, TEAL);
        v.box(15, 4, 5, 2, 1, 1, ORANGE).box(19, 8, 9, 1, 1, 5, ORANGE);
        v.box(3, 1, 16, 9, 3, 5, 0x8E5A36).box(4, 4, 17, 7, 1, 3, 0xB06A3C);
        return v;
    }

    private static Vox factory() {
        Vox v = new Vox(32, 24, 24);
        v.box(0, 0, 0, 32, 1, 24, CONCRETE);
        v.box(2, 1, 2, 27, 9, 14, 0xB5583E);
        for (int x : new int[] {2, 10, 19, 28}) v.box(x, 1, 15, 1, 9, 1, CREAM);
        v.box(28, 1, 2, 1, 9, 1, CREAM).box(2, 9, 15, 27, 1, 1, CREAM).box(28, 9, 2, 1, 1, 14, CREAM);
        // Saw-tooth roof with glass faces
        for (int s = 0; s < 3; s++) for (int j = 0; j < 6; j++) {
            v.box(2 + s * 9, 10 + j, 2, 9 - j - (j == 0 ? 0 : 1), 1, 14, 0x5F6B78);
            v.box(2 + s * 9 + 9 - j - (j == 0 ? 1 : 2), 10 + j, 3, 1, 1, 12, GLASS);
        }
        windows(v, 4, 4, 15, 2, 4, true); windows(v, 21, 4, 15, 2, 4, true); windows(v, 28, 4, 5, 2, 5, false);
        v.box(12, 1, 15, 6, 6, 1, DARK).box(13, 1, 15, 4, 5, 1, STEEL);
        v.cyl(5, 10, 4, 1.7, 12, STEEL).cyl(5, 20, 4, 1.7, 1, ORANGE);
        // Loading yard
        v.box(3, 1, 18, 4, 4, 4, WOOD).box(8, 1, 19, 3, 3, 3, TEAL).box(4, 5, 19, 3, 2, 2, ORANGE).box(22, 1, 18, 7, 3, 4, STEEL);
        return v;
    }

    private static Vox lab() {
        Vox v = new Vox(24, 28, 24);
        v.box(0, 0, 0, 24, 1, 24, CONCRETE);
        v.cyl(9.5, 1, 9.5, 8.5, 7, WHITE).cyl(9.5, 8, 9.5, 8.7, 1, NAVY);
        v.dome(9.5, 9, 9.5, 7.6, GLASS);
        for (int j = 0; j < 8; j++) { double r = Math.sqrt(7.6 * 7.6 - j * j); for (int k = -8; k <= 8; k++) if (Math.abs(k) <= r) { v.set(9, 9 + j, 9 + k, WHITE); v.set(9 + k, 9 + j, 9, WHITE); } }
        v.box(15, 1, 12, 8, 6, 9, WHITE).box(15, 7, 12, 8, 1, 9, NAVY).box(18, 1, 20, 3, 5, 1, DARK);
        windows(v, 22, 3, 14, 2, 4, false); windows(v, 7, 4, 17, 1, 4, true); windows(v, 16, 4, 20, 1, 4, true);
        // Dish on a mast
        v.box(18, 8, 15, 1, 6, 1, STEEL);
        v.box(16, 14, 14, 5, 1, 4, WHITE).box(15, 15, 13, 7, 1, 6, WHITE).clear(16, 15, 14, 5, 1, 4).box(18, 15, 15, 1, 3, 1, ORANGE);
        v.box(3, 1, 20, 6, 2, 2, LEAF);
        return v;
    }

    private static Vox store() {
        Vox v = new Vox(16, 12, 16);
        v.box(0, 0, 0, 16, 1, 16, WOOD);
        v.box(1, 1, 1, 5, 5, 5, 0xB98A4E).box(7, 1, 1, 5, 5, 5, TEAL).box(2, 6, 1, 5, 4, 5, ORANGE);
        v.box(1, 1, 7, 4, 4, 4, STEEL).box(6, 1, 8, 6, 3, 4, 0xB98A4E).box(13, 1, 3, 2, 3, 8, STEEL);
        v.cyl(3, 1, 13.5, 1.7, 4, 0x3F78B5).cyl(7, 1, 13.5, 1.7, 4, 0x3F78B5).cyl(11, 1, 13.5, 1.7, 4, 0x3F78B5);
        return v;
    }

    private static Vox spaceport() {
        Vox v = new Vox(64, 62, 64);
        v.box(0, 0, 0, 64, 1, 64, CONCRETE);
        for (int i = 0; i < 64; i++) for (int k = 0; k < 64; k++) if (i % 16 == 0 || k % 16 == 0) v.set(i, 0, k, 0xA5A399);
        // Pad: a raised disc with hazard ring
        v.cyl(28, 1, 28, 19, 2, 0x8C8D8B).cyl(28, 2, 28, 17, 1, 0xD9A32B).cyl(28, 2, 28, 15, 1, 0x7B7D7E).cyl(28, 2, 28, 6, 1, 0x3A3C40);
        // Gantry
        for (int y = 3; y < 52; y++) {
            v.box(12, y, 24, 1, 1, 1, ORANGE).box(12, y, 31, 1, 1, 1, ORANGE).box(18, y, 24, 1, 1, 1, ORANGE).box(18, y, 31, 1, 1, 1, ORANGE);
            if (y % 7 == 0) v.box(12, y, 24, 7, 1, 8, ORANGE).clear(13, y, 25, 5, 1, 6);
            int p = y % 14; int q = p < 7 ? p : 13 - p;
            v.set(12 + q, y, 31, 0xC46F22); v.set(18, y, 24 + q, 0xC46F22);
        }
        v.box(12, 52, 24, 7, 1, 8, DARK).box(15, 53, 27, 1, 6, 1, STEEL).set(15, 59, 27, 0xFF5040 | Vox.GLOW);
        v.box(19, 40, 27, 5, 1, 2, STEEL).box(19, 22, 27, 5, 1, 2, STEEL);
        // Control tower and hangar
        v.box(52, 1, 44, 8, 20, 8, WHITE).box(50, 21, 42, 12, 1, 12, NAVY).box(51, 22, 43, 10, 4, 10, GLASS).box(50, 26, 42, 12, 1, 12, WHITE).box(56, 27, 48, 1, 6, 1, STEEL);
        v.box(59, 8, 47, 1, 2, 2, LIT).box(59, 14, 47, 1, 2, 2, LIT).box(55, 1, 51, 3, 5, 1, DARK);
        v.box(6, 1, 50, 30, 8, 12, 0x7F8B97);
        for (int j = 0; j < 4; j++) v.box(6, 9 + j, 50 + j, 30, 1, 12 - 2 * j, j % 2 == 0 ? NAVY : Mesh.shade(NAVY, 1.1));
        v.box(10, 1, 61, 10, 7, 1, DARK).box(23, 1, 61, 10, 7, 1, DARK).box(6, 6, 61, 30, 1, 1, ORANGE);
        // Fuel spheres
        v.cyl(55, 1, 10, 5, 8, WHITE).dome(55, 9, 10, 5, WHITE).cyl(55, 5, 10, 5, 1, ORANGE);
        v.cyl(55, 1, 24, 5, 8, WHITE).dome(55, 9, 24, 5, WHITE).cyl(55, 5, 24, 5, 1, ORANGE);
        v.box(47, 2, 10, 4, 1, 1, STEEL).box(47, 2, 24, 4, 1, 1, STEEL).box(46, 2, 10, 1, 1, 15, STEEL);
        return v;
    }

    /** Stands on the pad; drawn apart from the spaceport so it can lift off. */
    static Vox rocket() {
        Vox v = new Vox(16, 50, 16);
        v.cyl(8, 0, 8, 3, 3, DARK).cyl(8, 3, 8, 5, 27, WHITE).cyl(8, 9, 8, 5, 2, ORANGE).cyl(8, 26, 8, 5, 2, NAVY);
        v.cyl(8, 30, 8, 4.3, 8, WHITE).cyl(8, 38, 8, 3.6, 3, ORANGE).cyl(8, 41, 8, 2.6, 3, ORANGE).cyl(8, 44, 8, 1.5, 3, ORANGE).cyl(8, 47, 8, .9, 2, DARK);
        for (int j = 0; j < 9; j++) { int r = 3 - j / 3; v.box(13, 1 + j, 7, r, 1, 2, ORANGE).box(3 - r, 1 + j, 7, r, 1, 2, ORANGE).box(7, 1 + j, 13, 2, 1, r, ORANGE).box(7, 1 + j, 3 - r, 2, 1, r, ORANGE); }
        v.box(12, 32, 7, 1, 2, 2, GLASS).box(7, 32, 12, 2, 2, 1, GLASS);
        return v;
    }

    /** Wooden poles and planks around a site while it goes up. */
    static Vox scaffold(int w, int d, int h) {
        int W = w * 8, D = d * 8;
        Vox v = new Vox(W, h + 3, D);
        for (int x = 0; x < W; x += Math.max(1, (W - 1) / (w))) for (int z = 0; z < D; z++) if (z == 0 || z == D - 1) v.box(x, 0, z, 1, h + 2, 1, WOOD);
        for (int z = 0; z < D; z += Math.max(1, (D - 1) / (d))) for (int x = 0; x < W; x++) if (x == 0 || x == W - 1) v.box(x, 0, z, 1, h + 2, 1, WOOD);
        for (int y = 5; y < h + 2; y += 6) { v.box(0, y, 0, W, 1, 1, DWOOD).box(0, y, D - 1, W, 1, 1, DWOOD).box(0, y, 0, 1, 1, D, DWOOD).box(W - 1, y, 0, 1, 1, D, DWOOD); }
        return v;
    }
}
