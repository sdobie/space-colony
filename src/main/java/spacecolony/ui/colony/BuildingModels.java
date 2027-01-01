package spacecolony.ui.colony;

import java.util.EnumMap;
import java.util.Map;
import spacecolony.sim.BuildingType;
import spacecolony.sim.Construction;
import spacecolony.sim.Footprint;
import spacecolony.voxel.Mesh;
import spacecolony.voxel.VoxelModel;

/**
 * Every building as voxels, eight to a tile, doors facing {@code +z} before turning. All follow
 * the modern style of the Plan 15 design §3.1: flat overhanging roofs, white and charcoal
 * volumes, full-height glass, timber accents, planted terraces. Each level adds a visible piece.
 */
public final class BuildingModels {
    private BuildingModels() {}

    static final int WHITE = 0xF0EFEA, OFFWHITE = 0xDEDCD4, CONCRETE = 0xBDBCB6, PAVING = 0xCBC8BF, CHARCOAL = 0x3A4048,
        STEEL = 0x98A4AF, DARK = 0x4A525C, TIMBER = 0xB07A48, DTIMBER = 0x8C5E36, GLASS = 0x7FB9D2, LIT = 0xFFE3A6 | VoxelModel.LAMP,
        SOIL = 0x6B4A30, LEAF = 0x6FA83C, SEDUM = 0x86A650, WHEAT = 0xD9B44A, ORANGE = 0xE8842C, POOL = 0x5CC4D8,
        SOLAR = 0x26456F, ORE = 0xB06A3C;

    private static final int VERSIONS = 2 * Construction.MAX_LEVEL;
    private static final Map<Style, Map<BuildingType, VoxelModel[]>> TURNED = new EnumMap<>(Style.class);

    /** The model of a level-{@code level} building after {@code turn} quarter turns; kept once made. */
    static synchronized VoxelModel get(BuildingType t, int level, int turn, boolean wrecked, Style style) {
        VoxelModel[] kept = TURNED.computeIfAbsent(style, k -> new EnumMap<>(BuildingType.class)).computeIfAbsent(t, k -> new VoxelModel[4 * VERSIONS]);
        int l = Math.max(1, Math.min(Construction.MAX_LEVEL, level));
        int i = (turn & 3) * VERSIONS + (l - 1) * 2 + (wrecked ? 1 : 0);
        if (kept[i] == null) {
            VoxelModel v = of(t, l, style).turned(turn);
            kept[i] = wrecked ? v.wrecked() : v;
        }
        return kept[i];
    }

    /** What stands in a farm's open beds. */
    enum Field { STUBBLE, SPROUTS, GREEN, TALL, RIPE, CUT, DRY }

    private static final java.util.Map<Integer, VoxelModel> FARMS = new java.util.HashMap<>();

    static synchronized VoxelModel farm(int level, int turn, Field f, Style style) {
        int l = Math.clamp(level, 1, Construction.MAX_LEVEL);
        return FARMS.computeIfAbsent(((l * 4 + (turn & 3)) * 8 + f.ordinal()) * 16 + style.ordinal(), k -> farm(l, f, style).turned(turn));
    }

    /** The Earth one in another world's materials, with its greenery under cover. */
    private static VoxelModel of(BuildingType t, int level, Style style) {
        if (t == BuildingType.FARM) return farm(level, Field.RIPE, style);
        VoxelModel v = of(t, level);
        if (style.living()) return v;
        v = v.recoloured(style.recolour(false));
        if (t == BuildingType.HABITAT) gardenDome(v, 4.5, 20.5);
        return v;
    }

    private static VoxelModel farm(int level, Field f, Style style) {
        VoxelModel v = farm(level, f);
        if (style.living()) return v;
        v = v.recoloured(style.recolour(true));
        hoops(v, 0, 18, 15, 14);
        if (level < 2) hoops(v, 0, 0, 15, 18);
        if (level < 3) hoops(v, 16, 18, 16, 14);
        return v;
    }

    /** Ribs of a pressurised tunnel over open beds, far enough apart to see the crop. */
    private static void hoops(VoxelModel v, int x, int z, int w, int d) {
        double r = w / 2.0;
        for (int k = 0; k < d; k++) for (int i = 0; i < w; i++) {
            double u = (i + .5 - r) / r;
            int y = 1 + (int) Math.round(8 * Math.sqrt(Math.max(0, 1 - u * u)));
            boolean rib = k % 4 == 1;
            if (rib || i == w / 2 || i == 0 || i == w - 1) v.set(x + i, y, z + k, rib ? 0xF4F6F7 : 0xB9DEE8);
            if (rib && (i == 1 || i == w - 2)) v.box(x + i, 1, z + k, 1, y, 1, 0xF4F6F7);
        }
    }

    /** A garden where nothing could live outside: green under a lattice of glass. */
    private static void gardenDome(VoxelModel v, double cx, double cz) {
        for (int i = 0; i < 9; i++) for (int k = 16; k < 24; k++) for (int j = 1; j < 6; j++) {
            double r = Math.sqrt((i + .5 - cx) * (i + .5 - cx) + (k + .5 - cz) * (k + .5 - cz) + (j - 1) * (j - 1));
            if (r <= 2.2) v.set(i, j, k, Mesh.hash(i, j, k) > .4 ? LEAF : SEDUM);
            else if (r <= 3.6 && r > 2.7 && (i + j + k) % 2 == 0) v.set(i, j, k, 0xCFEFF6);
        }
    }

    static VoxelModel of(BuildingType t, int level) {
        return switch (t) {
            case HABITAT -> habitat(level);
            case FARM -> farm(level, Field.RIPE);
            case MINE -> mine(level);
            case REFINERY -> refinery(level);
            case FURNACE -> furnace(level);
            case FACTORY -> factory(level);
            case POWER_PLANT -> solar(level);
            case SPACEPORT -> spaceport(level);
            case WATER_PUMP -> pump(level);
            case LANDING_PAD -> landingPad();
            case RESEARCH_LAB -> lab(level);
            case FUEL_PLANT -> fuelPlant(level);
            case ELECTROLYZER -> electrolyzer(level);
        };
    }

