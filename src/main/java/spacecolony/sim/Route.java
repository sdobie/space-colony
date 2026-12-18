package spacecolony.sim;

import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;

/**
 * A hauler's or tanker's standing round trip between two colonies (Plan 12 §5): it loads
 * {@code outbound} at home and delivers it away, then loads {@code inbound} away (possibly
 * nothing) and brings it home, until stopped.
 */
public record Route(String homeSiteId, String awaySiteId,
                    Map<Resource, Double> outbound, Map<Resource, Double> inbound,
                    LeaveRule leave) {
    /** When a loading route ship leaves. */
    public enum LeaveRule {
        /** Once the leg's manifest is aboard, however long that takes. */
        WHEN_FULL,
        /** Once the manifest is aboard or after {@link #WAIT_DAYS} days with whatever is loaded. */
        AFTER_5_DAYS
    }

    /** Which way the ship is going: home to away, or back. */
    public enum Leg { OUTBOUND, INBOUND }

    /** Days an {@link LeaveRule#AFTER_5_DAYS} ship waits for its load. */
    public static final int WAIT_DAYS = 5;

    public Route {
        outbound = clean(outbound);
        inbound = clean(inbound);
    }

    private static Map<Resource, Double> clean(Map<Resource, Double> m) {
        EnumMap<Resource, Double> out = new EnumMap<>(Resource.class);
        if (m != null) m.forEach((r, v) -> { if (v != null && v > 1e-9) out.put(r, v); });
        return Collections.unmodifiableMap(out);
    }

    /** The colony a ship on {@code leg} loads at. */
    public String loadAt(Leg leg) { return leg == Leg.OUTBOUND ? homeSiteId : awaySiteId; }

    /** The colony a ship on {@code leg} delivers to. */
    public String deliverTo(Leg leg) { return leg == Leg.OUTBOUND ? awaySiteId : homeSiteId; }

    /** What a ship on {@code leg} carries. */
    public Map<Resource, Double> manifest(Leg leg) { return leg == Leg.OUTBOUND ? outbound : inbound; }

    public static Leg other(Leg leg) { return leg == Leg.OUTBOUND ? Leg.INBOUND : Leg.OUTBOUND; }

    public static double mass(Map<Resource, Double> m) {
        double t = 0;
        for (double v : m.values()) t += v;
        return t;
    }
}
