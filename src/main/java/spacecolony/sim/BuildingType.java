package spacecolony.sim;

public enum BuildingType {
    HABITAT,
    FARM,
    MINE,
    REFINERY,
    FURNACE,
    FACTORY,
    POWER_PLANT,
    /** Launches and builds ships. Its first three levels are its stages (Plan 16). */
    SPACEPORT,
    RESEARCH_LAB,
    /** Brews SYNFUEL from BIOMASS (Plan 10). */
    FUEL_PLANT,
    /** Splits ICE into HYDROGEN (Plan 12). */
    ELECTROLYZER,
    /** Draws WATER from a river (Plan 16). */
    WATER_PUMP,
    /** Where a new colony's ships come down; arrives with it (Plan 16). */
    LANDING_PAD
}
