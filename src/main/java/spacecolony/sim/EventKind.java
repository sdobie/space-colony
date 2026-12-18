package spacecolony.sim;

public enum EventKind {
    METEOR_STRIKE,
    SOLAR_FLARE,
    EQUIPMENT_FAILURE,
    DISEASE_OUTBREAK,
    COMMAND_REJECTED,
    SHIP_ARRIVED,
    SHIP_DEPARTED,
    SHIP_OUT_OF_FUEL,
    GOAL_ACHIEVED,
    RESEARCH_COMPLETED,
    BUILDING_COMPLETED,
    BODY_SURVEYED,
    SHIP_COMPLETED,
    /** Goods handed back from a ship found no room and were lost (Plan 12 §3.4). */
    CARGO_LOST
}
