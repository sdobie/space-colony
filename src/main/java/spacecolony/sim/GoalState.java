package spacecolony.sim;

import java.util.HashSet;
import java.util.Set;
import java.util.TreeMap;

public class GoalState {
    public final Set<String> achieved = new HashSet<>();
    /**
     * Counts of things that happened, for goals that can't be read off the world's state
     * (Plan 12 §6.1): buildings and upgrades finished, ships built, deliveries, route trips. Saved.
     */
    public final TreeMap<String, Long> tallies = new TreeMap<>();

    public static final String BUILDINGS = "buildings";
    public static final String UPGRADES = "upgrades";
    public static final String SHIPS_BUILT = "shipsBuilt";
    /** Launched the first rocket (Plan 16). */
    public static final String LAUNCHES = "launches";
    /** Techs researched (Plan 16; older games got some for free). */
    public static final String TECHS = "techs";
    public static final String DELIVERIES = "deliveries";
    public static final String ROUTE_TRIPS = "routeTrips";

    public void bump(String key) { tallies.merge(key, 1L, Long::sum); }

    public long tally(String key) { return tallies.getOrDefault(key, 0L); }
}
