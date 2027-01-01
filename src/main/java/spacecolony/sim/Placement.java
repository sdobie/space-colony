package spacecolony.sim;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import spacecolony.world.ColonyMap;

/**
 * What may stand where on a colony's land (Plan 15 §5). {@code CommandPhase} enforces it and the
 * colony view asks it, so a red preview and a rejected command give the same reason.
 */
public final class Placement {
    private Placement() {}

    /** How far from its walls a mine can dig, in tiles. */
    public static final int MINE_REACH = 3;

    /** How far a farm feels a river, in tiles, and how much more it grows there. */
    public static final int FARM_REACH = 5;
    public static final double RIVERSIDE = 1.25;
    /** A mine gives this much of the ground's yield with one ore tile in reach, more with each, up to the most. */
    private static final double MINE_LEAST = .8, MINE_EACH = .02, MINE_MOST = 1.4;

    /** A corner tile and a number of quarter turns. */
    public record Spot(int x, int z, int turn) {}

    public static ColonyMap land(World w, Site s) { return ColonyMap.of(w.seed, s.id, s.bodyId); }

    /** Why a {@code t} can't stand at (x, z), or null. */
    public static String whyNot(World w, Site s, BuildingType t, int x, int z, int turn) {
        return whyNot(land(w, s), s.buildings, t, x, z, turn);
    }

    /** As above, among {@code standing}; buildings with no position are ignored. */
    public static String whyNot(ColonyMap land, Collection<Building> standing, BuildingType t, int x, int z, int turn) {
        Footprint f = Footprint.of(t, turn);
        if (!ColonyMap.inside(x, z) || !ColonyMap.inside(x + f.w() - 1, z + f.d() - 1)) return "That's off the map";
        for (Building b : standing)
            if (overlaps(b, x, z, f.w(), f.d())) return article(BuildingCatalog.displayName(b.type)) + " is in the way";
        for (int i = x; i < x + f.w(); i++) for (int k = z; k < z + f.d(); k++)
            if (ColonyMap.inSquare(i, k)) return "The depot is in the way";
        if (t == BuildingType.WATER_PUMP) {
            if (!land.hasWater()) return "There's no open water here to pump";
            for (int i = x; i < x + f.w(); i++) for (int k = z; k < z + f.d(); k++)
                if (atFront(f, x, z, turn, i, k) && !land.water(i, k)) return "A pump needs its front in water";
        }
        int level = -1;
        for (int i = x; i < x + f.w(); i++) for (int k = z; k < z + f.d(); k++) {
            if (t == BuildingType.WATER_PUMP && atFront(f, x, z, turn, i, k)) continue;
            if (land.water(i, k)) return "Too wet to build on";
            if (land.lava(i, k)) return "That's molten rock";
            if (land.gone(i, k)) return "There's nothing there to build on";
            if (level < 0) level = land.height(i, k);
            else if (land.height(i, k) != level) return "The ground isn't level";
        }
        if (t == BuildingType.MINE && !land.oreWithin(x, z, f.w(), f.d(), MINE_REACH))
            return "A mine needs " + (land.seam().equals("ore") ? "ore" : "a " + land.seam()) + " within " + MINE_REACH + " tiles";
        return null;
    }

    /** Whether a standing building's ground is still firm and level: the land of its world may have been remade since (Plan 18). */
    public static boolean holds(ColonyMap land, Building b) {
        Footprint f = Footprint.of(b.type, b.turn);
        if (!ColonyMap.inside(b.x, b.z) || !ColonyMap.inside(b.x + f.w() - 1, b.z + f.d() - 1)) return false;
        for (int i = b.x; i < b.x + f.w(); i++) for (int k = b.z; k < b.z + f.d(); k++)
            if (land.lava(i, k) || land.gone(i, k) || !land.living() && land.height(i, k) != land.height(b.x, b.z)) return false;
        return true;
    }

    /** Whether tile (i, k) is in the front row, the door's side, of a plot turned {@code turn}. */
    private static boolean atFront(Footprint f, int x, int z, int turn, int i, int k) {
        return switch (turn & 3) {
            case 0 -> k == z + f.d() - 1;
            case 1 -> i == x;
            case 2 -> k == z;
            default -> i == x + f.w() - 1;
        };
    }

    /** Height, in tiles, of the floor of a {@code t} at (x, z): its dry ground. */
    public static float floor(ColonyMap land, BuildingType t, int x, int z, int turn) {
        if (t != BuildingType.WATER_PUMP) return land.y(Math.clamp(x, 0, ColonyMap.SIZE - 1), Math.clamp(z, 0, ColonyMap.SIZE - 1));
        Footprint f = Footprint.of(t, turn);
        float y = 0;
        for (int i = x; i < x + f.w(); i++) for (int k = z; k < z + f.d(); k++) y = Math.max(y, land.y(i, k));
        return y;
    }

    /**
     * How well the ground here suits a {@code t}, 1 being ordinary (Plan 16 §4): a mine gives more
     * with more ore in reach, a farm by the water grows more. Everything else is 1.
     */
    public static double groundFactor(ColonyMap land, BuildingType t, int x, int z, int turn) {
        Footprint f = Footprint.of(t, turn);
        return switch (t) {
            case MINE -> Math.min(MINE_MOST, MINE_LEAST + MINE_EACH * land.oreCount(x, z, f.w(), f.d(), MINE_REACH));
            case FARM -> land.waterWithin(x, z, f.w(), f.d(), FARM_REACH) ? RIVERSIDE : 1.0;
            default -> 1.0;
        };
    }

