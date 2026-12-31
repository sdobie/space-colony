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
    CARGO_LOST,
    /** A colony is about to run out of FOOD or WATER (Plan 12 §4.2). */
    SUPPLY_WARNING,
    /** A ship on a supply route stopped itself, e.g. short of fuel (Plan 12 §5.4). */
    ROUTE_HALTED,
    /** A route ship found its destination's storage full and kept the rest aboard (Plan 12 §5.2). */
    STORAGE_FULL,
    /** A colony can't build, repair or make materials (Plan 14 §5). */
    COLONY_STUCK,
    /** Earth's one emergency shipment reached Earth Hub (Plan 14 §3). */
    AID_ARRIVED,
    /** A chapter of the road to space is done (Plan 16 §6.2). */
    CHAPTER_COMPLETED,
    /** The first rocket left the ground (Plan 16 §6.4). */
    LAUNCH
}
