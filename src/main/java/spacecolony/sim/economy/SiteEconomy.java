package spacecolony.sim.economy;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import spacecolony.sim.Body;
import spacecolony.sim.BodyType;
import spacecolony.sim.Building;
import spacecolony.sim.BuildingCatalog;
import spacecolony.sim.BuildingType;
import spacecolony.sim.OrbitalGeometry;
import spacecolony.sim.Placement;
import spacecolony.sim.Resource;
import spacecolony.sim.ResourceYieldSampler;
import spacecolony.sim.Site;
import spacecolony.sim.TechEffects;
import spacecolony.sim.Workforce;
import spacecolony.sim.World;

/**
 * One colony's day of power, eating and building production, as an itemised report.
 * The arithmetic and its order are exactly Plan 6's ProductionPhase (ProductionParityTest
 * pins them). Mutates only {@code stock}: the production phase passes the site's real
 * stockpile, previews pass a copy.
 */
public final class SiteEconomy {
    public static final double POP_FOOD_PER_DAY = 0.01;     // per person
    public static final double POP_WATER_PER_DAY = 0.005;
    /** Ground yields under these are "none" and "poor" in the UI. */
    static final double NO_YIELD = 0.01;
    static final double LOW_YIELD = 0.25;

    private SiteEconomy() {}