    /** As above for a standing building; 1 for one with no position. */
    public static double groundFactor(World w, Site s, Building b) {
        if (!b.isPlaced() || b.type != BuildingType.MINE && b.type != BuildingType.FARM) return 1.0;
        return groundFactor(land(w, s), b.type, b.x, b.z, b.turn);
    }

    /** What the ground at a legal spot does for a {@code t}, in words, or null when nothing special. */
    public static String groundWords(ColonyMap land, BuildingType t, int x, int z, int turn) {
        double g = groundFactor(land, t, x, z, turn);
        String change = String.format("%+.0f%%", (g - 1) * 100);
        Footprint f = Footprint.of(t, turn);
        return switch (t) {
            case MINE -> land.oreCount(x, z, f.w(), f.d(), MINE_REACH) + " " + land.seam() + " tiles in reach: " + change;
            case FARM -> g > 1 ? "By the water: " + change + " food" : "Farms near water grow more";
            default -> null;
        };
    }

    /** Whether {@code b} stands on any tile of this plot. */
    public static boolean overlaps(Building b, int x, int z, int w, int d) {
        if (!b.isPlaced()) return false;
        Footprint f = Footprint.of(b.type, b.turn);
        return b.x < x + w && x < b.x + f.w() && b.z < z + d && z < b.z + f.d();
    }

    /**
     * A good legal spot for a {@code t}, or null when there is none: near the depot, door towards
     * it, a tile clear of its neighbours for paths if possible, and off the ground only mines can use.
     */
    public static Spot bestSpot(World w, Site s, BuildingType t) { return bestSpot(land(w, s), s.buildings, t); }

    public static Spot bestSpot(ColonyMap land, Collection<Building> standing, BuildingType t) {
        List<Spot> spots = new ArrayList<>();
        List<Double> scores = new ArrayList<>();
        double mid = ColonyMap.SQUARE + ColonyMap.SQUARE_SIZE / 2.0;
        for (int turn = 0; turn < 4; turn++) {
            Footprint f = Footprint.of(t, turn);
            for (int x = 0; x + f.w() <= ColonyMap.SIZE; x++) for (int z = 0; z + f.d() <= ColonyMap.SIZE; z++) {
                double dx = x + f.w() / 2.0 - mid, dz = z + f.d() / 2.0 - mid;
                double score = Math.hypot(dx, dz);
                // Doors look towards the depot's side of the map: +z, -x, -z, +x by turn.
                double away = switch (turn) { case 0 -> dz; case 1 -> -dx; case 2 -> -dz; default -> dx; };
                // A pump's door is at its back, with its front in the river.
                score += Math.max(0, t == BuildingType.WATER_PUMP ? -away : away) * .5;
                if (t != BuildingType.MINE && land.oreWithin(x, z, f.w(), f.d(), MINE_REACH)) score += 6;
                // Better ground is worth a walk.
                if (t == BuildingType.MINE || t == BuildingType.FARM) score -= 20 * (groundFactor(land, t, x, z, turn) - 1);
                spots.add(new Spot(x, z, turn));
                scores.add(score);
            }
        }
        Integer[] order = new Integer[spots.size()];
        for (int i = 0; i < order.length; i++) order[i] = i;
        java.util.Arrays.sort(order, Comparator.comparingDouble(scores::get)); // stable: ties go to the first scanned
        Spot crowded = null;
        for (int i : order) {
            Spot p = spots.get(i);
            if (whyNot(land, standing, t, p.x(), p.z(), p.turn()) != null) continue;
            Footprint f = Footprint.of(t, p.turn());
            boolean clear = !(p.x() - 1 < ColonyMap.SQUARE + ColonyMap.SQUARE_SIZE && ColonyMap.SQUARE < p.x() + f.w() + 1
                && p.z() - 1 < ColonyMap.SQUARE + ColonyMap.SQUARE_SIZE && ColonyMap.SQUARE < p.z() + f.d() + 1);
            for (Building b : standing) clear &= !overlaps(b, p.x() - 1, p.z() - 1, f.w() + 2, f.d() + 2);
            if (clear) return p;
            if (crowded == null) crowded = p;
        }
        return crowded;
    }

    /** Adds a finished level-1 {@code t} on its best spot, or returns null when nothing fits. */
    public static Building place(World w, Site s, BuildingType t) {
        Spot p = bestSpot(w, s, t);
        if (p == null) return null;
        Building b = new Building(t, 1);
        b.put(p);
        return s.addBuilding(b);
    }

    /**
     * Gives every building with no position a spot (saves from before Plan 15): mines first, since
     * they need ore, then the biggest. A mine that can't reach ore still gets level ground, because
     * it was built before the rule.
     */
    public static void placeAll(World w, Site s) {
        ColonyMap land = land(w, s);
        List<Building> todo = new ArrayList<>(s.buildings);
        todo.removeIf(Building::isPlaced);
        todo.sort(Comparator.<Building>comparingInt(b -> b.type == BuildingType.MINE ? 0 : 1)
            .thenComparingInt(b -> { Footprint f = Footprint.of(b.type); return -f.w() * f.d(); }));
        for (Building b : todo) {
            Spot p = bestSpot(land, s.buildings, b.type);
            if (p == null && b.type == BuildingType.MINE) p = bestSpot(land, s.buildings, BuildingType.HABITAT);
            if (p != null) b.put(p);
        }
    }

    private static String article(String name) {
        return ("AEIOU".indexOf(name.charAt(0)) >= 0 ? "An " : "A ") + name.toLowerCase(java.util.Locale.ROOT);
    }
}
