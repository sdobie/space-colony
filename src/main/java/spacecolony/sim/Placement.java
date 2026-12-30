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
        for (int i = x; i < x + f.w(); i++) for (int k = z; k < z + f.d(); k++)
            if (land.water(i, k)) return "Too wet to build on";
        for (int i = x; i < x + f.w(); i++) for (int k = z; k < z + f.d(); k++)
            if (land.height(i, k) != land.height(x, z)) return "The ground isn't level";
        if (t == BuildingType.MINE && !land.oreWithin(x, z, f.w(), f.d(), MINE_REACH))
            return "A mine needs ore within " + MINE_REACH + " tiles";
        return null;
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
                score += Math.max(0, away) * .5;
                if (t != BuildingType.MINE && land.oreWithin(x, z, f.w(), f.d(), MINE_REACH)) score += 6;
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