    public static DayReport run(World w, Body b, Site s, List<Building> buildings, Map<Resource, Double> stock) {
        DayReport report = new DayReport();
        // 0. Hands: a building short of workers runs that much slower (Plan 16 §6.5).
        List<Workforce.Crew> crews = Workforce.assign(s.population, buildings);
        for (Workforce.Crew c : crews) { report.jobs += c.wanted(); report.workers += c.have(); }

        // 1. Power balance.
        double powerProduced = 0;
        double powerDemand = 0;
        for (int i = 0; i < buildings.size(); i++) {
            Building bd = buildings.get(i);
            if (!bd.enabled || bd.offlineDays > 0) continue;
            if (bd.level == 0) continue; // still under construction: draws nothing
            FlowSource src = new FlowSource.Building(i, bd.type, bd.level);
            double staff = crews.get(i).share();
            if (bd.type == BuildingType.POWER_PLANT) {
                // Solar output scales with 1/r^2 (r = distance from sun, in AU).
                double r = OrbitalGeometry.sunDistance(w, b);
                double output = BuildingCatalog.POWER_PLANT_OUTPUT * bd.level / Math.max(0.05, r * r)
                              * TechEffects.powerPlantMultiplier(w.tech) * staff;
                powerProduced += output;
                report.add(new FlowLine(src, Resource.ENERGY, output, output));
            } else {
                double draw = BuildingCatalog.powerDraw(bd.type, bd.level) * staff;
                powerDemand += draw;
                report.add(new FlowLine(src, Resource.ENERGY, -draw, -draw));
            }
        }
        double dayPower = powerDemand <= 0 ? 1.0 : Math.min(1.0, powerProduced / powerDemand);
        report.powerMade = powerProduced;
        report.powerUsed = powerDemand;
        report.powerFactor = dayPower;

        // 2. Population eats (always paid first).
        FlowSource people = new FlowSource.Population(s.population);
        double foodNeed = s.population * POP_FOOD_PER_DAY;
        double waterNeed = s.population * POP_WATER_PER_DAY;
        consume(stock, report, people, Resource.FOOD, foodNeed, foodNeed);
        consume(stock, report, people, Resource.WATER, waterNeed, waterNeed);

        // 3. Production by building type, in list order (earlier buildings get inputs first).
        ResourceYieldSampler yields = b.resourceYields;
        // Farms' replanting biomass lands at the end of the day, so it can't feed another farm today.
        List<FlowLine> harvests = new ArrayList<>();
        List<Integer> furnaces = new ArrayList<>();
        List<Integer> fuelPlants = new ArrayList<>();
        List<Integer> electrolyzers = new ArrayList<>();
        double pumped = 0; // WATER the pumps brought up today
        for (int i = 0; i < buildings.size(); i++) {
            Building bd = buildings.get(i);
            FlowSource src = new FlowSource.Building(i, bd.type, bd.level);
            if (!bd.enabled || bd.offlineDays > 0) {
                report.addOutcome(new BuildingOutcome(i, bd.type, bd.level, false, 0.0, Limit.DISABLED, null));
                continue;
            }
            if (bd.level == 0) {
                report.addOutcome(new BuildingOutcome(i, bd.type, bd.level, true, 0.0, Limit.CONSTRUCTING, null));
                continue;
            }
            // Power and hands slow a building alike, and together.
            double staff = crews.get(i).share(), powerFactor = dayPower * staff;
            Limit slowed = slowed(dayPower, staff);
            switch (bd.type) {
                case MINE -> {
                    if (yields == null) {
                        report.addOutcome(new BuildingOutcome(i, bd.type, bd.level, true, 0.0, Limit.NO_YIELD, Resource.ORE));
                        break;
                    }
                    double ground = Placement.groundFactor(w, s, bd);
                    double y = yields.sample(Resource.ORE, s.lat, s.lon) * ground;
                    double oreMult = TechEffects.mineOreMultiplier(w.tech);
                    double produced = bd.level * BuildingCatalog.MINE_ORE * y * powerFactor
                                    * oreMult;
                    produce(stock, report, src, Resource.ORE, produced,
                        bd.level * BuildingCatalog.MINE_ORE * y * oreMult);
                    // Mines also yield silicate, scaled.
                    double sy = yields.sample(Resource.SILICATE, s.lat, s.lon) * ground;
                    double siMult = TechEffects.mineSilicateMultiplier(w.tech);
                    double si = bd.level * BuildingCatalog.MINE_SILICATE * sy * powerFactor
                              * siMult;
                    produce(stock, report, src, Resource.SILICATE, si,
                        bd.level * BuildingCatalog.MINE_SILICATE * sy * siMult);
                    // Ice, where the ground holds it (spec: mines yield ORE / SILICATE / ICE by body).
                    double iy = yields.sample(Resource.ICE, s.lat, s.lon) * ground;
                    double ice = bd.level * BuildingCatalog.MINE_ICE * iy * powerFactor;
                    if (iy > 0) produce(stock, report, src, Resource.ICE, ice, bd.level * BuildingCatalog.MINE_ICE * iy);
                    // Atmospheric mining: gas-giant MINE buildings extract FUEL when the tech is researched.
                    boolean gasGiant = b.type == BodyType.GAS_GIANT;
                    boolean fuelTech = TechEffects.gasGiantFuelEnabled(w.tech);
                    double fy = gasGiant ? yields.sample(Resource.HYDROGEN, s.lat, s.lon) : 0.0;
                    if (gasGiant && fuelTech) {
                        double fuel = bd.level * BuildingCatalog.MINE_GAS_FUEL * fy * powerFactor;
                        produce(stock, report, src, Resource.HYDROGEN, fuel, bd.level * BuildingCatalog.MINE_GAS_FUEL * fy);
                    }
                    // A fuel-mining gas-giant mine is judged by its fuel yield, an ice mine by its ice,
                    // any other by its ore.
                    boolean fuelMine = gasGiant && fuelTech;
                    boolean iceMine = !fuelMine && iy > y;
                    double mainYield = fuelMine ? fy : iceMine ? iy : y;
                    Resource mainRes = fuelMine ? Resource.HYDROGEN : iceMine ? Resource.ICE : Resource.ORE;
                    Limit limit = null;
                    Resource limitRes = null;
                    if (slowed != null) limit = slowed;
                    else if (gasGiant && !fuelTech && fy >= NO_YIELD) { limit = Limit.NEEDS_TECH; limitRes = Resource.HYDROGEN; }
                    else if (mainYield < NO_YIELD) { limit = Limit.NO_YIELD; limitRes = mainRes; }
                    else if (mainYield < LOW_YIELD) { limit = Limit.LOW_YIELD; limitRes = mainRes; }
                    report.addOutcome(new BuildingOutcome(i, bd.type, bd.level, true, efficiency(report, i), limit, limitRes));
                }
                case FARM -> {
                    // Consume biomass + water; produce food.
                    double waterDemandFactor = TechEffects.farmWaterDemandMultiplier(w.tech);
                    double biomassAsked = bd.level * BuildingCatalog.FARM_BIOMASS * powerFactor;
                    double biomassConsumed = consume(stock, report, src, Resource.BIOMASS, biomassAsked,
                        bd.level * BuildingCatalog.FARM_BIOMASS);
                    consume(stock, report, src, Resource.WATER, bd.level * BuildingCatalog.FARM_WATER * powerFactor * waterDemandFactor,
                        bd.level * BuildingCatalog.FARM_WATER * waterDemandFactor);
                    double ground = Placement.groundFactor(w, s, bd);
                    double foodMult = TechEffects.farmFoodMultiplier(w.tech) * ground;
                    // Impact dust (Plan 11) dims the sky: full planting and watering, less FOOD.
                    double dust = s.dustDays > 0 ? s.dustFactor : 1.0;
                    // The biomass ask already carries the brownout, so its share is just the shortfall
                    // of biomass on hand; powerFactor counts once (Plan 12 §3.3).
                    double foodProduced = bd.level * BuildingCatalog.FARM_FOOD * powerFactor *
                                          Math.min(1.0, biomassConsumed / Math.max(1e-6, biomassAsked))
                                        * foodMult * dust;
                    produce(stock, report, src, Resource.FOOD, foodProduced, bd.level * BuildingCatalog.FARM_FOOD * foodMult);
                    // Replanting: seed stock back from the harvest, plus what living soil grows. Scales
                    // with the biomass actually planted, so an idle farm regrows nothing.
                    double soil = yields == null ? 0.0 : yields.sample(Resource.BIOMASS, s.lat, s.lon);
                    double regrowPerLevel = BuildingCatalog.FARM_BIOMASS_RESEED + BuildingCatalog.FARM_SOIL_BIOMASS * soil * ground;
                    harvests.add(new FlowLine(src, Resource.BIOMASS,
                        bd.level * regrowPerLevel * biomassConsumed / Math.max(1e-6, bd.level * BuildingCatalog.FARM_BIOMASS),
                        bd.level * regrowPerLevel));
                    Limit limit = inputLimit(biomassAsked, biomassConsumed);
                    Resource limitRes = limit != null ? Resource.BIOMASS : null;
                    if (limit == null) limit = slowed;
                    if (limit == null && dust < 1.0) limit = Limit.DUST;
                    report.addOutcome(new BuildingOutcome(i, bd.type, bd.level, true, efficiency(report, i), limit, limitRes));
                }
                case REFINERY -> {
                    double mult = TechEffects.refineryMultiplier(w.tech);
                    double oreAsked = bd.level * BuildingCatalog.REFINERY_ORE * powerFactor;
                    double oreUsed = consume(stock, report, src, Resource.ORE, oreAsked,
                        bd.level * BuildingCatalog.REFINERY_ORE);
                    produce(stock, report, src, Resource.METAL, oreUsed * BuildingCatalog.REFINERY_METAL_PER_ORE * mult,
                        bd.level * BuildingCatalog.REFINERY_ORE * BuildingCatalog.REFINERY_METAL_PER_ORE * mult);
                    double iceAsked = bd.level * BuildingCatalog.REFINERY_ICE * powerFactor;
                    double iceUsed = consume(stock, report, src, Resource.ICE, iceAsked,
                        bd.level * BuildingCatalog.REFINERY_ICE);
                    produce(stock, report, src, Resource.WATER, iceUsed * BuildingCatalog.REFINERY_WATER_PER_ICE * mult,
                        bd.level * BuildingCatalog.REFINERY_ICE * BuildingCatalog.REFINERY_WATER_PER_ICE * mult);
                    // Two independent chains: name the input that got the smallest share.
                    double oreShare = oreAsked <= 0 ? 1.0 : oreUsed / oreAsked;
                    double iceShare = iceAsked <= 0 ? 1.0 : iceUsed / iceAsked;
                    Limit limit;
                    Resource limitRes;
                    if (oreUsed <= 1e-9 && iceUsed <= 1e-9 && (oreAsked > 0 || iceAsked > 0)) {
                        limit = Limit.NO_INPUT;
                        limitRes = oreShare <= iceShare ? Resource.ORE : Resource.ICE;
                    } else {
                        Resource worst = oreShare <= iceShare ? Resource.ORE : Resource.ICE;
                        limit = Math.min(oreShare, iceShare) < 0.99 ? Limit.SHORT_INPUT : null;
                        limitRes = limit != null ? worst : null;
                    }
                    if (limit == null) limit = slowed;
                    report.addOutcome(new BuildingOutcome(i, bd.type, bd.level, true, efficiency(report, i), limit, limitRes));
                }
                case FURNACE -> furnaces.add(i); // after every refinery has drawn its ore: it gets more metal from it (Plan 16)
                case FACTORY -> {
                    double metalAsked = bd.level * BuildingCatalog.FACTORY_METAL * powerFactor;
                    double siAsked = bd.level * BuildingCatalog.FACTORY_SILICATE * powerFactor;
                    // Take only what the scarcer input can match, so neither is wasted, and scale
                    // output by that share: a brownout cuts it once, not twice.
                    double metalSpare = Math.max(0.0, stock.getOrDefault(Resource.METAL, 0.0) - BuildingCatalog.FACTORY_LEAVES_METAL);
                    double metalShare = metalAsked <= 1e-12 ? 1.0 : Math.min(1.0, metalSpare / metalAsked);
                    double siShare = share(stock, Resource.SILICATE, siAsked);
                    double share = Math.min(metalShare, siShare);
                    consume(stock, report, src, Resource.METAL, metalAsked * share,
                        bd.level * BuildingCatalog.FACTORY_METAL);
                    consume(stock, report, src, Resource.SILICATE, siAsked * share,
                        bd.level * BuildingCatalog.FACTORY_SILICATE);
                    produce(stock, report, src, Resource.COMPONENTS,
                        bd.level * BuildingCatalog.FACTORY_COMPONENTS * powerFactor * share,
                        bd.level * BuildingCatalog.FACTORY_COMPONENTS);
                    Resource scarce = metalShare <= siShare ? Resource.METAL : Resource.SILICATE;
                    Limit limit = share <= 1e-9 ? Limit.NO_INPUT : share < 0.99 ? Limit.SHORT_INPUT : null;
                    Resource limitRes = limit != null ? scarce : null;
                    if (limit != null && scarce == Resource.METAL && stock.getOrDefault(Resource.METAL, 0.0) > 1e-9) limit = Limit.RESERVED;
                    if (limit == null) limit = slowed;
                    report.addOutcome(new BuildingOutcome(i, bd.type, bd.level, true, efficiency(report, i), limit, limitRes));
                }
                case FUEL_PLANT -> fuelPlants.add(i); // after every farm has planted (Plan 10 §4.3)
                case ELECTROLYZER -> electrolyzers.add(i); // after every refinery has drawn its ice (Plan 12 §3.2)
                case WATER_PUMP -> {
                    double up = bd.level * BuildingCatalog.PUMP_WATER;
                    produce(stock, report, src, Resource.WATER, up * powerFactor, up);
                    pumped += up * powerFactor;
                    report.addOutcome(new BuildingOutcome(i, bd.type, bd.level, true, efficiency(report, i), slowed, null));
                }
                case POWER_PLANT, HABITAT, SPACEPORT, RESEARCH_LAB, LANDING_PAD ->
                    // Their effects (power, cap, ships, research) aren't slowed by brownouts, only by missing hands.
                    report.addOutcome(new BuildingOutcome(i, bd.type, bd.level, true, staff, staff < 1 ? Limit.SHORT_STAFF : null, null));
            }
        }
        for (int i : furnaces) {
            Building bd = buildings.get(i);
            double powerFactor = dayPower * crews.get(i).share();
            Limit slowed = slowed(dayPower, crews.get(i).share());
            FlowSource src = new FlowSource.Building(i, bd.type, bd.level);
            double oreAsked = bd.level * BuildingCatalog.FURNACE_ORE * powerFactor;
            double oreUsed = consume(stock, report, src, Resource.ORE, oreAsked,
                bd.level * BuildingCatalog.FURNACE_ORE);
            produce(stock, report, src, Resource.METAL, oreUsed * BuildingCatalog.FURNACE_METAL_PER_ORE,
                bd.level * BuildingCatalog.FURNACE_ORE * BuildingCatalog.FURNACE_METAL_PER_ORE);
            Limit limit = inputLimit(oreAsked, oreUsed);
            Resource limitRes = limit != null ? Resource.ORE : null;
            if (limit == null) limit = slowed;
            report.addOutcome(new BuildingOutcome(i, bd.type, bd.level, true, efficiency(report, i), limit, limitRes));
        }
        for (int i : fuelPlants) {
            Building bd = buildings.get(i);
            double powerFactor = dayPower * crews.get(i).share();
            Limit slowed = slowed(dayPower, crews.get(i).share());
            FlowSource src = new FlowSource.Building(i, bd.type, bd.level);
            double asked = bd.level * BuildingCatalog.FUEL_PLANT_BIOMASS * powerFactor;
            double spare = Math.max(0.0, stock.getOrDefault(Resource.BIOMASS, 0.0) - plantingReserve(buildings));
            double used = consume(stock, report, src, Resource.BIOMASS, Math.min(asked, spare),
                bd.level * BuildingCatalog.FUEL_PLANT_BIOMASS);
            double perBiomass = BuildingCatalog.FUEL_PLANT_SYNFUEL / BuildingCatalog.FUEL_PLANT_BIOMASS;
            produce(stock, report, src, Resource.SYNFUEL, used * perBiomass, bd.level * BuildingCatalog.FUEL_PLANT_SYNFUEL);
            Limit limit = inputLimit(asked, used);
            if (limit != null && stock.getOrDefault(Resource.BIOMASS, 0.0) > 1e-9) limit = Limit.RESERVED;
            Resource limitRes = limit != null ? Resource.BIOMASS : null;
            if (limit == null) limit = slowed;
            report.addOutcome(new BuildingOutcome(i, bd.type, bd.level, true, efficiency(report, i), limit, limitRes));
        }
        for (int i : electrolyzers) {
            Building bd = buildings.get(i);
            double powerFactor = dayPower * crews.get(i).share();
            Limit slowed = slowed(dayPower, crews.get(i).share());
            FlowSource src = new FlowSource.Building(i, bd.type, bd.level);
            double asked = bd.level * BuildingCatalog.ELECTROLYZER_ICE * powerFactor;
            double used = consume(stock, report, src, Resource.ICE, asked, bd.level * BuildingCatalog.ELECTROLYZER_ICE);
            // Out of ice, it splits river water: never more than was pumped today, nor what people and farms need.
            double river = Math.min(asked - used, Math.min(pumped, stock.getOrDefault(Resource.WATER, 0.0) - waterReserve(w, s, buildings)));
            if (river > 1e-9) {
                used += consume(stock, report, src, Resource.WATER, river, asked - used);
                pumped -= river;
            }
            double perIce = BuildingCatalog.ELECTROLYZER_HYDROGEN / BuildingCatalog.ELECTROLYZER_ICE;
            produce(stock, report, src, Resource.HYDROGEN, used * perIce, bd.level * BuildingCatalog.ELECTROLYZER_HYDROGEN);
            Limit limit = inputLimit(asked, used);
            Resource limitRes = limit != null ? Resource.ICE : null;
            if (limit == null) limit = slowed;
            report.addOutcome(new BuildingOutcome(i, bd.type, bd.level, true, efficiency(report, i), limit, limitRes));
        }
        for (FlowLine h : harvests) produce(stock, report, h.source(), h.resource(), h.amount(), h.wanted());
        return report;
    }