    private static VoxelModel plot(BuildingType t, int height, int ground) {
        Footprint f = Footprint.of(t);
        int w = f.w() * VoxelModel.PER_TILE, d = f.d() * VoxelModel.PER_TILE;
        return new VoxelModel(w, height, d).box(0, 0, 0, w, 1, d, ground);
    }

    /**
     * A block of curtain-wall glazing: thin dark mullions, glass that brightens towards the top as
     * if reflecting the sky, and the odd room with its lights on.
     */
    private static VoxelModel glaze(VoxelModel v, int x, int y, int z, int w, int h, int d) {
        for (int i = x; i < x + w; i++) for (int j = y; j < y + h; j++) for (int k = z; k < z + d; k++)
            v.set(i, j, k, pane(i + k, j - y, h, (i + k) / 4 * 7 + y, (i + k) % 4 == 0));
        return v;
    }

    private static int pane(int along, int up, int h, int room, boolean mullion) {
        if (mullion) return CHARCOAL;
        double use = Mesh.hash(room, 11, 3);
        if (use > .74) return LIT;
        double sky = h <= 1 ? .5 : up / (double) (h - 1);
        if ((along + up) % 9 == 1) sky += .35;
        return Mesh.mix(0x4F8FAE, 0xB4DDEA, Math.min(1, sky * .75)) | (use > .3 ? VoxelModel.EVENING : 0);
    }

    /** A round glazed storey, with a mullion every few degrees. */
    private static VoxelModel glazeRound(VoxelModel v, double cx, int y, double cz, double r, int h) {
        for (int i = 0; i < v.w; i++) for (int k = 0; k < v.d; k++) {
            double dx = i + .5 - cx, dz = k + .5 - cz;
            if (dx * dx + dz * dz > r * r) continue;
            int a = (int) Math.floor((Math.atan2(dz, dx) + Math.PI) * r / 1.0);
            for (int j = 0; j < h; j++) v.set(i, y + j, k, pane(a, j, h, a / 4 * 5 + y, a % 4 == 0));
        }
        return v;
    }

    /** A planted roof with a white parapet, flush with the top of the box below it. */
    private static VoxelModel greenRoof(VoxelModel v, int x, int y, int z, int w, int d) {
        v.box(x, y, z, w, 1, d, WHITE);
        for (int i = x + 1; i < x + w - 1; i++) for (int k = z + 1; k < z + d - 1; k++) {
            double r = Mesh.hash(i, y, k);
            v.set(i, y, k, r > .9 ? 0xC9B34E : r > .5 ? SEDUM : 0x749548);
            if (r > .84 && r < .9) v.set(i, y + 1, k, LEAF);
        }
        return v;
    }

    private static VoxelModel slats(VoxelModel v, int x, int y, int z, int w, int h, int d) {
        for (int i = x; i < x + w; i++) for (int k = z; k < z + d; k++) v.box(i, y, k, 1, h, 1, (i + k) % 2 == 0 ? TIMBER : DTIMBER);
        return v;
    }

    /** White storeys around a timber core, turned across each other, each roof a terrace for the next. */
    private static VoxelModel habitat(int level) {
        VoxelModel v = plot(BuildingType.HABITAT, 20 + 6 * level, PAVING);
        v.box(1, 0, 18, 7, 1, 5, POOL);
        // Ground floor: set back, glass to the garden
        glaze(v, 3, 1, 3, 17, 5, 13);
        slats(v, 3, 1, 3, 5, 5, 13).box(11, 1, 15, 3, 5, 1, CHARCOAL);
        v.box(22, 1, 17, 1, 5, 1, CHARCOAL);
        int y = 6;
        for (int s = 0; s <= level; s++, y += 6) {
            if (s % 2 == 0) {
                // A long white bar cantilevered to the right
                v.box(2, y, 2, 22, 1, 17, WHITE).box(3, y + 1, 3, 20, 5, 14, WHITE);
                glaze(v, 5, y + 1, 16, 16, 5, 1); glaze(v, 22, y + 1, 5, 1, 5, 10); glaze(v, 5, y + 2, 3, 14, 3, 1);
                v.box(2, y + 6, 2, 22, 1, 17, WHITE);
                if (s < level) { // Its roof is a terrace beside the storey above
                    for (int i = 17; i < 23; i++) for (int k = 3; k < 8; k++)
                        if (Mesh.hash(i, y, k) > .25) v.set(i, y + 7, k, Mesh.hash(i, y + 1, k) > .5 ? LEAF : SEDUM);
                    v.box(23, y + 7, 3, 1, 1, 15, GLASS).box(18, y + 7, 11, 3, 1, 2, TIMBER);
                }
            } else {
                // A darker one turned across it, overhanging the front door
                v.box(3, y + 1, 1, 13, 5, 20, CHARCOAL);
                glaze(v, 4, y + 1, 20, 11, 5, 1); glaze(v, 15, y + 1, 4, 1, 5, 14);
                slats(v, 3, y + 1, 1, 13, 5, 2);
                v.box(2, y + 6, 1, 15, 1, 21, WHITE);
            }
        }
        if (level % 2 == 1) greenRoof(v, 3, y + 1, 2, 13, 19); else greenRoof(v, 3, y + 1, 3, 20, 15);
        glaze(v, 5, y + 1, 5, 5, 4, 5); v.box(4, y + 5, 4, 7, 1, 7, WHITE);
        return v.box(20, 1, 20, 3, 2, 3, LEAF).box(10, 1, 21, 6, 1, 2, SEDUM).box(1, 1, 16, 5, 1, 1, TIMBER);
    }

