package spacecolony.engine;

import java.util.EnumSet;
import java.util.Set;
import spacecolony.sim.EventKind;

/** The kinds of event that can stop the clock, as the Options dialog groups them (Plan 12 §4.3). */
public enum AutoPauseGroup {
    SHORTAGE("a colony is about to run short", EnumSet.of(EventKind.SUPPLY_WARNING)),
    DISASTER("disaster strikes", EnumSet.of(EventKind.METEOR_STRIKE, EventKind.SOLAR_FLARE,
        EventKind.EQUIPMENT_FAILURE, EventKind.DISEASE_OUTBREAK, EventKind.ROUTE_HALTED,
        EventKind.SHIP_OUT_OF_FUEL, EventKind.CARGO_LOST, EventKind.COLONY_STUCK)),
    FINISHED("something finishes", EnumSet.of(EventKind.SHIP_ARRIVED, EventKind.BUILDING_COMPLETED,
        EventKind.SHIP_COMPLETED, EventKind.RESEARCH_COMPLETED, EventKind.GOAL_ACHIEVED));

    /** On unless the player turns them off. */
    public static final Set<AutoPauseGroup> DEFAULTS = EnumSet.of(SHORTAGE, DISASTER);

    private final String label;
    private final Set<EventKind> kinds;

    AutoPauseGroup(String label, Set<EventKind> kinds) {
        this.label = label;
        this.kinds = kinds;
    }

    /** Completes "Pause when…", e.g. "a colony is about to run short". */
    public String label() { return label; }

    public boolean covers(EventKind k) { return kinds.contains(k); }
}
