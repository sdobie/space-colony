package spacecolony.sim;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import spacecolony.sim.economy.DayReport;

/**
 * One colony at a fixed (lat, lon) on a body. Its buildings stand on the land {@link Placement#land} gives it.
 */
public class Site {
    public final String id;
    public String name;
    public final String bodyId;
    public final double lat;
    public final double lon;
    /** Baseline population cap before HABITAT boost. 200 for Earth Hub, 100 for colonizer-planted. */
    public final int siteBase;
    public int population;
    public int populationCap;
    public double morale; // 0.0 .. TechEffects.moraleCeiling (1.0 base, up to 1.56 with life support)
    public final Map<Resource, Double> stockpile = new EnumMap<>(Resource.class);
    public final Map<Resource, Double> stockpileCap = new EnumMap<>(Resource.class);
    /** Last computed net production rate per day; refreshed each tick. */
    public final Map<Resource, Double> productionRateCache = new EnumMap<>(Resource.class);
    public final List<Building> buildings = new ArrayList<>();
    /**
     * Impact dust from a major or catastrophic meteor strike (Plan 11 §4.1): while
     * {@code dustDays > 0} every farm here makes only {@code dustFactor} of its FOOD.
     */
    public int dustDays;
    public double dustFactor = 1.0;
    /** FOOD and WATER already warned about as running short (Plan 12 §4.2); saved. */
    public final java.util.EnumSet<Resource> supplyWarned = java.util.EnumSet.noneOf(Resource.class);
    /** Days in a row this colony could build, repair and make nothing (Plan 14, {@link DeadEnd}); saved. */
    public int stuckDays;
    /** Yesterday's itemised economy; not saved, so null until the first tick after a load. */
    public DayReport lastDay;

    public Site(String id, String name, String bodyId, double lat, double lon, int siteBase) {
        this.id = id;
        this.name = name;
        this.bodyId = bodyId;
        this.lat = lat;
        this.lon = lon;
        this.siteBase = siteBase;
        this.populationCap = siteBase;   // initial cap before any HABITAT boost; recomputed each tick
        this.morale = 1.0;
        for (Resource r : Resource.values()) {
            stockpile.put(r, 0.0);
            stockpileCap.put(r, 1000.0);
            productionRateCache.put(r, 0.0);
        }
    }

    /**
     * Adds up to {@code amount} of {@code r} to the stockpile, no further than its cap, and
     * returns how much went in (Plan 12 §3.4): goods handed back from a ship never overfill
     * storage only to be clipped away unseen.
     */
    public double accept(Resource r, double amount) {
        if (amount <= 0) return 0.0;
        double have = stockpile.getOrDefault(r, 0.0);
        double room = Math.max(0.0, stockpileCap.getOrDefault(r, 1000.0) - have);
        double in = Math.min(amount, room);
        if (in > 0) stockpile.put(r, have + in);
        return in;
    }

    /** Appends {@code b}, giving it the next free id if it has none. */
    public Building addBuilding(Building b) {
        if (b.id == 0) b.id = nextBuildingId();
        buildings.add(b);
        return b;
    }

    /** One more than the highest building id here (1 for an empty colony). */
    public int nextBuildingId() {
        int max = 0;
        for (Building b : buildings) max = Math.max(max, b.id);
        return max + 1;
    }

    /** The building with this id, or null. */
    public Building findBuilding(int id) {
        for (Building b : buildings) if (b.id == id) return b;
        return null;
    }
}