    /** Crop beds beside a glasshouse with growing racks lit inside. */
    private static VoxelModel farm(int level, Field f) {
        VoxelModel v = plot(BuildingType.FARM, 40, SOIL);
        for (int z = 1; z < 31; z += 3) for (int x = 1; x < 31; x++) {
            if ((x > 16 && z < 18) || x == 15 || x == 16) continue;
            boolean wheat = x > 16 || z > 18;
            crop(v, x, z, wheat, f);
        }
        v.box(15, 0, 0, 2, 1, 32, PAVING).box(0, 0, 31, 32, 1, 1, PAVING).box(31, 0, 0, 1, 1, 32, PAVING);
        // Irrigation boom across the beds
        v.box(0, 6, 25, 32, 1, 1, STEEL).box(0, 1, 25, 1, 5, 1, STEEL).box(31, 1, 25, 1, 5, 1, STEEL).box(15, 1, 25, 1, 5, 1, STEEL);
        glasshouse(v, 18);
        if (level >= 2) { v.clear(1, 1, 1, 14, 6, 17); glasshouse(v, 2); }
        if (level >= 3) {
            // A tower of planted trays, taller with each level
            int top = 9 * (level - 2);
            v.clear(19, 1, 20, 11, 5, 11).box(19, 1, 20, 11, 1, 11, PAVING);
            for (int s = 0; s < level - 2; s++) {
                int y = 2 + s * 9;
                glaze(v, 20, y, 21, 9, 8, 9);
                for (int j = 2; j < 8; j += 3) for (int i = 20; i < 29; i++) for (int k = 21; k < 30; k++)
                    if ((i == 20 || i == 28 || k == 21 || k == 29) && Mesh.hash(i, y + j, k) > .2) v.set(i, y + j, k, Mesh.hash(i, j, k) > .5 ? LEAF : SEDUM);
                v.box(19, y + 8, 20, 11, 1, 11, WHITE);
            }
            greenRoof(v, 20, top + 2, 21, 9, 9);
        }
        return v;
    }

    /** One plant in its row, which is two voxels wide. */
    private static void crop(VoxelModel v, int x, int z, boolean wheat, Field f) {
        double r = Mesh.hash(x, z, 9), tone = Mesh.hash(x, wheat ? 1 : 2, z);
        int green = tone > .4 ? LEAF : 0x578E30;
        switch (f) {
            case STUBBLE -> { if (r > .45) v.box(x, 1, z, 1, 1, 1, wheat ? 0xC2A765 : 0x8A7A4A); }
            case SPROUTS -> { if (r > .3) v.box(x, 1, z, 1, 1, 1 + (int) (r * 1.9), 0x8DC04E); }
            case GREEN -> v.box(x, 1, z, 1, 1 + (int) (r * 1.6), 2, tone > .5 ? 0x7DB545 : 0x6BA23A);
            case TALL -> v.box(x, 1, z, 1, 2 + (int) (r * 2), 2, wheat ? (tone > .5 ? 0xA3B348 : 0x8FA840) : green);
            case RIPE -> v.box(x, 1, z, 1, 2 + (int) (r * 2), 2, wheat ? (tone > .5 ? WHEAT : 0xC99F3A) : green);
            case DRY -> { if (r > .25) v.box(x, 1, z, 1, 1 + (int) (r * 1.7), 2, tone > .5 ? 0x9A7B4C : 0x83663E); }
            case CUT -> {
                if (r > .45) v.box(x, 1, z, 1, 1, 1, wheat ? 0xC2A765 : 0x8A7A4A);
                // Bales on the wheat, crates by the greens
                if (x % 6 == 3 && z % 2 == 0) v.box(x, 1, z, 3, 2, 2, wheat ? 0xE2C26A : TIMBER);
            }
        }
    }

    /** White portal frames with planted shelves behind the glass. */
    private static void glasshouse(VoxelModel v, int left) {
        for (int j = 0; j < 13; j++) {
            int in = j < 9 ? 0 : (j - 8) * 1 + (j > 10 ? 1 : 0);
            for (int x = left + in; x < left + 13 - in; x++) for (int z = 1; z < 18; z++) {
                boolean skin = x == left + in || x == left + 12 - in || z == 1 || z == 17 || j == 12 || j >= 9;
                if (!skin) continue;
                boolean end = z == 1 || z == 17, frame = (end ? (x - left) % 4 == 0 : z % 4 == 1) || j == 0;
                if (end && j >= 9 && (x == left + in || x == left + 12 - in)) frame = true;
                double g = Mesh.hash(x, j / 3, z / 2);
                int c = frame ? WHITE : j % 3 == 2 && j < 9 ? 0xCFE8E4 : j < 9 ? Mesh.mix(g > .5 ? 0x78B04A : 0x9CCB5E, 0xA9D6DE, .35) : 0xB9DEE8;
                v.set(x, 1 + j, z, c);
            }
        }
        v.box(left + 5, 1, 17, 3, 5, 1, CHARCOAL);
    }

    /** Rows of panels on slim posts; later levels raise a second tier above them. */
    private static VoxelModel solar(int level) {
        VoxelModel v = plot(BuildingType.POWER_PLANT, 24, PAVING);
        v.box(1, 0, 1, 22, 1, 22, 0x9FA58C);
        for (int r = 0; r < Math.min(3, level + 1); r++) panels(v, 1 + r * 7, 3);
        for (int r = 0; r < level - 2; r++) panels(v, 1 + r * 7, 12);
        v.box(18, 1, 20, 5, 5, 3, WHITE).box(18, 1, 22, 5, 1, 1, CHARCOAL).box(19, 3, 22, 3, 1, 1, 0x7CFFB0 | VoxelModel.GLOW);
        return v;
    }

    private static void panels(VoxelModel v, int z, int y) {
        for (int j = 0; j < 5; j++) for (int x = 1; x < 23; x++) {
            v.set(x, y + 4 - j, z + j, x % 7 == 1 ? 0xD5DBE0 : Mesh.hash(x, j, z) > .5 ? 0x2B4F86 : SOLAR);
            if ((x == 4 || x == 19) && j == 2) v.box(x, 1, z + j, 1, y + 1, 1, WHITE);
        }
    }

    /** A raked steel headframe over the shaft, beside a floating-roofed winding hall. */
    private static VoxelModel mine(int level) {
        VoxelModel v = plot(BuildingType.MINE, 32, CONCRETE);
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
        // Silos, then more storeys on the hall
        if (level >= 2) silo(v, 3.5, 20.5, 12);
        if (level >= 3) silo(v, 9.5, 20.5, 15);
        for (int s = 0; s < level - 3; s++) {
            int y = 9 + s * 6;
            v.box(16, y, 3, 7, 5, 9, CHARCOAL); glaze(v, 16, y, 11, 7, 5, 1); glaze(v, 22, y, 4, 1, 5, 7);
            v.box(15, y + 5, 2, 9, 1, 11, WHITE);
        }
        // Conveyor up to a heap
        for (int i = 0; i < 8; i++) v.box(13 + i, 1 + i / 2, 17, 1, 1, 2, i % 2 == 0 ? CHARCOAL : ORE);
        for (int j = 0; j < 4; j++) v.box(17 + j / 2, 1 + j, 15 + j, 7 - j, 1, 8 - 2 * j, j % 2 == 0 ? ORE : 0x9A5B35);
        return v;
    }