    /**
     * BIOMASS a fuel plant must leave behind: {@link BuildingCatalog#FARM_RESERVE_DAYS} days of
     * planting for every farm here, damaged ones too, so a repaired farm can always replant.
     */
    public static double plantingReserve(List<Building> buildings) {
        int levels = 0;
        for (Building b : buildings) if (b.type == BuildingType.FARM) levels += b.level;
        return BuildingCatalog.FARM_RESERVE_DAYS * BuildingCatalog.FARM_BIOMASS * levels;
    }

    /** WATER electrolysis must leave behind: {@link BuildingCatalog#WATER_RESERVE_DAYS} days for people and farms. */
    static double waterReserve(World w, Site s, List<Building> buildings) {
        int levels = 0;
        for (Building b : buildings) if (b.type == BuildingType.FARM) levels += b.level;
        return BuildingCatalog.WATER_RESERVE_DAYS * (s.population * POP_WATER_PER_DAY
            + levels * BuildingCatalog.FARM_WATER * TechEffects.farmWaterDemandMultiplier(w.tech));
    }

    /** What holds back a building with this share of its power and its people, or null. */
    private static Limit slowed(double power, double staff) {
        if (staff >= 1.0 && power >= 1.0) return null;
        return staff < power ? Limit.SHORT_STAFF : Limit.BROWNOUT;
    }

