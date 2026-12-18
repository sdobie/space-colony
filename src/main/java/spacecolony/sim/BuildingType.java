package spacecolony.sim;

public enum BuildingType {
    HABITAT,
    FARM,
    MINE,
    REFINERY,
    FURNACE,
    FACTORY,
    POWER_PLANT,
    SHIPYARD,
    RESEARCH_LAB,
    /** Brews SYNFUEL from BIOMASS (Plan 10). */
    FUEL_PLANT,
    /** Splits ICE into HYDROGEN (Plan 12). */
    ELECTROLYZER
}