    private static void silo(VoxelModel v, double x, double z, int h) {
        v.cyl(x, 1, z, 2.6, h, WHITE).cyl(x, h - 2, z, 2.6, 1, ORANGE).cyl(x, h + 1, z, 1.8, 1, CHARCOAL);
    }

    /** A finned process hall with slim stacks, and polished vessels standing in a frame. */
    private static VoxelModel refinery(int level) {
        VoxelModel v = plot(BuildingType.REFINERY, 34, CONCRETE);
        // Process hall: charcoal fins over a glazed base
        glaze(v, 1, 1, 2, 14, 4, 12);
        for (int x = 1; x < 15; x++) for (int z = 2; z < 14; z++) v.box(x, 5, z, 1, 8, 1, (x + z) % 2 == 0 ? CHARCOAL : 0x555D67);
        v.box(1, 9, 2, 14, 1, 12, ORANGE).box(0, 13, 1, 16, 1, 14, WHITE).box(5, 1, 13, 4, 4, 1, 0xFF9A3C | VoxelModel.GLOW);
        // Slim paired stacks
        v.cyl(4.5, 14, 5, 1.6, 17, WHITE).cyl(4.5, 28, 5, 1.6, 1, ORANGE);
        if (level >= 2) v.cyl(9.5, 14, 5, 1.6, 12, WHITE).cyl(9.5, 23, 5, 1.6, 1, ORANGE).box(6, 20, 5, 2, 1, 1, STEEL);
        if (level >= 4) { v.box(2, 14, 8, 12, 5, 5, CHARCOAL); glaze(v, 2, 14, 12, 12, 5, 1); v.box(1, 19, 7, 14, 1, 7, WHITE); }
        // Polished vessels in a frame
        for (int i = 0; i < (level >= 3 ? 3 : 2); i++) { double z = 5 + i * 6.5; v.cyl(19.5, 2, z, 2.6, 13 - i * 2, STEEL).cyl(19.5, 15 - i * 2, z, 1.8, 1, WHITE).cyl(19.5, 7, z, 2.6, 1, WHITE).cyl(19.5, 1, z, 1.8, 1, CHARCOAL); }
        v.box(15, 7, 5, 2, 1, 1, ORANGE).box(22, 10, 5, 1, 1, 13, ORANGE);
        if (level >= 5) {
            v.cyl(7, 1, 19.5, 2.5, 2, CHARCOAL);
            for (int j = -3; j <= 3; j++) v.cyl(7, 6 + j, 19.5, Math.sqrt(14 - j * j), 1, j == 0 ? ORANGE : WHITE);
        } else v.box(2, 1, 17, 11, 1, 6, SEDUM).box(3, 2, 18, 2, 2, 2, LEAF).box(9, 2, 20, 2, 1, 2, LEAF);
        return v;
    }

    /** A small dark smelter with the melt glowing through its mouth, fed from a hopper. */
    private static VoxelModel furnace(int level) {
        VoxelModel v = plot(BuildingType.FURNACE, 32, CONCRETE);
        for (int x = 1; x < 15; x++) for (int z = 1; z < 12; z++) v.box(x, 1, z, 1, 8, 1, (x + z) % 2 == 0 ? CHARCOAL : 0x555D67);
        v.box(4, 1, 11, 5, 4, 1, 0xFF8A2C | VoxelModel.GLOW).box(3, 5, 11, 7, 1, 2, ORANGE);
        v.box(0, 9, 0, 16, 1, 14, WHITE);
        v.cyl(4.5, 10, 4, 1.7, 12, WHITE).cyl(4.5, 19, 4, 1.7, 1, ORANGE);
        if (level >= 2) v.cyl(9.5, 10, 4, 1.7, 9, WHITE).cyl(9.5, 16, 4, 1.7, 1, ORANGE);
        if (level >= 3) { glaze(v, 2, 10, 7, 11, 4, 5); v.box(1, 14, 6, 13, 1, 7, WHITE); }
        // Ore hopper on legs, and a heap under its chute
        int hop = level >= 4 ? 7 : 4;
        v.box(17, 1, 2, 1, 6, 1, STEEL).box(22, 1, 2, 1, 6, 1, STEEL).box(17, 1, 8, 1, 6, 1, STEEL).box(22, 1, 8, 1, 6, 1, STEEL);
        v.box(16, 7, 1, 8, hop, 9, STEEL).box(17, 6 + hop, 2, 6, 1, 7, ORE).box(16, 7, 1, 8, 1, 9, ORANGE).box(14, 8, 4, 3, 2, 3, CHARCOAL);
        for (int j = 0; j < 3; j++) v.box(17 + j, 1 + j, 10 + j, 6 - 2 * j, 1, 5 - 2 * j, j % 2 == 0 ? ORE : 0x9A5B35);
        if (level >= 5) for (int x = 2; x < 13; x++) v.box(x, 15, 7, 1, 1, 5, x % 4 == 1 ? WHITE : SOLAR);
        return v;
    }

    /** A long hall under folded north lights; the glass office wing gains a storey each level. */
    private static VoxelModel factory(int level) {
        VoxelModel v = plot(BuildingType.FACTORY, 46, CONCRETE);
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
        for (int s = 0; s < level; s++) {
            int y = 5 + s * 7, in = s % 2 * 2; // every other storey steps back behind a terrace
            v.box(22, y, 2, 10, 1, 18, CHARCOAL);
            glaze(v, 23, y + 1, 3, 8, 6, 16 - in * 2);
            v.box(22, y + 7, 2, 10, 1, 18 - in, WHITE);
        }
        greenRoof(v, 23, 6 + level * 7, 3, 8, 16 - (level - 1) % 2 * 2);
        v.box(30, 1, 18, 1, 4, 1, CHARCOAL).box(23, 1, 18, 1, 4, 1, CHARCOAL);
        // Loading dock and parcels
        v.box(9, 1, 16, 6, 5, 1, CHARCOAL).box(3, 1, 19, 4, 3, 3, 0x3C9C94).box(8, 1, 19, 4, 3, 3, ORANGE).box(3, 4, 19, 4, 2, 3, WHITE);
        return v;
    }

