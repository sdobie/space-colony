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

    static final int WHITE = 0xF0EFEA, OFFWHITE = 0xDEDCD4, CONCRETE = 0xBDBCB6, PAVING = 0xCBC8BF, CHARCOAL = 0x3A4048,
        STEEL = 0x98A4AF, DARK = 0x4A525C, TIMBER = 0xB07A48, DTIMBER = 0x8C5E36, GLASS = 0x7FB9D2, LIT = 0xFFE3A6 | Vox.GLOW,
        SOIL = 0x6B4A30, LEAF = 0x6FA83C, SEDUM = 0x86A650, WHEAT = 0xD9B44A, ORANGE = 0xE8842C, POOL = 0x5CC4D8,
        SOLAR = 0x26456F, ORE = 0xB06A3C;

    static Vox of(Type t) {
        return switch (t) {
            case HABITAT -> habitat(); case FARM -> farm(); case PUMP -> pump(); case SOLAR -> solar(); case MINE -> mine();
            case REFINERY -> refinery(); case FACTORY -> factory(); case LAB -> lab(); case STORE -> store(); case SPACEPORT -> spaceport();
        };
    }

    /**
     * A block of curtain-wall glazing: thin dark mullions, glass that brightens towards the top as
     * if reflecting the sky, and the odd room with its lights on.
     */
    private static Vox glaze(Vox v, int x, int y, int z, int w, int h, int d) {
        for (int i = x; i < x + w; i++) for (int j = y; j < y + h; j++) for (int k = z; k < z + d; k++)
            v.set(i, j, k, pane(i + k, j - y, h, (i + k) / 4 * 7 + y, (i + k) % 4 == 0));
        return v;
    }

    private static int pane(int along, int up, int h, int room, boolean mullion) {
        if (mullion) return CHARCOAL;
        if (Mesh.hash(room, 11, 3) > .74) return LIT;
        double sky = h <= 1 ? .5 : up / (double) (h - 1);
        if ((along + up) % 9 == 1) sky += .35;
        return Mesh.mix(0x4F8FAE, 0xB4DDEA, Math.min(1, sky * .75));
    }

    /** A round glazed storey, with a mullion every few degrees. */
    private static Vox glazeRound(Vox v, double cx, int y, double cz, double r, int h) {
        for (int i = 0; i < v.w; i++) for (int k = 0; k < v.d; k++) {
            double dx = i + .5 - cx, dz = k + .5 - cz;
            if (dx * dx + dz * dz > r * r) continue;
            int a = (int) Math.floor((Math.atan2(dz, dx) + Math.PI) * r / 1.0);
            for (int j = 0; j < h; j++) v.set(i, y + j, k, pane(a, j, h, a / 4 * 5 + y, a % 4 == 0));
        }
        return v;
    }

    /** A planted roof with a white parapet, flush with the top of the box below it. */
    private static Vox greenRoof(Vox v, int x, int y, int z, int w, int d) {
        v.box(x, y, z, w, 1, d, WHITE);
        for (int i = x + 1; i < x + w - 1; i++) for (int k = z + 1; k < z + d - 1; k++) {
            double r = Mesh.hash(i, y, k);
            v.set(i, y, k, r > .9 ? 0xC9B34E : r > .5 ? SEDUM : 0x749548);
            if (r > .84 && r < .9) v.set(i, y + 1, k, LEAF);
        }
        return v;
    }

    private static Vox slats(Vox v, int x, int y, int z, int w, int h, int d) {
        for (int i = x; i < x + w; i++) for (int k = z; k < z + d; k++) v.box(i, y, k, 1, h, 1, (i + k) % 2 == 0 ? TIMBER : DTIMBER);
        return v;
    }

    /** Offset white storeys around a timber core, each roof a terrace for the one above. */
    private static Vox habitat() {
        Vox v = new Vox(24, 28, 24);
        v.box(0, 0, 0, 24, 1, 24, PAVING);
        v.box(1, 0, 18, 7, 1, 5, POOL);
        // Ground floor: set back, glass to the garden
        glaze(v, 3, 1, 3, 17, 5, 13);
        slats(v, 3, 1, 3, 5, 5, 13).box(11, 1, 15, 3, 5, 1, CHARCOAL);
        // First floor: a long white bar cantilevered to the right and front
        v.box(2, 6, 2, 22, 1, 17, WHITE);
        v.box(3, 7, 3, 20, 5, 14, WHITE);
        glaze(v, 5, 7, 16, 16, 5, 1); glaze(v, 22, 7, 5, 1, 5, 10); glaze(v, 5, 8, 3, 14, 3, 1);
        v.box(2, 12, 2, 22, 1, 17, WHITE);
        v.box(22, 1, 17, 1, 5, 1, CHARCOAL);
        // Second floor: turned across the bar, overhanging the front door
        v.box(3, 13, 1, 13, 5, 20, CHARCOAL);
        glaze(v, 4, 13, 20, 11, 5, 1); glaze(v, 15, 13, 4, 1, 5, 14);
        slats(v, 3, 13, 1, 13, 5, 2);
        v.box(2, 18, 1, 15, 1, 21, WHITE);
        // Terrace on the bar, green roof on top, a glass stair head
        for (int i = 17; i < 23; i++) for (int k = 3; k < 8; k++) if (Mesh.hash(i, 1, k) > .25) v.set(i, 13, k, Mesh.hash(i, 2, k) > .5 ? LEAF : SEDUM);
        for (int k = 3; k < 18; k += 1) v.set(23, 13, k, GLASS);
        v.box(18, 13, 11, 3, 1, 2, TIMBER);
        greenRoof(v, 3, 19, 2, 13, 19);
        glaze(v, 5, 19, 5, 5, 4, 5); v.box(4, 23, 4, 7, 1, 7, WHITE);
        // Garden
        v.box(20, 1, 20, 3, 2, 3, LEAF).box(10, 1, 21, 6, 1, 2, SEDUM).box(1, 1, 16, 5, 1, 1, TIMBER);
        return v;
    }

    /** Crop beds beside a glasshouse with growing racks lit inside. */
    private static Vox farm() {
        Vox v = new Vox(32, 18, 32);
        v.box(0, 0, 0, 32, 1, 32, SOIL);
        for (int z = 1; z < 31; z += 3) for (int x = 1; x < 31; x++) {
            if ((x > 16 && z < 18) || x == 15 || x == 16) continue;
            boolean wheat = x > 16 || z > 18;
            int hgt = 2 + (int) (Mesh.hash(x, z, 9) * 2);
            v.box(x, 1, z, 1, hgt, 2, wheat ? (Mesh.hash(x, 1, z) > .5 ? WHEAT : 0xC99F3A) : (Mesh.hash(x, 2, z) > .4 ? LEAF : 0x578E30));
        }
        v.box(15, 0, 0, 2, 1, 32, PAVING).box(0, 0, 31, 32, 1, 1, PAVING).box(31, 0, 0, 1, 1, 32, PAVING);
        // Irrigation boom across the beds
        v.box(0, 6, 25, 32, 1, 1, STEEL).box(0, 1, 25, 1, 5, 1, STEEL).box(31, 1, 25, 1, 5, 1, STEEL).box(15, 1, 25, 1, 5, 1, STEEL);
        // Glasshouse: white portal frames, planted shelves behind the glass
        for (int j = 0; j < 13; j++) {
            int in = j < 9 ? 0 : (j - 8) * 1 + (j > 10 ? 1 : 0);
            for (int x = 18 + in; x < 31 - in; x++) for (int z = 1; z < 18; z++) {
                boolean skin = x == 18 + in || x == 30 - in || z == 1 || z == 17 || j == 12 || j >= 9;
                if (!skin) continue;
                boolean end = z == 1 || z == 17, frame = (end ? x % 4 == 2 : z % 4 == 1) || j == 0;
                if (end && j >= 9 && (x == 18 + in || x == 30 - in)) frame = true;
                double g = Mesh.hash(x, j / 3, z / 2);
                int c = frame ? WHITE : j % 3 == 2 && j < 9 ? 0xCFE8E4 : j < 9 ? Mesh.mix(g > .5 ? 0x78B04A : 0x9CCB5E, 0xA9D6DE, .35) : 0xB9DEE8;
                v.set(x, 1 + j, z, c);
            }
        }
        v.box(23, 1, 17, 3, 5, 1, CHARCOAL);
        return v;
    }

    /** A glass pavilion on a concrete deck reaching over the water. Front row is wet. */
    private static Vox pump() {
        Vox v = new Vox(16, 18, 24);
        v.box(0, 0, 0, 16, 1, 24, CONCRETE).box(1, 0, 13, 14, 1, 10, PAVING);
        glaze(v, 2, 1, 2, 10, 6, 10);
        v.box(2, 1, 2, 3, 6, 10, WHITE).box(6, 1, 11, 2, 5, 1, CHARCOAL);
        v.box(0, 7, 0, 14, 1, 15, WHITE);
        greenRoof(v, 1, 8, 1, 12, 11);
        v.box(1, 1, 13, 1, 6, 1, CHARCOAL).box(12, 1, 13, 1, 6, 1, CHARCOAL);
        // Slim storage cylinder and intake pipes
        v.cyl(13.4, 1, 4, 2.5, 13, WHITE).cyl(13.4, 5, 4, 2.5, 1, POOL).cyl(13.4, 14, 4, 1.8, 1, CHARCOAL);
        v.box(12, 1, 7, 1, 1, 15, STEEL).box(14, 1, 7, 1, 1, 15, STEEL).box(12, 0, 21, 1, 1, 2, DARK).box(14, 0, 21, 1, 1, 2, DARK);
        for (int z = 14; z < 24; z++) v.set(0, 1, z, GLASS);
        return v;
    }

    private static Vox solar() {
        Vox v = new Vox(24, 14, 24);
        v.box(0, 0, 0, 24, 1, 24, PAVING).box(1, 0, 1, 22, 1, 22, 0x9FA58C);
        for (int r = 0; r < 3; r++) {
            int z = 1 + r * 7;
            for (int j = 0; j < 5; j++) for (int x = 1; x < 23; x++) {
                boolean frame = x % 7 == 1;
                v.box(x, 3 + 4 - j, z + j, 1, 1, 1, frame ? 0xD5DBE0 : (Mesh.hash(x, j, r) > .5 ? 0x2B4F86 : SOLAR));
                if ((x == 4 || x == 19) && j == 2) v.box(x, 1, z + j, 1, 4, 1, WHITE);
            }
        }
        v.box(18, 1, 20, 5, 5, 3, WHITE).box(18, 1, 22, 5, 1, 1, CHARCOAL).box(19, 3, 22, 3, 1, 1, 0x7CFFB0 | Vox.GLOW);
        return v;
    }

    private static Vox mine() {
        Vox v = new Vox(24, 32, 24);
        v.box(0, 0, 0, 24, 1, 24, CONCRETE);
        // Raking steel headframe
        for (int j = 0; j < 23; j++) {
            int back = j * 5 / 23, lean = (22 - j) / 3;
            v.box(6, 1 + j, 4 + back, 1, 1, 2, WHITE).box(12, 1 + j, 4 + back, 1, 1, 2, WHITE);
            v.box(6, 1 + j, 11 + lean, 1, 1, 2, WHITE).box(12, 1 + j, 11 + lean, 1, 1, 2, WHITE);
            if (j % 6 == 5) v.box(6, 1 + j, 4 + back, 7, 1, 1, STEEL).box(6, 1 + j, 11 + lean, 7, 1, 1, STEEL);
        }
        v.box(5, 23, 7, 1, 1, 6, ORANGE).box(13, 23, 7, 1, 1, 6, ORANGE);
        glaze(v, 7, 1, 6, 5, 7, 5); v.box(6, 8, 5, 7, 1, 7, CHARCOAL);
        // Winding hall: board-marked concrete under a floating roof
        v.box(15, 1, 2, 8, 5, 11, CONCRETE); glaze(v, 15, 6, 2, 8, 2, 11);
        glaze(v, 22, 1, 5, 1, 5, 6); v.box(17, 1, 12, 3, 5, 1, CHARCOAL);
        v.box(14, 8, 1, 10, 1, 13, WHITE);
        // Conveyor up to a heap
        for (int i = 0; i < 8; i++) v.box(13 + i, 1 + i / 2, 17, 1, 1, 2, i % 2 == 0 ? CHARCOAL : ORE);
        for (int j = 0; j < 4; j++) v.box(17 + j / 2, 1 + j, 15 + j, 7 - j, 1, 8 - 2 * j, j % 2 == 0 ? ORE : 0x9A5B35);
        return v;
    }

    private static Vox refinery() {
        Vox v = new Vox(24, 34, 24);
        v.box(0, 0, 0, 24, 1, 24, CONCRETE);
        // Process hall: charcoal fins over a glazed base
        glaze(v, 1, 1, 2, 14, 4, 12);
        for (int x = 1; x < 15; x++) for (int z = 2; z < 14; z++) v.box(x, 5, z, 1, 8, 1, (x + z) % 2 == 0 ? CHARCOAL : 0x555D67);
        v.box(1, 9, 2, 14, 1, 12, ORANGE).box(0, 13, 1, 16, 1, 14, WHITE).box(5, 1, 13, 4, 4, 1, 0xFF9A3C | Vox.GLOW);
        // Slim paired stacks
        v.cyl(4.5, 14, 5, 1.6, 17, WHITE).cyl(4.5, 28, 5, 1.6, 1, ORANGE).cyl(9.5, 14, 5, 1.6, 12, WHITE).cyl(9.5, 23, 5, 1.6, 1, ORANGE);
        v.box(6, 20, 5, 2, 1, 1, STEEL);
        // Polished vessels in a frame
        for (int i = 0; i < 3; i++) { double z = 5 + i * 6.5; v.cyl(19.5, 2, z, 2.6, 13 - i * 2, STEEL).cyl(19.5, 15 - i * 2, z, 1.8, 1, WHITE).cyl(19.5, 7, z, 2.6, 1, WHITE).cyl(19.5, 1, z, 1.8, 1, CHARCOAL); }
        v.box(15, 7, 5, 2, 1, 1, ORANGE).box(22, 10, 5, 1, 1, 13, ORANGE);
        v.box(2, 1, 17, 11, 1, 6, SEDUM).box(3, 2, 18, 2, 2, 2, LEAF).box(9, 2, 20, 2, 1, 2, LEAF);
        return v;
    }

    private static Vox factory() {
        Vox v = new Vox(32, 20, 24);
        v.box(0, 0, 0, 32, 1, 24, CONCRETE);
        // Production hall with north lights in a smooth folded roof
        v.box(1, 1, 1, 22, 9, 16, WHITE);
        glaze(v, 2, 2, 16, 20, 3, 1); v.box(1, 6, 16, 22, 1, 1, CHARCOAL);
        glaze(v, 2, 6, 1, 20, 2, 1); v.box(1, 1, 1, 22, 3, 1, CHARCOAL); glaze(v, 1, 6, 3, 1, 2, 12);
        for (int s = 0; s < 4; s++) for (int i = 0; i < 6; i++) {
            int x = 1 + s * 6 + i, top = 4 - i * 4 / 6;
            if (x > 22) continue;
            v.box(x, 10, 1, 1, top, 16, i == 0 ? GLASS : (i % 2 == 0 ? OFFWHITE : WHITE));
        }
        // Office wing: glass box on a timber plinth, cantilevered to the front
        slats(v, 23, 1, 3, 7, 4, 12);
        v.box(22, 5, 2, 10, 1, 18, CHARCOAL);
        glaze(v, 23, 6, 3, 8, 6, 16);
        v.box(22, 12, 2, 10, 1, 18, WHITE);
        greenRoof(v, 23, 13, 3, 8, 16);
        v.box(30, 1, 18, 1, 4, 1, CHARCOAL).box(23, 1, 18, 1, 4, 1, CHARCOAL);
        // Loading dock and parcels
        v.box(9, 1, 16, 6, 5, 1, CHARCOAL).box(3, 1, 19, 4, 3, 3, 0x3C9C94).box(8, 1, 19, 4, 3, 3, ORANGE).box(3, 4, 19, 4, 2, 3, WHITE);
        return v;
    }

    /** Two offset discs with a glass ring between them. */
    private static Vox lab() {
        Vox v = new Vox(24, 26, 24);
        v.box(0, 0, 0, 24, 1, 24, PAVING);
        v.cyl(12, 0, 12, 11.5, 1, 0x8FAE5A).box(10, 0, 14, 4, 1, 10, PAVING);
        glazeRound(v, 12, 1, 11, 7, 5);
        v.cyl(12, 6, 11, 10, 1, WHITE);
        glazeRound(v, 12, 7, 11, 9, 4);
        v.cyl(12, 11, 11, 10.6, 2, WHITE).cyl(12, 13, 11, 9.4, 1, SEDUM).cyl(12, 13, 11, 6, 1, WHITE);
        // Observatory dome with an open slit
        v.dome(12, 14, 11, 5.2, WHITE);
        for (int j = 0; j < 6; j++) for (int k = 11; k < 17; k++) if (v.solid(12, 14 + j, k)) { v.set(11, 14 + j, k, CHARCOAL); v.set(12, 14 + j, k, CHARCOAL); }
        v.box(10, 1, 17, 4, 4, 1, CHARCOAL);
        for (int k : new int[] {4, 19}) v.box(k, 1, 14, 1, 5, 1, CHARCOAL);
        v.box(2, 1, 19, 3, 2, 3, LEAF).box(20, 1, 20, 2, 3, 2, LEAF);
        return v;
    }

    /** Containers under a thin canopy. */
    private static Vox store() {
        Vox v = new Vox(16, 14, 16);
        v.box(0, 0, 0, 16, 1, 16, CONCRETE);
        for (int[] c : new int[][] {{1, 1, 1, 0x3C9C94}, {1, 5, 1, ORANGE}, {6, 1, 1, WHITE}, {11, 1, 1, ORANGE}, {11, 5, 1, SOLAR}})
            for (int z = c[2]; z < c[2] + 9; z++) v.box(c[0], c[1], z, 4, 4, 1, z % 2 == 0 ? c[3] : Mesh.shade(c[3], .9));
        v.box(1, 1, 12, 3, 3, 3, TIMBER).box(5, 1, 12, 2, 2, 2, TIMBER);
        for (int i = 0; i < 3; i++) v.cyl(9.5 + i * 2.3, 1, 13.5, 1.2, 3, 0x4F9BC4);
        for (int x : new int[] {0, 15}) v.box(x, 1, 0, 1, 11, 1, CHARCOAL).box(x, 1, 10, 1, 11, 1, CHARCOAL);
        v.box(0, 12, 0, 16, 1, 12, WHITE);
        for (int x = 2; x < 14; x += 4) v.box(x, 12, 2, 2, 1, 8, SOLAR);
        return v;
    }

    private static Vox spaceport() {
        Vox v = new Vox(64, 62, 64);
        v.box(0, 0, 0, 64, 1, 64, CONCRETE);
        for (int i = 0; i < 64; i++) for (int k = 0; k < 64; k++) if (i % 16 == 0 || k % 16 == 0) v.set(i, 0, k, 0xA9A8A2);
        v.cyl(28, 1, 28, 19, 2, 0xA2A3A1).cyl(28, 2, 28, 17, 1, WHITE).cyl(28, 2, 28, 16, 1, 0x7E8183).cyl(28, 2, 28, 6, 1, 0x3A3C40);
        for (int i = 9; i < 47; i++) if (v.solid(i, 2, 28) && Math.abs(i - 28) > 7 && i % 4 < 2) { v.set(i, 2, 27, ORANGE); v.set(i, 2, 28, ORANGE); }
        // Launch tower: a glazed lift core with white swing arms
        for (int y = 3; y < 52; y++) for (int x = 12; x < 18; x++) for (int z = 24; z < 32; z++) {
            boolean corner = (x == 12 || x == 17) && (z == 24 || z == 31), skin = x == 12 || x == 17 || z == 24 || z == 31;
            if (skin) v.set(x, y, z, corner ? CHARCOAL : y % 8 == 3 ? WHITE : pane(x + z, y % 8, 8, y / 8 * 3 + x, false));
        }
        v.box(11, 52, 23, 8, 1, 10, WHITE).box(14, 53, 27, 1, 7, 1, STEEL).set(14, 60, 27, 0xFF5040 | Vox.GLOW);
        for (int y : new int[] {20, 38}) v.box(18, y, 26, 5, 1, 4, WHITE).box(18, y + 1, 26, 5, 2, 1, GLASS).box(18, y + 1, 29, 5, 2, 1, GLASS);
        // Terminal: a long roof that sweeps up towards the pad
        glaze(v, 5, 1, 50, 38, 6, 11);
        v.box(20, 1, 60, 6, 5, 1, CHARCOAL);
        for (int x = 2; x < 47; x++) {
            double u = (x - 2) / 44.0;
            int y = 7 + (int) Math.round(6 * u * u);
            if (y > 7 && x < 43) glaze(v, x, 7, 50, 1, y - 7, 11);
            v.box(x, y, 47, 1, 1, 17, WHITE).box(x, y + 1, 49, 1, 1, 13, x % 6 < 4 ? SOLAR : WHITE);
        }
        v.box(45, 1, 50, 1, 11, 1, CHARCOAL).box(45, 1, 60, 1, 11, 1, CHARCOAL);
        // Control tower: slim stem, wide glass disc
        v.cyl(56, 1, 40, 2.6, 26, WHITE).cyl(56, 24, 40, 4.5, 1, WHITE).cyl(56, 25, 40, 6, 1, WHITE);
        glazeRound(v, 56, 26, 40, 6, 4);
        v.cyl(56, 30, 40, 7, 1, WHITE).cyl(56, 31, 40, 3, 1, CHARCOAL).box(55, 32, 40, 1, 6, 1, STEEL);
        // Fuel spheres on ring stands
        for (int z : new int[] {9, 23}) {
            v.cyl(55, 1, z, 3.5, 3, CHARCOAL);
            for (int j = -5; j <= 5; j++) v.cyl(55, 8 + j, z, Math.sqrt(30 - j * j), 1, j == 0 ? ORANGE : WHITE);
        }
        v.box(47, 2, 9, 4, 1, 1, STEEL).box(47, 2, 23, 4, 1, 1, STEEL).box(46, 2, 9, 1, 1, 15, STEEL);
        // Planted edge
        for (int x = 2; x < 62; x += 7) v.box(x, 1, 1, 4, 2, 2, LEAF);
        return v;
    }

    /** Stands on the pad; drawn apart from the spaceport so it can lift off. */
    static Vox rocket() {
        Vox v = new Vox(16, 50, 16);
        v.cyl(8, 0, 8, 3, 3, DARK).cyl(8, 3, 8, 5, 27, WHITE).cyl(8, 9, 8, 5, 2, ORANGE).cyl(8, 26, 8, 5, 2, CHARCOAL);
        v.cyl(8, 30, 8, 4.3, 8, WHITE).cyl(8, 38, 8, 3.6, 3, ORANGE).cyl(8, 41, 8, 2.6, 3, ORANGE).cyl(8, 44, 8, 1.5, 3, ORANGE).cyl(8, 47, 8, .9, 2, DARK);
        for (int j = 0; j < 9; j++) { int r = 3 - j / 3; v.box(13, 1 + j, 7, r, 1, 2, ORANGE).box(3 - r, 1 + j, 7, r, 1, 2, ORANGE).box(7, 1 + j, 13, 2, 1, r, ORANGE).box(7, 1 + j, 3 - r, 2, 1, r, ORANGE); }
        v.box(12, 32, 7, 1, 2, 2, GLASS).box(7, 32, 12, 2, 2, 1, GLASS);
        return v;
    }

    /** Steel poles and boards around a site while it goes up. */
    static Vox scaffold(int w, int d, int h) {
        int W = w * 8, D = d * 8;
        Vox v = new Vox(W, h + 3, D);
        for (int x = 0; x < W; x += Math.max(1, (W - 1) / (w))) for (int z = 0; z < D; z++) if (z == 0 || z == D - 1) v.box(x, 0, z, 1, h + 2, 1, 0xD9DDE0);
        for (int z = 0; z < D; z += Math.max(1, (D - 1) / (d))) for (int x = 0; x < W; x++) if (x == 0 || x == W - 1) v.box(x, 0, z, 1, h + 2, 1, 0xD9DDE0);
        for (int y = 5; y < h + 2; y += 6) { v.box(0, y, 0, W, 1, 1, STEEL).box(0, y, D - 1, W, 1, 1, STEEL).box(0, y, 0, 1, 1, D, STEEL).box(W - 1, y, 0, 1, 1, D, STEEL); }
        return v;
    }
}
