package spacecolony.sim.economy;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import spacecolony.sim.Body;
import spacecolony.sim.BuildCost;
import spacecolony.sim.Building;
import spacecolony.sim.BuildingCatalog;
import spacecolony.sim.BuildingSpec;
import spacecolony.sim.BuildingType;
import spacecolony.sim.Construction;
import spacecolony.sim.Placement;
import spacecolony.sim.PopCapBreakdown;
import spacecolony.sim.Resource;
import spacecolony.sim.ShipYards;
import spacecolony.sim.Site;
import spacecolony.sim.Workforce;
import spacecolony.sim.World;

/**
 * What adding one L1 building of {@code type} to a colony would do once it's finished, or what
 * raising one of its buildings a level would do: the colony's day with and without it, from
 * today's stock, plus plain-language facts and warnings, what it costs and, when it can't be
 * ordered now, why ({@code blocker}). Never touches the world.
 */
public record BuildForecast(BuildingType type, DayReport before, DayReport after,
                            List<String> facts, List<String> warnings, BuildCost cost, String blocker) {

    public static BuildForecast of(World w, Site s, BuildingType type) {
        // Same Building objects, so today's disabled buildings stay disabled; the new one
        // goes at the end, where BuildBuildingCommand puts it.
        List<Building> plus = new ArrayList<>(s.buildings);
        plus.add(new Building(type, 1));
        return forecast(w, s, type, plus, plus.size() - 1, false,
            Construction.buildCost(type), Construction.whyNotBuild(w, s, type));
    }

    /** What upgrading building {@code buildingId} one level would do once the upgrade finishes. */
    public static BuildForecast ofUpgrade(World w, Site s, int buildingId) {
        Building target = s.findBuilding(buildingId);
        if (target == null) throw new IllegalArgumentException("No building " + buildingId + " at " + s.id);
        List<Building> plus = new ArrayList<>(s.buildings);
        int i = plus.indexOf(target);
        Building next = new Building(target.type, target.level + 1);
        next.enabled = target.enabled;
        next.offlineDays = target.offlineDays;
        next.priority = target.priority;
        if (target.isPlaced()) next.put(new Placement.Spot(target.x, target.z, target.turn));
        plus.set(i, next);
        return forecast(w, s, target.type, plus, i, true,
            Construction.upgradeCost(target.type, target.level + 1), Construction.whyNotUpgrade(w, s, target));
    }

    private static BuildForecast forecast(World w, Site s, BuildingType type, List<Building> plus, int index,
                                          boolean upgrade, BuildCost cost, String blocker) {
        Body b = w.findBody(s.bodyId);
        DayReport before = SiteEconomy.run(w, b, s, s.buildings, new EnumMap<>(s.stockpile));
        DayReport after = SiteEconomy.run(w, b, s, plus, new EnumMap<>(s.stockpile));
        BuildingOutcome added = after.outcome(index);
        return new BuildForecast(type, before, after,
            facts(w, s, type, upgrade, plus, index, before, after), warnings(w, s, type, before, after, added), cost, blocker);
    }

    /** The next day at this colony as it stands; shown when {@code Site.lastDay} is null. */
    public static DayReport estimate(World w, Site s) {
        DayReport d = SiteEconomy.run(w, w.findBody(s.bodyId), s, s.buildings, new EnumMap<>(s.stockpile));
        d.estimate = true;
        return d;
    }

    /** Change in {@code r}'s net per day. */
    public double delta(Resource r) {
        return after.net(r) - before.net(r);
    }

    private static List<String> facts(World w, Site s, BuildingType type, boolean upgrade, List<Building> plus, int index,
                                      DayReport before, DayReport after) {
        List<String> out = new ArrayList<>();
        switch (type) {
            case HABITAT -> {
                PopCapBreakdown cap = PopCapBreakdown.of(s, w.tech);
                int next = (int) Math.round((cap.siteBase() + cap.habitatBoost() + BuildingCatalog.HABITAT_CAP)
                                            * cap.techMultiplier());
                out.add("Population cap " + cap.cap() + " → " + next);
            }
            case RESEARCH_LAB -> {
                double now = researchPerDay(w), here = Workforce.researchPerDay(w.tech, s.population, s.buildings);
                out.add(String.format("Research %.1f → %.1f points a day", now,
                    now - here + Workforce.researchPerDay(w.tech, s.population, plus)));
            }
            case SPACEPORT -> {
                int level = plus.get(index).level;
                out.add(level == 1 ? "Stage 1 of 3: the launch pad."
                    : level == 2 ? "Stage 2 of 3: the gantry and tower."
                    : level == Construction.SPACEPORT_READY ? "Stage 3 of 3: ready to launch and to build ships."
                    : "Builds ships " + ShipYards.speed(level) + " times as fast as a new spaceport.");
            }
            case POWER_PLANT -> out.add(String.format("Power %.1f → %.1f made (%.1f used)",
                before.powerMade, after.powerMade, after.powerUsed));
            default -> {}
        }
        int jobs = Workforce.jobs(type, plus.get(index).level) - (upgrade ? Workforce.jobs(type, plus.get(index).level - 1) : 0);
        if (jobs > 0) out.add("Wants " + jobs + (upgrade ? " more" : "") + " workers; "
            + Math.max(0, s.population - before.jobs) + " people here have no job");
        return out;
    }

    private static List<String> warnings(World w, Site s, BuildingType type, DayReport before, DayReport after,
                                         BuildingOutcome added) {
        List<String> out = new ArrayList<>();
        BuildingSpec spec = BuildingCatalog.get(type);
        // Ground.
        if (added.limit() == Limit.NO_YIELD) {
            out.add("No " + added.limitResource() + " in the ground here, so it would dig almost nothing.");
        } else if (added.limit() == Limit.LOW_YIELD) {
            Body b = w.findBody(s.bodyId);
            double y = b.resourceYields == null ? 0.0 : b.resourceYields.sample(added.limitResource(), s.lat, s.lon);
            out.add(String.format("Poor %s here: %.0f%% of a rich site.", added.limitResource(), y * 100));
        }
        // Inputs.
        List<Resource> warned = new ArrayList<>();
        for (BuildingSpec.Rate rate : spec.rates()) {
            if (rate.kind() != BuildingSpec.Rate.Kind.INPUT) continue;
            Resource r = rate.resource();
            double stock = s.stockpile.getOrDefault(r, 0.0);
            double net = after.net(r);
            boolean madeHere = makes(before, r);
            if (stock <= 1e-6 && !madeHere) {
                out.add("Needs " + r + ". There's none here and nothing here makes it.");
                warned.add(r);
            } else if (net < -Outlook.STEADY) {
                String days = switch (Outlook.of(stock, s.stockpileCap.getOrDefault(r, 1000.0), net)) {
                    case Outlook.EmptyIn e -> "lasts about " + e.days() + " days";
                    default -> "runs out soon";
                };
                out.add("Needs " + r + ". " + (madeHere ? "This colony uses more than it makes; " : "Nothing here makes it; ")
                    + String.format("the %.0f in stock %s.", stock, days));
                warned.add(r);
            }
        }
        // Tech.
        if (added.limit() == Limit.NEEDS_TECH)
            out.add("Research Atmospheric Mining to pull fuel from this atmosphere.");
        // Hands.
        if (after.jobs > s.population && after.jobs > before.jobs)
            out.add("Short of workers: " + after.jobs + " jobs for " + s.population + " people, so some buildings slow down.");
        // Power.
        if (after.powerFactor < 1.0 - 1e-9) {
            if (after.powerMade <= 1e-9) {
                out.add("There is no power here yet: it stands idle until a power plant runs.");
            } else if (before.powerFactor < 1.0 - 1e-9) {
                out.add(String.format("Makes the brownout worse: %.0f%% → %.0f%%.",
                    before.powerFactor * 100, after.powerFactor * 100));
            } else {
                out.add(String.format("Power short: %.1f made, %.1f needed. Farms, mines, refineries and factories here run at %.0f%%.",
                    after.powerMade, after.powerUsed, after.powerFactor * 100));
            }
        }
        // Knock-on: resources that go from steady or growing to shrinking.
        for (Resource r : Resource.values()) {
            if (!r.isStockpileable() || warned.contains(r)) continue;
            double was = before.net(r), now = after.net(r);
            if (was >= -Outlook.STEADY && now < -Outlook.STEADY)
                out.add(String.format("%s goes from %+.1f to %+.1f a day.", r, was, now));
        }
        return out;
    }

    /** True when a building here produced {@code r} (shipping doesn't count). */
    private static boolean makes(DayReport d, Resource r) {
        for (FlowLine l : d.lines())
            if (l.resource() == r && l.source() instanceof FlowSource.Building && l.amount() > 1e-9) return true;
        return false;
    }

    /** Same sum as ResearchPhase.pointsPerTick (sim.economy can't import sim.phases). */
    private static double researchPerDay(World w) {
        double points = 0;
        for (Body b : w.bodies) for (Site s : b.sites) points += Workforce.researchPerDay(w.tech, s.population, s.buildings);
        return points;
    }
}
