package spacecolony.sim;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import spacecolony.sim.BuildingSpec.Rate;
import spacecolony.sim.BuildingSpec.Rate.Kind;

/**
 * Building rates, costs and descriptions. The constants are the numbers ProductionPhase used
 * through Plan 6; ProductionParityTest pins them.
 */
public final class BuildingCatalog {
    private BuildingCatalog() {}

    /** Energy every enabled non-power building draws per level per day. */
    public static final double POWER_DRAW = 2.0;
    /** Power plant output per level at 1 AU; falls with distance² from the sun. */
    public static final double POWER_PLANT_OUTPUT = 10.0;
    public static final double MINE_ORE = 3.0;
    public static final double MINE_SILICATE = 1.0;
    /** Ice dug where the ground holds it (richest on icy bodies); refineries turn it into water. */
    public static final double MINE_ICE = 2.0;
    /** Gas-giant atmospheric fuel, once Atmospheric Mining is researched. */
    public static final double MINE_GAS_FUEL = 2.0;
    public static final double FARM_BIOMASS = 0.5;
    public static final double FARM_WATER = 0.3;
    public static final double FARM_FOOD = 1.5;
    /** Seed stock a farm saves from each harvest, anywhere (spec: biomass "closes loop on repeat planting"). */
    public static final double FARM_BIOMASS_RESEED = 0.3;
    /** Extra biomass grown from living soil, × the ground's BIOMASS yield (Earth-like bodies have it). */
    public static final double FARM_SOIL_BIOMASS = 2.5;
    public static final double REFINERY_ORE = 1.5;
    public static final double REFINERY_METAL_PER_ORE = 0.8;
    public static final double REFINERY_ICE = 1.0;
    public static final double REFINERY_WATER_PER_ICE = 0.9;
    /** Furnace: a refinery's ore intake at a quarter of its metal per ore; needs no METAL to build. */
    public static final double FURNACE_ORE = REFINERY_ORE;
    public static final double FURNACE_METAL_PER_ORE = REFINERY_METAL_PER_ORE * 0.25;
    public static final double LAB_POINTS = 1.0;
    public static final int HABITAT_CAP = 150;
    /** Factory: metal and silicate in, components out, per level per day. */
    public static final double FACTORY_METAL = 0.5;
    public static final double FACTORY_SILICATE = 0.5;
    public static final double FACTORY_COMPONENTS = 0.5;
    /** METAL a factory leaves in store, so there is always enough to repair what makes more (Plan 16). */
    public static final double FACTORY_LEAVES_METAL = 10.0;
    /** Fuel plant: biomass in, synfuel out, per level per day; runs after the farms (Plan 10). */
    public static final double FUEL_PLANT_BIOMASS = 1.0;
    public static final double FUEL_PLANT_SYNFUEL = 2.0;
    /** Days of planting BIOMASS a fuel plant leaves for the colony's farms (Plan 13 §2.3). */
    public static final double FARM_RESERVE_DAYS = 10.0;
    /** Electrolysis plant (Plan 12): ICE in, HYDROGEN out, per level per day; twice a normal building's power. */
    public static final double ELECTROLYZER_ICE = 2.0;
    public static final double ELECTROLYZER_HYDROGEN = 1.0;
    public static final double ELECTROLYZER_POWER_DRAW = 2 * POWER_DRAW;

    /** Days of WATER electrolysis leaves for people and farms when it splits river water (Plan 16). */
    public static final double WATER_RESERVE_DAYS = 20.0;
    /** Water pump (Plan 16): one serves about 150 people and two farms. */
    public static final double PUMP_WATER = 1.5;

    private static final Map<BuildingType, BuildingSpec> SPECS = new EnumMap<>(BuildingType.class);

