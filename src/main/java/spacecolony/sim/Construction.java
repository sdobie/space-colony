package spacecolony.sim;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The rules for building, upgrading, repairing, cancelling and demolishing (Plan 8 §3).
 * {@code CommandPhase} enforces them; the UI asks the {@code whyNot…} methods for its
 * explanations, so a rejected command reads the same as the disabled button that would
 * have prevented it.
 */
public final class Construction {
    private Construction() {}

    public static final int MAX_LEVEL = 5;
    /** An upgrade to level L costs the type's upgrade base × L × this. */
    static final double UPGRADE_STEP = 0.5;
    /** The level at which a spaceport can launch and build ships: its third stage (Plan 16 §6.4). */
    public static final int SPACEPORT_READY = 3;
    /** What each of a spaceport's levels costs. */
    static final List<BuildCost> SPACEPORT_STAGES = List.of(BuildCost.of(40, 10, 8), BuildCost.of(50, 20, 8),
        BuildCost.of(60, 30, 10), BuildCost.of(80, 35, 12), BuildCost.of(100, 45, 15));
    static final double REPAIR = 0.25;
    static final double DEMOLISH_REFUND = 0.5;

    public static BuildCost buildCost(BuildingType t) { return BuildingCatalog.get(t).cost(); }

    public static BuildCost upgradeCost(BuildingType t, int toLevel) {
        if (t == BuildingType.SPACEPORT) return SPACEPORT_STAGES.get(Math.clamp(toLevel, 1, MAX_LEVEL) - 1);
        return BuildingCatalog.get(t).upgradeBase().scaled(toLevel * UPGRADE_STEP);
    }

    /** Repairs are instant, so the cost has no days. */
    public static BuildCost repairCost(BuildingType t) {
        BuildCost c = buildCost(t).scaled(REPAIR);
        return new BuildCost(c.resources(), 0);
    }

    /** Everything put into {@code b} for its current level: the base cost plus each upgrade step. */
    public static Map<Resource, Double> invested(Building b) {
        Map<Resource, Double> out = new EnumMap<>(Resource.class);
        if (b.level >= 1) add(out, buildCost(b.type).resources(), 1.0);
        for (int l = 2; l <= b.level; l++) add(out, upgradeCost(b.type, l).resources(), 1.0);
        return out;
    }

    /** Half of what was invested, rounded down per resource. */
    public static Map<Resource, Double> demolishRefund(Building b) {
        Map<Resource, Double> out = new EnumMap<>(Resource.class);
        for (var e : invested(b).entrySet()) {
            double v = Math.floor(e.getValue() * DEMOLISH_REFUND + 1e-9);
            if (v > 0) out.put(e.getKey(), v);
        }
        return out;
    }

    /** The step under way, in full: the base cost for a new building, else the upgrade's. */
    public static Map<Resource, Double> cancelRefund(Building b) {
        if (!b.isUnderConstruction()) return new EnumMap<>(Resource.class);
        BuildCost step = b.level == 0 ? buildCost(b.type) : upgradeCost(b.type, b.level + 1);
        return new EnumMap<>(step.resources());
    }

    /**
     * Why {@code s} can't order a new {@code t} now, or null: something to research first, or not
     * enough to pay with. Where it fits is {@link Placement}'s business.
     */
    public static String whyNotBuild(World w, Site s, BuildingType t) { return whyNotBuild(w, s.stockpile, t); }

    /** As {@link #whyNotBuild(World, Site, BuildingType)} with {@code stock} to spend. */
    public static String whyNotBuild(World w, Map<Resource, Double> stock, BuildingType t) {
        String locked = Unlocks.whyNot(w, t, 1);
        return locked != null ? locked : shortfallText(buildCost(t), stock);
    }

    public static String whyNotUpgrade(World w, Site s, Building b) {
        // Only the spaceport's stages wait for research; what else a colony has, it can improve.
        boolean stage = b.type == BuildingType.SPACEPORT && b.level >= 1 && b.level < MAX_LEVEL && !b.isUnderConstruction();
        String locked = stage ? Unlocks.whyNot(w, b.type, b.level + 1) : null;
        return locked != null ? locked : whyNotUpgrade(s, b);
    }

    /** As above, the price and state alone. */
    static String whyNotUpgrade(Site s, Building b) {
        if (b.type == BuildingType.LANDING_PAD) return "Build a spaceport instead";
        if (b.level == 0 || b.isUnderConstruction()) return "Under construction";
        if (b.level >= MAX_LEVEL) return "Already level " + MAX_LEVEL;
        if (!b.enabled) return "Damaged: repair it first";
        return shortfallText(upgradeCost(b.type, b.level + 1), s.stockpile);
    }

    public static String whyNotRepair(Site s, Building b) {
        if (b.enabled) return b.offlineDays > 0
            ? "Offline after a solar flare: back in " + b.offlineDays + (b.offlineDays == 1 ? " day" : " days")
            : "Not damaged";
        return shortfallText(repairCost(b.type), s.stockpile);
    }