    /** Round white discs with glass between them, one more each level, under an observatory dome. */
    private static VoxelModel lab(int level) {
        VoxelModel v = plot(BuildingType.RESEARCH_LAB, 48, PAVING);
        v.cyl(12, 0, 12, 11.5, 1, 0x8FAE5A).box(10, 0, 14, 4, 1, 10, PAVING);
        glazeRound(v, 12, 1, 11, 7, 5);
        v.cyl(12, 6, 11, 10, 1, WHITE);
        int y = 7;
        for (int s = 0; s < level; s++, y += 5) {
            double r = 10.6 - s % 2 * 1.6 - s * .3;
            glazeRound(v, 12, y, 11, r - 1.6, 4);
            v.cyl(12, y + 4, 11, r, 1, WHITE);
        }
        v.cyl(12, y, 11, 9.6 - level * .4, 1, SEDUM).cyl(12, y, 11, 6, 1, WHITE);
        // Observatory dome with an open slit
        v.dome(12, y + 1, 11, 5.2, WHITE);
        for (int j = 0; j < 6; j++) for (int k = 11; k < 17; k++) if (v.solid(12, y + 1 + j, k)) { v.set(11, y + 1 + j, k, CHARCOAL); v.set(12, y + 1 + j, k, CHARCOAL); }
        v.box(10, 1, 17, 4, 4, 1, CHARCOAL);
        for (int k : new int[] {4, 19}) v.box(k, 1, 14, 1, 5, 1, CHARCOAL);
        v.box(2, 1, 19, 3, 2, 3, LEAF).box(20, 1, 20, 2, 3, 2, LEAF);
        return v;
    }

    /** Where the rocket stands on a spaceport, in voxels: its middle, and the top of the pad. */
    static final double PAD_X = 21, PAD_Z = 23;
    static final int PAD_TOP = 4;

    /**
     * Stage 1 is the round pad over its flame trench and a glass control pavilion; stage 2 the
     * service tower with its arms; stage 3 the fuel spheres and the vaulted hangar. Level 4 raises
     * a control tower, level 5 a second bay on the hangar and a ring of masts.
     */
    private static VoxelModel spaceport(int level) {
        VoxelModel v = plot(BuildingType.SPACEPORT, 74, CONCRETE);
        for (int i = 0; i < 64; i++) for (int k = 0; k < 64; k++) if (i % 12 == 0 || k % 12 == 0) v.set(i, 0, k, 0xA9A8A2);
        v.box(1, 0, 41, 31, 1, 2, SEDUM).box(43, 0, 42, 20, 1, 2, SEDUM);
        // The pad: two round steps, a painted ring, and a trench that lets the flame out to the left
        v.cyl(PAD_X, 1, PAD_Z, 16.5, 1, OFFWHITE).cyl(PAD_X, 2, PAD_Z, 15.5, PAD_TOP - 2, WHITE);
        for (int i = 0; i < 40; i++) for (int k = 0; k < 42; k++) {
            double r = Math.hypot(i + .5 - PAD_X, k + .5 - PAD_Z);
            if (r <= 14.5) v.set(i, PAD_TOP - 1, k, r > 12.7 ? ORANGE : r > 11.7 ? WHITE : r < 5 ? DARK : (i + k) % 9 == 0 ? 0xA9A8A2 : CONCRETE);
        }
        v.clear(0, 1, 20, 17, 3, 6).box(0, 0, 20, 17, 1, 6, DARK);
        for (int i = 0; i < 16; i += 4) v.box(i, 1, 19, 1, 3, 1, CHARCOAL).box(i, 1, 26, 1, 3, 1, CHARCOAL);
        for (int[] c : new int[][] {{8, 10}, {34, 10}, {8, 36}, {34, 36}}) v.box(c[0], PAD_TOP, c[1], 1, 1, 1, 0xFFB36B | VoxelModel.GLOW);
        control(v, level);
        if (level >= 2) {
            // Service tower: white frame, a lift behind glass, and arms that reach the rocket
            v.box(39, 1, 17, 8, 2, 12, CHARCOAL);
            for (int[] c : new int[][] {{39, 17}, {46, 17}, {39, 28}, {46, 28}}) v.box(c[0], 1, c[1], 1, 62, 1, WHITE);
            glaze(v, 42, 3, 20, 4, 58, 6);
            for (int y = 9; y < 63; y += 9) {
                v.box(39, y, 17, 8, 1, 12, WHITE);
                v.box(39, y + 1, 17, 1, 1, 12, GLASS);
            }
            for (int y : new int[] {27, 45}) v.box(28, y, 21, 11, 1, 4, ORANGE).box(28, y + 1, 21, 11, 1, 1, WHITE).box(28, y + 1, 24, 11, 1, 1, WHITE).box(27, y, 20, 1, 2, 6, CHARCOAL);
            v.box(38, 63, 16, 10, 1, 14, WHITE).box(42, 64, 22, 1, 8, 1, STEEL).box(42, 72, 22, 1, 1, 1, 0xFF5A48 | VoxelModel.GLOW);
        }
        if (level >= 3) {
            sphere(v, 9, 51, 7); sphere(v, 24, 51, 7);
            v.box(9, 1, 43, 1, 1, 3, STEEL).box(24, 1, 43, 1, 1, 3, STEEL).box(9, 1, 42, 16, 1, 1, STEEL);
            hangar(v, 2, level >= 5 ? 24 : 34);
        }
        if (level >= 5) {
            hangar(v, 27, 14);
            for (int[] c : new int[][] {{1, 2}, {1, 38}, {36, 2}})
                v.box(c[0], 1, c[1], 1, 40, 1, STEEL).box(c[0], 41, c[1], 1, 3, 1, ORANGE);
        }
        return v;
    }

