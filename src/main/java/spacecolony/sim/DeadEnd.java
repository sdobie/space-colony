package spacecolony.sim;

import java.util.EnumMap;
import java.util.Map;
import spacecolony.sim.economy.DayReport;
import spacecolony.sim.economy.FlowLine;
import spacecolony.sim.economy.FlowSource;

/**
 * Plan 14: colonies that can no longer build, repair or make materials. {@code RescuePhase}
 * counts the days and sends Earth Hub its one emergency shipment; the UI asks here whether a
 * colony is stuck and what to say about it.
 */
public final class DeadEnd {
    private DeadEnd() {}

    /** The only colony Earth sends emergency supplies to. */
    public static final String AID_SITE_ID = "site-earth-hub";
    /** Days in a row a colony must be stuck before it is declared so. */
    public static final int DECLARE_DAYS = 5;
    /** Days from declaring Earth Hub stuck to its supplies landing. */
    public static final int AID_DAYS = 5;
    /** What Earth sends, once per game: enough to rebuild a small economy and to live on meanwhile. */
    public static final Map<Resource, Double> AID = aid();

    private static Map<Resource, Double> aid() {
        Map<Resource, Double> m = new EnumMap<>(Resource.class);
        m.put(Resource.METAL, 100.0);
        m.put(Resource.COMPONENTS, 50.0);
        m.put(Resource.FOOD, 400.0);
        m.put(Resource.WATER, 400.0);
        m.put(Resource.BIOMASS, 100.0);
        return java.util.Collections.unmodifiableMap(m);
    }

    /**
     * Whether {@code s} was stuck today: people live there, nothing is being built or is about to
     * come back from a solar flare, it can pay for no building it may order (a furnace with no ore
     * to smelt doesn't count) and no repair it needs, and its buildings made no METAL or COMPONENTS.
     */
    public static boolean isStuck(World w, Site s) {
        if (s.population <= 0 || s.lastDay == null) return false;
        for (Building b : s.buildings) {
            if (b.isUnderConstruction() || b.offlineDays > 0) return false;
            if (!b.enabled && Construction.whyNotRepair(s, b) == null) return false;
        }
        for (BuildingType t : BuildingType.values()) {
            if (t == BuildingType.FURNACE && !hasOre(s)) continue; // paid for in COMPONENTS, but no way out
            if (Unlocks.open(w, t) && Construction.buildCost(t).shortfall(s.stockpile).isEmpty()) return false;
        }
        return !makes(s.lastDay, Resource.METAL) && !makes(s.lastDay, Resource.COMPONENTS);
    }

    private static boolean hasOre(Site s) {
        return s.stockpile.getOrDefault(Resource.ORE, 0.0) >= 1 || makes(s.lastDay, Resource.ORE);
    }

    /** Any building's output counts, even when another building used it all. */
    private static boolean makes(DayReport day, Resource r) {
        for (FlowLine l : day.lines())
            if (l.resource() == r && l.amount() > 1e-9 && l.source() instanceof FlowSource.Building) return true;
        return false;
    }

    /** Stuck for long enough that the player has been told. */
    public static boolean isDeclared(Site s) { return s.stuckDays >= DECLARE_DAYS; }

    /** What to tell the player about a colony declared stuck; used by its event and its panel. */
    public static String message(World w, Site s) {
        if (!AID_SITE_ID.equals(s.id))
            return s.name + " can't build, repair or make materials. Ship it METAL and COMPONENTS.";
        if (w.aidArrivesTick != World.NO_AID) {
            long days = Math.max(0, w.aidArrivesTick - w.tick);
            return s.name + " has run out of building materials. Earth is sending emergency supplies, due in "
                + days + (days == 1 ? " day." : " days.");
        }
        return s.name + " is stuck again, and Earth can't send more. "
            + (canScrapForABuild(w, s) ? "Demolishing buildings for their refunds could pay for a new one."
                : otherColony(w, s) ? "Only a shipment from another colony can save it." : "It can't recover.");
    }

    /**
     * Whether everything the player could still turn into stock would pay for some building:
     * demolition refunds, a cancelled ship's cost, and what ships are carrying.
     */
    private static boolean canScrapForABuild(World w, Site s) {
        Map<Resource, Double> all = new EnumMap<>(s.stockpile);
        for (Building b : s.buildings) Construction.demolishRefund(b).forEach((r, v) -> all.merge(r, v, Double::sum));
        for (Ship ship : w.ships) {
            ship.cargo.forEach((r, v) -> all.merge(r, v, Double::sum));
            if (ship.state == ShipState.BUILDING && s.id.equals(ship.currentSiteId))
                ship.shipClass.cost().resources().forEach((r, v) -> all.merge(r, v, Double::sum));
        }
        for (BuildingType t : BuildingType.values())
            if (Unlocks.open(w, t) && Construction.buildCost(t).shortfall(all).isEmpty()) return true;
        return false;
    }

    private static boolean otherColony(World w, Site s) {
        for (Body b : w.bodies) for (Site o : b.sites) if (o != s && o.population > 0) return true;
        return false;
    }
}