    public static String whyNotCancel(Building b) {
        return b.isUnderConstruction() ? null : "Nothing under construction";
    }

    public static String whyNotDemolish(Building b) {
        return b.isUnderConstruction() ? "Under construction: cancel it instead" : null;
    }

    /** As {@link #whyNotDemolish(Building)}, and a spaceport can't go while a ship is on it. */
    public static String whyNotDemolish(World w, Site s, Building b) {
        String why = whyNotDemolish(b);
        if (why != null) return why;
        Ship onYard = b.type == BuildingType.SPACEPORT ? ShipYards.building(w, s, b) : null;
        return onYard != null ? "The spaceport is building " + onYard.name + ": finish or cancel it first" : null;
    }

    /**
     * What {@code s} would lose for good by demolishing {@code b} (Plan 14 §4), one sentence per
     * line: nothing for a damaged building or while another intact one does the same job. When
     * there is something to lose and the colony couldn't pay for a replacement, the last line says so.
     */
    public static List<String> demolishWarnings(Site s, Building b) {
        List<String> out = new ArrayList<>();
        if (!b.isIntact()) return out;
        boolean last = lastOf(s, b, EnumSet.of(b.type));
        switch (b.type) {
            case MINE -> { if (last) out.add("This is your only working mine. All this colony's ore and ice come from it."); }
            case REFINERY, FURNACE -> {
                if (lastOf(s, b, EnumSet.of(BuildingType.REFINERY, BuildingType.FURNACE)))
                    out.add("This is your only source of METAL.");
                if (last && b.type == BuildingType.REFINERY && lastOf(s, b, EnumSet.of(BuildingType.WATER_PUMP)))
                    out.add("This is your only source of WATER.");
            }
            case WATER_PUMP -> {
                if (last) out.add(lastOf(s, b, EnumSet.of(BuildingType.REFINERY)) ? "This is your only source of WATER." : "This is your only water pump.");
            }
            case FACTORY -> { if (last) out.add("This is your only source of COMPONENTS."); }
            case FARM -> { if (last) out.add("This is your only working farm."); }
            case POWER_PLANT -> {
                if (last) out.add("This is your only working power plant. Mines, farms and refineries stop without it.");
            }
            default -> { }
        }
        String poor = out.isEmpty() ? null : cantReplace(s, b);
        if (poor != null) out.add(poor);
        return out;
    }

    private static boolean lastOf(Site s, Building b, Set<BuildingType> types) {
        for (Building o : s.buildings) if (o != b && types.contains(o.type) && o.isIntact()) return false;
        return true;
    }

    /** "You couldn't afford to build another: it needs 20 METAL, and you'd have 12.", refund included; else null. */
    private static String cantReplace(Site s, Building b) {
        Map<Resource, Double> after = new EnumMap<>(s.stockpile);
        for (var e : demolishRefund(b).entrySet()) {
            double cap = s.stockpileCap.getOrDefault(e.getKey(), 1000.0);
            after.merge(e.getKey(), e.getValue(), (have, refund) -> Math.max(have, Math.min(cap, have + refund)));
        }
        BuildCost cost = buildCost(b.type);
        List<String> parts = new ArrayList<>();
        for (Resource r : cost.shortfall(after).keySet())
            parts.add(String.format("it needs %s %s, and you'd have %s", whole(cost.resources().get(r)), r,
                have(after.getOrDefault(r, 0.0))));
        return parts.isEmpty() ? null : "You couldn't afford to build another: " + String.join("; ", parts) + ".";
    }

    /**
     * "Need 12 more METAL (have 8 of 20)", naming the first missing resource and adding
     * "and 3 more COMPONENTS" for each other one; null when {@code stock} covers the cost.
     */
    static String shortfallText(BuildCost cost, Map<Resource, Double> stock) {
        Map<Resource, Double> missing = cost.shortfall(stock);
        if (missing.isEmpty()) return null;
        StringBuilder sb = new StringBuilder();
        for (var e : missing.entrySet()) {
            Resource r = e.getKey();
            if (sb.isEmpty()) {
                sb.append(String.format("Need %s more %s (have %s of %s)", whole(e.getValue()), r,
                    have(stock.getOrDefault(r, 0.0)), whole(cost.resources().get(r))));
            } else {
                sb.append(String.format(" and %s more %s", whole(e.getValue()), r));
            }
        }
        return sb.toString();
    }

    /** Whole units, rounding a shortfall up so "need 0" never appears. */
    private static String whole(double v) { return String.format("%.0f", Math.ceil(v - 1e-9)); }

    /** Whole units held, rounded down, never "-0". */
    private static String have(double v) { return String.format("%.0f", Math.max(0.0, Math.floor(v + 1e-9))); }

    private static void add(Map<Resource, Double> into, Map<Resource, Double> from, double factor) {
        for (var e : from.entrySet()) into.merge(e.getKey(), e.getValue() * factor, Double::sum);
    }
}