    /** The control pavilion at the front: glass between timber fins, with a tower above it from level 4. */
    private static void control(VoxelModel v, int level) {
        v.box(36, 1, 47, 25, 1, 14, PAVING);
        glaze(v, 38, 2, 48, 21, 6, 11);
        slats(v, 38, 2, 48, 6, 6, 11);
        v.box(47, 2, 58, 4, 5, 1, CHARCOAL);
        v.box(35, 8, 45, 27, 1, 17, WHITE);
        greenRoof(v, 36, 9, 46, 25, 15);
        v.box(36, 1, 60, 1, 7, 1, CHARCOAL).box(60, 1, 60, 1, 7, 1, CHARCOAL);
        if (level < 4) return;
        v.cyl(53, 9, 53, 3, 22, WHITE);
        for (int y = 12; y < 30; y += 6) v.cyl(53, y, 53, 3, 1, CHARCOAL);
        glazeRound(v, 53, 31, 53, 6.5, 5);
        v.cyl(53, 30, 53, 7.6, 1, WHITE).cyl(53, 36, 53, 8, 1, WHITE).cyl(53, 37, 53, 5, 1, CHARCOAL).box(53, 38, 53, 1, 6, 1, STEEL);
    }

    /** A white vault with a glass front towards the pad, {@code z} to {@code z + depth}. */
    private static void hangar(VoxelModel v, int z, int depth) {
        for (int x = 49; x < 63; x++) {
            int top = 10 + (int) Math.round(7 * Math.sin((x - 49) / 13.0 * Math.PI));
            v.box(x, top, z, 1, 1, depth, WHITE);
            for (int y = 1; y < top; y++) {
                v.set(x, y, z, x % 3 == 0 ? CHARCOAL : OFFWHITE);
                v.set(x, y, z + depth - 1, pane(x, y, 17, x / 4 * 3 + z, x % 4 == 0));
            }
            for (int k = z + 2; k < z + depth - 2; k++) if (k % 6 < 4 && x > 51 && x < 61) v.set(x, top + 1, k, SOLAR);
        }
        v.box(62, 1, z, 1, 10, depth, OFFWHITE);
        glaze(v, 49, 1, z + 1, 1, 9, depth - 2);
        v.box(49, 9, z, 1, 2, depth, ORANGE);
    }

    private static void sphere(VoxelModel v, double x, double z, double r) {
        int mid = (int) r + 3;
        for (int[] c : new int[][] {{-5, -5}, {4, -5}, {-5, 4}, {4, 4}}) v.box((int) x + c[0], 1, (int) z + c[1], 1, mid, 1, CHARCOAL);
        for (int j = -(int) r; j <= r; j++) v.cyl(x, mid + j, z, Math.sqrt(Math.max(1, r * r - j * j)), 1, j == 0 ? ORANGE : WHITE);
    }

    /** The rocket: a slim white hull with a glass nose band, two boosters, fins and dark engines. */
    static VoxelModel rocket() {
        VoxelModel v = new VoxelModel(21, 58, 21);
        double c = 10.5;
        for (int[] e : new int[][] {{8, 8}, {11, 8}, {8, 11}, {11, 11}}) v.box(e[0], 0, e[1], 2, 2, 2, CHARCOAL);
        v.cyl(c, 2, c, 4.3, 36, WHITE).cyl(c, 13, c, 4.3, 1, CHARCOAL).cyl(c, 25, c, 4.3, 3, ORANGE).cyl(c, 38, c, 4.3, 1, CHARCOAL);
        glazeRound(v, c, 39, c, 4.3, 4);
        for (int j = 0; j < 12; j++) v.cyl(c, 43 + j, c, 4.3 * Math.sqrt(1 - j / 12.0), 1, j > 8 ? ORANGE : WHITE);
        v.box(10, 55, 10, 1, 3, 1, STEEL);
        for (double x : new double[] {3.5, 17.5}) {
            v.cyl(x, 0, c, 1.5, 2, CHARCOAL).cyl(x, 2, c, 2.4, 20, OFFWHITE).cyl(x, 7, c, 2.4, 1, ORANGE).cyl(x, 22, c, 1.8, 2, WHITE).cyl(x, 24, c, 1, 2, ORANGE);
        }
        for (int j = 0; j < 7; j++) v.box(10, 2 + j, 1 + j * 2 / 3, 1, 1, 5, CHARCOAL).box(10, 2 + j, 15 - j * 2 / 3, 1, 1, 5, CHARCOAL);
        return v;
    }

    /** Four splayed legs under a hull of radius {@code r}, which starts at height 4. */
    private static VoxelModel legs(VoxelModel v, double r) {
        double c = v.w / 2.0;
        for (int sx = -1; sx <= 1; sx += 2) for (int sz = -1; sz <= 1; sz += 2) for (int j = 0; j < 6; j++) {
            double out = (r * .72 + 2.2 - j * .4);
            v.box((int) Math.floor(c + sx * out - .5), j, (int) Math.floor(c + sz * out - .5), j == 0 ? 2 : 1, 1, j == 0 ? 2 : 1, CHARCOAL);
        }
        return v.cyl(c, 2, c, r * .55, 2, DARK);
    }

    /** A freighter: containers clamped around a white core, under a glazed bridge. */
    static VoxelModel hauler() {
        VoxelModel v = legs(new VoxelModel(21, 40, 21), 5);
        double c = 10.5;
        v.cyl(c, 4, c, 4.6, 24, WHITE);
        for (int j = 5; j < 24; j += 7) {
            int a = j == 12 ? 0x3C9C94 : ORANGE, b = j == 12 ? SOLAR : OFFWHITE;
            for (int y = j; y < j + 6; y++) {
                int k = y % 2;
                v.box(7, y, 1, 7, 1, 4, Mesh.shade(a, 1 - .09 * k)).box(7, y, 16, 7, 1, 4, Mesh.shade(a, 1 - .09 * k));
                v.box(1, y, 7, 4, 1, 7, Mesh.shade(b, 1 - .09 * k)).box(16, y, 7, 4, 1, 7, Mesh.shade(b, 1 - .09 * k));
            }
        }
        v.cyl(c, 26, c, 6.2, 1, CHARCOAL);
        glazeRound(v, c, 28, c, 4.6, 3);
        for (int j = 0; j < 5; j++) v.cyl(c, 31 + j, c, 4.6 * Math.sqrt(1 - j / 5.5), 1, WHITE);
        return v.box(10, 36, 10, 1, 4, 1, STEEL);
    }