    static {
        add(BuildingType.HABITAT, "Habitat",
            "Housing. Each level raises the population cap by " + HABITAT_CAP + ".",
            POWER_DRAW, List.of(),
            BuildCost.of(25, 5, 5));
        add(BuildingType.FARM, "Farm",
            "Grows food from biomass and water, and saves biomass to replant. On living soil it"
                + " grows more biomass than it plants; elsewhere it needs biomass shipped in, and"
                + " without any it sits idle.",
            POWER_DRAW, List.of(
                new Rate(Resource.BIOMASS, FARM_BIOMASS, Kind.INPUT),
                new Rate(Resource.WATER, FARM_WATER, Kind.INPUT),
                new Rate(Resource.FOOD, FARM_FOOD, Kind.OUTPUT),
                new Rate(Resource.BIOMASS, FARM_BIOMASS_RESEED, Kind.OUTPUT),
                new Rate(Resource.BIOMASS, FARM_SOIL_BIOMASS, Kind.YIELD_OUTPUT)),
            BuildCost.of(15, 5, 3));
        add(BuildingType.MINE, "Mine",
            "Digs ore, silicate and ice; output depends on what's in the ground here. At a gas giant,"
                + " with Atmospheric Mining, it also pulls fuel from the air.",
            POWER_DRAW, List.of(
                new Rate(Resource.ORE, MINE_ORE, Kind.YIELD_OUTPUT),
                new Rate(Resource.SILICATE, MINE_SILICATE, Kind.YIELD_OUTPUT),
                new Rate(Resource.ICE, MINE_ICE, Kind.YIELD_OUTPUT)),
            BuildCost.of(20, 5, 4));
        add(BuildingType.REFINERY, "Refinery",
            "Turns ore into metal and ice into water.",
            POWER_DRAW, List.of(
                new Rate(Resource.ORE, REFINERY_ORE, Kind.INPUT),
                new Rate(Resource.METAL, REFINERY_ORE * REFINERY_METAL_PER_ORE, Kind.OUTPUT),
                new Rate(Resource.ICE, REFINERY_ICE, Kind.INPUT),
                new Rate(Resource.WATER, REFINERY_ICE * REFINERY_WATER_PER_ICE, Kind.OUTPUT)),
            BuildCost.of(25, 10, 5));
        add(BuildingType.FURNACE, "Furnace",
            "Smelts ore into metal, at a quarter of a refinery's yield. It needs no metal to build,"
                + " so a colony that has spent its metal can still make more.",
            POWER_DRAW, List.of(
                new Rate(Resource.ORE, FURNACE_ORE, Kind.INPUT),
                new Rate(Resource.METAL, FURNACE_ORE * FURNACE_METAL_PER_ORE, Kind.OUTPUT)),
            new BuildCost(Map.of(Resource.COMPONENTS, 5.0), 3));
        // Level 1 needs no COMPONENTS, so a colony that has spent them all can still make more;
        // upgrades scale the old cost and still take COMPONENTS.
        add(BuildingType.FACTORY, "Factory",
            "Assembles components from metal and silicate, leaving 10 metal in store for repairs. Components pay for new buildings and"
                + " upgrades. It needs only metal to build, so a colony that has spent its components"
                + " can still make more.",
            POWER_DRAW, List.of(
                new Rate(Resource.METAL, FACTORY_METAL, Kind.INPUT),
                new Rate(Resource.SILICATE, FACTORY_SILICATE, Kind.INPUT),
                new Rate(Resource.COMPONENTS, FACTORY_COMPONENTS, Kind.OUTPUT)),
            new BuildCost(Map.of(Resource.METAL, 30.0), 5), BuildCost.of(30, 5, 5));
        add(BuildingType.FUEL_PLANT, "Fuel plant",
            "Brews synfuel from biomass. Synfuel burns at half the value of hydrogen, but any colony"
                + " with biomass can make it. It always leaves the farms ten days of planting.",
            POWER_DRAW, List.of(
                new Rate(Resource.BIOMASS, FUEL_PLANT_BIOMASS, Kind.INPUT),
                new Rate(Resource.SYNFUEL, FUEL_PLANT_SYNFUEL, Kind.OUTPUT)),
            BuildCost.of(20, 10, 4));
        add(BuildingType.ELECTROLYZER, "Electrolysis plant",
            "Splits ice into hydrogen fuel, or what the pumps bring up once there's no ice. Power-hungry."
                + " Runs last, and leaves 20 days of water for people and farms.",
            ELECTROLYZER_POWER_DRAW, List.of(
                new Rate(Resource.ICE, ELECTROLYZER_ICE, Kind.INPUT),
                new Rate(Resource.HYDROGEN, ELECTROLYZER_HYDROGEN, Kind.OUTPUT)),
            BuildCost.of(25, 10, 5));
        add(BuildingType.POWER_PLANT, "Power plant",
            "Solar power for the other buildings. Output falls with distance from the sun; if"
                + " demand outruns it, farms, mines, refineries and factories slow down.",
            0.0, List.of(),
            BuildCost.of(20, 10, 4));
        add(BuildingType.SPACEPORT, "Spaceport",
            "Launches rockets and builds ships. It goes up in three stages: the pad, the gantry and"
                + " tower, then fuel and hangar. More levels after that build ships faster.",
            POWER_DRAW, List.of(),
            Construction.SPACEPORT_STAGES.get(0));
        add(BuildingType.WATER_PUMP, "Water pump",
            "Draws water from a river or lake. Its front must stand in the water.",
            POWER_DRAW, List.of(new Rate(Resource.WATER, PUMP_WATER, Kind.OUTPUT)),
            BuildCost.of(10, 3, 2));
        add(BuildingType.LANDING_PAD, "Landing pad",
            "Where ships come down until there's a spaceport. Every new colony arrives with one.",
            0.0, List.of(),
            BuildCost.of(10, 0, 2));
        add(BuildingType.RESEARCH_LAB, "Research lab",
            "Produces research points for the active tech.",
            POWER_DRAW, List.of(),
            BuildCost.of(20, 10, 5));
    }

    private static void add(BuildingType t, String name, String summary, double draw, List<Rate> rates,
                            BuildCost cost) {
        add(t, name, summary, draw, rates, cost, cost);
    }

    private static void add(BuildingType t, String name, String summary, double draw, List<Rate> rates,
                            BuildCost cost, BuildCost upgradeBase) {
        SPECS.put(t, new BuildingSpec(t, name, summary, draw, rates, cost, upgradeBase));
    }

    /** Energy a level-{@code level} {@code t} draws a day; a spaceport draws none until it can launch. */
    public static double powerDraw(BuildingType t, int level) {
        int levels = t == BuildingType.SPACEPORT ? Math.max(0, level - Construction.SPACEPORT_READY + 1) : level;
        return get(t).powerDrawPerLevel() * levels;
    }

    public static BuildingSpec get(BuildingType t) { return SPECS.get(t); }

    /** Every spec, in enum order. */
    public static List<BuildingSpec> all() { return List.copyOf(SPECS.values()); }

    public static String displayName(BuildingType t) { return SPECS.get(t).displayName(); }
}
