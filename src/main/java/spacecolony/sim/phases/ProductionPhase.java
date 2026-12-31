package spacecolony.sim.phases;

import spacecolony.sim.Body;
import spacecolony.sim.Building;
import spacecolony.sim.BuildingCatalog;
import spacecolony.sim.Event;
import spacecolony.sim.EventKind;
import spacecolony.sim.EventSeverity;
import spacecolony.sim.PopCapBreakdown;
import spacecolony.sim.Resource;
import spacecolony.sim.Ship;
import spacecolony.sim.ShipState;
import spacecolony.sim.ShipYards;
import spacecolony.sim.Site;
import spacecolony.sim.TechEffects;
import spacecolony.sim.TechState;
import spacecolony.sim.World;
import spacecolony.sim.economy.DayReport;
import spacecolony.sim.economy.FlowLine;
import spacecolony.sim.economy.FlowSource;
import spacecolony.sim.economy.Outlook;
import spacecolony.sim.economy.SiteEconomy;

public final class ProductionPhase {
    private ProductionPhase() {}

    public static void run(World w) {
        for (Body b : w.bodies) {
            for (Site s : b.sites) {
                // 0. Population cap from HABITATs + colony-management techs (spec 5.1).
                recomputeCap(s, w.tech);

                // 1-5. Power, eating and building production (SiteEconomy), itemised.
                DayReport day = SiteEconomy.run(w, b, s, s.buildings, s.stockpile);
                for (Resource r : Resource.values())
                    s.productionRateCache.put(r, r.isStockpileable() ? day.productionNet(r) : 0.0);

                // 6. Stockpile clipping.
                for (Resource r : Resource.values()) {
                    if (!r.isStockpileable()) continue;
                    double cap = s.stockpileCap.getOrDefault(r, 1000.0);
                    double cur = s.stockpile.getOrDefault(r, 0.0);
                    if (cur > cap) {
                        s.stockpile.put(r, cap);
                        day.add(new FlowLine(new FlowSource.StorageFull(), r, cap - cur, 0.0));
                    }
                    if (cur < 0) s.stockpile.put(r, 0.0);
                }
                s.lastDay = day;

                // 6b. Supply warnings (Plan 12 §4.2), for the people who ate today.
                warnSupply(w, b, s, day);

                // 7. Morale & population updates.
                updateMorale(s, w.tech);
                updatePopulation(s);

                // 8. Event outages count down (Plan 11): solar-flare offline days and impact dust.
                for (Building bd : s.buildings) if (bd.offlineDays > 0) bd.offlineDays--;
                if (s.dustDays > 0 && --s.dustDays == 0) s.dustFactor = 1.0;

                // 9. Construction: a day off every build and upgrade under way (damage pauses it).
                advanceConstruction(w, b, s);
                advanceShipBuilds(w, b, s);
            }
        }
    }

    /** Days left at or under which a falling FOOD or WATER stock raises a supply warning. */
    public static final int WARN_DAYS = 10;
    /** Days left above which a warned stock may warn again. */
    public static final int REARM_DAYS = 20;

    private static void warnSupply(World w, Body b, Site s, DayReport day) {
        for (Resource r : new Resource[] {Resource.FOOD, Resource.WATER}) {
            if (s.population <= 0) { s.supplyWarned.remove(r); continue; }
            Outlook o = Outlook.of(s.stockpile.getOrDefault(r, 0.0), s.stockpileCap.getOrDefault(r, 1000.0), day.net(r));
            boolean low = o instanceof Outlook.Empty || (o instanceof Outlook.EmptyIn e && e.days() <= WARN_DAYS);
            if (low && s.supplyWarned.add(r)) {
                String msg = o instanceof Outlook.EmptyIn e
                    ? s.name + " runs out of " + r + " in " + e.days() + (e.days() == 1 ? " day" : " days")
                    : s.name + " is out of " + r;
                w.emit(new Event(w.tick, EventSeverity.WARNING, EventKind.SUPPLY_WARNING, msg, b.id, s.id, null));
            } else if (!low && !(o instanceof Outlook.EmptyIn e && e.days() <= REARM_DAYS)) {
                s.supplyWarned.remove(r);
            }
        }
    }

    private static void advanceConstruction(World w, Body b, Site s) {
        for (Building bd : s.buildings) {
            if (!bd.enabled || bd.daysLeft <= 0) continue;
            if (--bd.daysLeft > 0) continue;
            bd.level++;
            String name = BuildingCatalog.displayName(bd.type);
            w.goals.bump(bd.level == 1 ? spacecolony.sim.GoalState.BUILDINGS : spacecolony.sim.GoalState.UPGRADES);
            String msg = bd.level == 1 ? name + " finished at " + s.name
                                       : name + " upgraded to L" + bd.level + " at " + s.name;
            w.emit(new Event(w.tick, EventSeverity.INFO, EventKind.BUILDING_COMPLETED, msg, b.id, s.id, null));
        }
    }

    /** A day's work on every ship under construction at {@code s}: its spaceport's speed (damage or half a crew pauses it). */
    private static void advanceShipBuilds(World w, Body b, Site s) {
        for (Ship ship : w.ships) {
            if (ship.state != ShipState.BUILDING || !s.id.equals(ship.currentSiteId)) continue;
            Building yard = s.findBuilding(ship.yardBuildingId);
            if (yard == null || !ShipYards.canBuild(yard) || !ShipYards.crewed(s, yard)) continue;
            ship.buildDaysLeft -= ShipYards.speed(yard.level);
            if (ship.buildDaysLeft > 0) continue;
            ship.buildDaysLeft = 0;
            ship.yardBuildingId = 0;
            ship.state = ShipState.IDLE;
            w.goals.bump(spacecolony.sim.GoalState.SHIPS_BUILT);
            w.emit(new Event(w.tick, EventSeverity.INFO, EventKind.SHIP_COMPLETED,
                ship.name + " is ready at " + s.name, b.id, s.id, ship.id));
        }
    }

    /** Cap formula lives in {@link PopCapBreakdown} so the detail panel shows the same numbers. */
    private static void recomputeCap(Site s, TechState tech) {
        s.populationCap = PopCapBreakdown.of(s, tech).cap();
    }

    private static void updateMorale(Site s, TechState tech) {
        boolean shortFood = s.stockpile.getOrDefault(Resource.FOOD, 0.0) < 1e-6;
        boolean shortWater = s.stockpile.getOrDefault(Resource.WATER, 0.0) < 1e-6;
        double ceiling = TechEffects.moraleCeiling(tech);
        if (shortFood || shortWater) s.morale = Math.max(0.0, s.morale - 0.05);
        else s.morale = Math.min(ceiling, s.morale + 0.005);
    }

    private static void updatePopulation(Site s) {
        if (s.morale > 0.7 && s.population < s.populationCap) {
            s.population = Math.min(s.populationCap, s.population + Math.max(1, s.population / 200));
        } else if (s.morale < 0.3) {
            s.population = Math.max(0, s.population - Math.max(1, s.population / 100));
        }
    }
}