    /** Two white spheres in a frame, with an orange band round each. */
    static VoxelModel tanker() {
        VoxelModel v = legs(new VoxelModel(21, 44, 21), 6);
        double c = 10.5;
        for (int y0 : new int[] {4, 18}) for (int j = 0; j < 14; j++) {
            double d = j + .5 - 7, r = Math.sqrt(Math.max(.5, 49 - d * d));
            v.cyl(c, y0 + j, c, r, 1, j == 6 || j == 7 ? ORANGE : j < 2 ? OFFWHITE : WHITE);
        }
        for (int[] e : new int[][] {{3, 3}, {17, 3}, {3, 17}, {17, 17}}) v.box(e[0], 3, e[1], 1, 30, 1, STEEL);
        for (int y : new int[] {10, 18, 25}) v.box(3, y, 3, 15, 1, 1, STEEL).box(3, y, 17, 15, 1, 1, STEEL).box(3, y, 3, 1, 1, 15, STEEL).box(17, y, 3, 1, 1, 15, STEEL);
        v.cyl(c, 32, c, 4, 1, CHARCOAL);
        glazeRound(v, c, 33, c, 3.6, 3);
        return v.cyl(c, 36, c, 4, 1, WHITE).cyl(c, 37, c, 2.5, 1, ORANGE).box(10, 38, 10, 1, 4, 1, STEEL);
    }

    /** A tall ship for people: rings of windows, a planted deck under a glass nose. */
    static VoxelModel colonizer() {
        VoxelModel v = legs(new VoxelModel(21, 62, 21), 6.5);
        double c = 10.5;
        v.cyl(c, 4, c, 6.6, 40, WHITE);
        for (int j = 9; j < 40; j += 7) { glazeRound(v, c, j, c, 6.7, 3); v.cyl(c, j + 3, c, 7.4, 1, OFFWHITE); }
        v.cyl(c, 6, c, 6.7, 1, ORANGE).cyl(c, 42, c, 7.2, 1, ORANGE).cyl(c, 44, c, 6, 1, LEAF);
        glazeRound(v, c, 45, c, 5.4, 5);
        for (int j = 0; j < 8; j++) v.cyl(c, 50 + j, c, 5.4 * Math.sqrt(1 - j / 8.5), 1, j > 5 ? ORANGE : WHITE);
        for (int j = 0; j < 9; j++) v.box(10, 4 + j, 1 + j / 3, 1, 1, 3, CHARCOAL).box(10, 4 + j, 17 - j / 3, 1, 1, 3, CHARCOAL)
            .box(1 + j / 3, 4 + j, 10, 3, 1, 1, CHARCOAL).box(17 - j / 3, 4 + j, 10, 3, 1, 1, CHARCOAL);
        return v;
    }

    /** A slim scout with a dish and two solar wings. */
    static VoxelModel explorer() {
        VoxelModel v = legs(new VoxelModel(21, 42, 21), 3);
        double c = 10.5;
        v.cyl(c, 4, c, 2.9, 20, WHITE).cyl(c, 8, c, 3, 2, ORANGE);
        glazeRound(v, c, 20, c, 3, 3);
        for (int s = 0; s < 2; s++) {
            int x = s == 0 ? 1 : 14;
            v.box(x, 13, 10, 6, 6, 1, SOLAR).box(x, 12, 10, 6, 1, 1, WHITE).box(x, 19, 10, 6, 1, 1, WHITE).box(x + 3, 13, 10, 1, 6, 1, STEEL);
        }
        for (int j = 0; j < 8; j++) v.cyl(c, 24 + j, c, 2.9 * Math.sqrt(1 - j / 8.0), 1, j > 5 ? ORANGE : WHITE);
        v.box(10, 31, 10, 1, 5, 1, STEEL);
        for (int j = 0; j < 3; j++) v.cyl(c, 34 + j, c, 1.2 + j, 1, OFFWHITE);
        return v;
    }

    /** A pump house on a deck over the river: a white tank, a glazed pump room, and a wheel in the stream. */
    private static VoxelModel pump(int level) {
        VoxelModel v = plot(BuildingType.WATER_PUMP, 34, PAVING);
        slats(v, 0, 0, 14, 16, 1, 10);
        // Pump room under an overhanging roof
        glaze(v, 2, 1, 2, 7, 5, 11); slats(v, 2, 1, 2, 7, 5, 3).box(4, 1, 1, 3, 4, 1, CHARCOAL);
        v.box(1, 6, 1, 9, 1, 14, WHITE);
        greenRoof(v, 2, 7, 2, 7, 11);
        // The tank grows with each level, with a blue band at the water line
        int h = 5 + 4 * level;
        v.cyl(12.5, 1, 5, 3, 1, CHARCOAL).cyl(12.5, 2, 5, 3, h, WHITE).cyl(12.5, 2 + h * 2 / 3, 5, 3, 1, 0x4F9BC4).cyl(12.5, 2 + h, 5, 2.2, 1, CHARCOAL);
        // Pipes from the river, one more for every other level
        for (int i = 0; i < 1 + level / 2; i++) {
            int x = 2 + i * 3;
            v.box(x, 1, 15, 1, 3, 8, 0x4F9BC4).clear(x, 1, 16, 1, 2, 6).box(x, 1, 22, 1, 3, 1, 0x4F9BC4).box(x, 1, 13, 1, 3, 2, 0x4F9BC4);
        }
        v.box(12, 1, 8, 1, 1, 6, 0x4F9BC4).box(9, 1, 12, 4, 1, 1, 0x4F9BC4);
        v.box(0, 1, 23, 9, 2, 1, STEEL).box(0, 1, 15, 1, 2, 8, STEEL);
        return v.clear(11, 0, 15, 4, 1, 9);
    }