    /** Fraction of {@code asked} the stock can cover, in [0, 1]; 1 when nothing is asked. */
    private static double share(Map<Resource, Double> stock, Resource r, double asked) {
        if (asked <= 1e-12) return 1.0;
        return Math.max(0.0, Math.min(1.0, stock.getOrDefault(r, 0.0) / asked));
    }

    private static Limit inputLimit(double asked, double got) {
        if (asked <= 1e-12) return null;
        if (got <= 1e-9) return Limit.NO_INPUT;
        if (got < 0.99 * asked) return Limit.SHORT_INPUT;
        return null;
    }

    /** Actual over wanted, summed over the building's non-energy outputs; 1 when it wanted none. */
    private static double efficiency(DayReport report, int index) {
        double got = 0, wanted = 0;
        for (FlowLine l : report.linesOf(index)) {
            if (l.resource() == Resource.ENERGY || l.wanted() <= 0) continue;
            got += l.amount();
            wanted += l.wanted();
        }
        return wanted <= 1e-12 ? 1.0 : Math.max(0.0, Math.min(1.0, got / wanted));
    }

    private static double consume(Map<Resource, Double> stock, DayReport report, FlowSource src,
                                  Resource r, double amount, double wanted) {
        double have = stock.getOrDefault(r, 0.0);
        double taken = Math.min(have, amount);
        stock.put(r, have - taken);
        report.add(new FlowLine(src, r, -taken, -wanted));
        return taken;
    }

    private static void produce(Map<Resource, Double> stock, DayReport report, FlowSource src,
                                Resource r, double amount, double wanted) {
        stock.merge(r, amount, Double::sum);
        report.add(new FlowLine(src, r, amount, wanted));
    }
}