    /** A painted circle with lights round it and a small glass shelter. */
    private static VoxelModel landingPad() {
        VoxelModel v = plot(BuildingType.LANDING_PAD, 12, PAVING);
        v.cyl(16, 1, 16, 14.5, 1, CONCRETE);
        for (int i = 0; i < 32; i++) for (int k = 0; k < 32; k++) {
            double r = Math.hypot(i + .5 - 16, k + .5 - 16);
            if (r < 13 && r > 11.4) v.set(i, 1, k, ORANGE);
            if (r < 7 && (i >= 12 && i < 14 || i >= 18 && i < 20 || k == 15 || k == 16) && i >= 12 && i < 20) v.set(i, 1, k, WHITE);
        }
        for (int a = 0; a < 8; a++) v.set((int) (16 + 14 * Math.cos(a * Math.PI / 4)), 2, (int) (16 + 14 * Math.sin(a * Math.PI / 4)), 0x7CFFB0 | VoxelModel.GLOW);
        glaze(v, 1, 1, 1, 7, 5, 4); v.box(0, 6, 0, 9, 1, 6, WHITE).box(7, 1, 1, 1, 5, 4, CHARCOAL);
        return v.box(30, 1, 1, 1, 9, 1, STEEL).box(29, 10, 1, 3, 1, 1, LIT);
    }

    /** Glass columns of growing algae beside a white process block; more columns each level. */
    private static VoxelModel fuelPlant(int level) {
        VoxelModel v = plot(BuildingType.FUEL_PLANT, 30, CONCRETE);
        v.box(1, 1, 1, 22, 6, 7, WHITE); glaze(v, 2, 1, 7, 20, 4, 1);
        v.box(10, 1, 7, 3, 4, 1, CHARCOAL).box(0, 7, 0, 24, 1, 10, WHITE);
        greenRoof(v, 1, 8, 1, 22, 7);
        for (int i = 0; i < level + 1; i++) {
            double x = 4.5 + i % 3 * 7.5, z = i < 3 ? 13.5 : 20;
            int h = i < 3 ? 15 : 11;
            v.cyl(x, 1, z, 2.8, 1, CHARCOAL);
            for (int j = 2; j < h; j++) v.cyl(x, j, z, 2.4, 1, j % 5 == 0 ? 0xCFE8E4 : Mesh.mix(0x4F9A3A, 0xA6D857, j / (double) h));
            v.cyl(x, h, z, 2.8, 1, WHITE);
        }
        v.box(4, 17, 13, 16, 1, 1, STEEL).box(4, 15, 13, 1, 3, 1, STEEL).box(19, 8, 13, 1, 10, 1, STEEL).box(19, 17, 6, 1, 1, 8, STEEL).box(19, 9, 6, 1, 8, 1, STEEL);
        if (level >= 3) { v.box(2, 9, 2, 10, 5, 5, CHARCOAL); glaze(v, 2, 9, 6, 10, 5, 1); v.box(1, 14, 1, 12, 1, 7, WHITE); }
        return v;
    }

    /** Banks of humming cells with cyan light between the plates, and a hydrogen sphere. */
    private static VoxelModel electrolyzer(int level) {
        VoxelModel v = plot(BuildingType.ELECTROLYZER, 30, PAVING);
        glaze(v, 1, 1, 1, 11, 6, 8); v.box(1, 1, 1, 4, 6, 8, WHITE).box(6, 1, 8, 3, 5, 1, CHARCOAL).box(0, 7, 0, 14, 1, 11, WHITE);
        for (int i = 0; i < level; i++) {
            int x = 1 + i % 3 * 5, z = i < 3 ? 13 : 19;
            v.box(x, 1, z, 4, 1, 4, CHARCOAL);
            for (int j = 2; j < 9; j++) v.box(x, j, z, 4, 1, 4, j % 3 == 1 ? 0x7CF2FF | VoxelModel.GLOW : j % 3 == 2 ? WHITE : STEEL);
            v.box(x, 9, z, 4, 1, 4, WHITE);
        }
        double r = 3.8 + level * .3;
        int up = 7;
        v.cyl(18.5, 1, 6, 3, up - 2, CHARCOAL);
        for (int j = -(int) r; j <= r; j++) v.cyl(18.5, up + j, 6, Math.sqrt(Math.max(1, r * r - j * j)), 1, j == 0 ? 0x4F9BC4 : WHITE);
        v.box(18, 1, 12, 1, 1, 10, STEEL).box(16, 1, 14, 2, 1, 1, STEEL);
        if (level >= 4) { v.box(2, 8, 2, 9, 5, 7, CHARCOAL); glaze(v, 2, 8, 8, 9, 5, 1); v.box(1, 13, 1, 11, 1, 9, WHITE); }
        return v.box(17, 1, 20, 6, 2, 3, LEAF);
    }

    /** Containers under a thin canopy. */
    static VoxelModel depot() {
        VoxelModel v = new VoxelModel(16, 14, 16);
        v.box(0, 0, 0, 16, 1, 16, CONCRETE);
        for (int x : new int[] {0, 15}) v.box(x, 1, 0, 1, 11, 1, CHARCOAL).box(x, 1, 10, 1, 11, 1, CHARCOAL);
        v.box(0, 12, 0, 16, 1, 12, WHITE);
        for (int x = 2; x < 14; x += 4) v.box(x, 12, 2, 2, 1, 8, SOLAR);
        return v;
    }

    /** A shipping container, one of the six that fit under the depot's roof. */
    static VoxelModel container(int rgb) {
        VoxelModel v = new VoxelModel(4, 4, 9);
        for (int z = 0; z < 9; z++) v.box(0, 0, z, 4, 4, 1, z % 2 == 0 ? rgb : Mesh.shade(rgb, .9));
        return v;
    }

    /** Steel poles and boards around a site while it goes up. */
    static VoxelModel scaffold(int w, int d, int h) {
        int W = w * 8, D = d * 8;
        VoxelModel v = new VoxelModel(W, h + 3, D);
        for (int x = 0; x < W; x += Math.max(1, (W - 1) / (w))) for (int z = 0; z < D; z++) if (z == 0 || z == D - 1) v.box(x, 0, z, 1, h + 2, 1, 0xD9DDE0);
        for (int z = 0; z < D; z += Math.max(1, (D - 1) / (d))) for (int x = 0; x < W; x++) if (x == 0 || x == W - 1) v.box(x, 0, z, 1, h + 2, 1, 0xD9DDE0);
        for (int y = 5; y < h + 2; y += 6) { v.box(0, y, 0, W, 1, 1, STEEL).box(0, y, D - 1, W, 1, 1, STEEL).box(0, y, 0, 1, 1, D, STEEL).box(W - 1, y, 0, 1, 1, D, STEEL); }
        return v;
    }
}
