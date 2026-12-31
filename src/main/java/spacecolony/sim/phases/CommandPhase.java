package spacecolony.sim.phases;

import java.util.Deque;
import java.util.List;
import java.util.Map;
import spacecolony.sim.Body;
import spacecolony.sim.Building;
import spacecolony.sim.BuildCost;
import spacecolony.sim.BuildingType;
import spacecolony.sim.Construction;
import spacecolony.sim.GoalState;
import spacecolony.sim.Event;
import spacecolony.sim.EventKind;
import spacecolony.sim.EventSeverity;
import spacecolony.sim.Fuels;
import spacecolony.sim.Resource;
import spacecolony.sim.Road;
import spacecolony.sim.Route;
import spacecolony.sim.Ship;
import spacecolony.sim.ShipClass;
import spacecolony.sim.ShipState;
import spacecolony.sim.ShipYards;
import spacecolony.sim.BuildingCatalog;
import spacecolony.sim.Placement;
import spacecolony.sim.Site;
import spacecolony.sim.Tech;
import spacecolony.sim.TechAvailability;
import spacecolony.sim.TechCatalog;
import spacecolony.sim.Transit;
import spacecolony.sim.World;
import spacecolony.sim.commands.BuildBuildingCommand;
import spacecolony.sim.commands.BuildShipCommand;
import spacecolony.sim.commands.BuildSiteCommand;
import spacecolony.sim.commands.CancelConstructionCommand;
import spacecolony.sim.commands.Command;
import spacecolony.sim.commands.DemolishBuildingCommand;
import spacecolony.sim.commands.DispatchShipCommand;
import spacecolony.sim.commands.LaunchCommand;
import spacecolony.sim.commands.QueueResearchCommand;
import spacecolony.sim.commands.RepairBuildingCommand;
import spacecolony.sim.commands.RetireShipCommand;
import spacecolony.sim.commands.ResumeRouteCommand;
import spacecolony.sim.commands.SetPriorityCommand;
import spacecolony.sim.commands.SetRouteCommand;
import spacecolony.sim.commands.StopRouteCommand;
import spacecolony.sim.commands.SetRandomEventsCommand;
import spacecolony.sim.commands.UpgradeBuildingCommand;

public final class CommandPhase {
    private CommandPhase() {}

    /** People who arrive with a new colony (Plan 16): with nobody there, nothing would run. */
    public static final int SETTLERS = 20;

    public static void drain(World w, Deque<Command> queue) {
        while (!queue.isEmpty()) {
            Command c = queue.removeFirst();
            try {
                apply(w, c);
            } catch (CommandRejectedException ex) {
                w.emit(new Event(w.tick, EventSeverity.WARNING, EventKind.COMMAND_REJECTED,
                    ex.getMessage(), null, null, null));
            }
        }
    }

    /**
     * Switch over the sealed Command hierarchy gives compile-time exhaustiveness:
     * adding a new permitee causes a compile error here until handled.
     */
    private static void apply(World w, Command c) {
        switch (c) {
            case BuildBuildingCommand bb -> applyBuildBuilding(w, bb);
            case BuildShipCommand bs     -> applyBuildShip(w, bs);
            case RetireShipCommand rs    -> applyRetireShip(w, rs);
            case QueueResearchCommand qr -> applyQueueResearch(w, qr);
            case BuildSiteCommand bsc    -> applyBuildSite(w, bsc);
            case DispatchShipCommand ds  -> applyDispatchShip(w, ds);
            case SetRandomEventsCommand re -> w.randomEventsEnabled = re.enabled();
            case UpgradeBuildingCommand ub -> applyUpgrade(w, ub);
            case RepairBuildingCommand rb -> applyRepair(w, rb);
            case CancelConstructionCommand cc -> applyCancel(w, cc);
            case DemolishBuildingCommand db -> applyDemolish(w, db);
            case SetRouteCommand sr -> applySetRoute(w, sr);
            case StopRouteCommand st -> applyStopRoute(w, st);
            case ResumeRouteCommand rr -> applyResumeRoute(w, rr);
            case LaunchCommand lc -> applyLaunch(w);
            case SetPriorityCommand sp -> building(site(w, sp.siteId()), sp.buildingId()).priority = sp.priority();
        }
    }

    private static void applyBuildBuilding(World w, BuildBuildingCommand bb) {
        Site s = w.findSite(bb.siteId());
        if (s == null) throw new CommandRejectedException("No such site: " + bb.siteId());
        String why = Construction.whyNotBuild(w, s, bb.type());
        if (why != null) throw new CommandRejectedException(why);
        Placement.Spot spot;
        if (bb.hasSpot()) {
            why = Placement.whyNot(w, s, bb.type(), bb.x(), bb.z(), bb.turn());
            if (why != null) throw new CommandRejectedException(why);
            spot = new Placement.Spot(bb.x(), bb.z(), bb.turn() & 3);
        } else {
            spot = Placement.bestSpot(w, s, bb.type());
            if (spot == null) throw new CommandRejectedException("No room left at " + s.name + " for a "
                + BuildingCatalog.displayName(bb.type()).toLowerCase(java.util.Locale.ROOT));
        }
        BuildCost cost = Construction.buildCost(bb.type());
        pay(s, cost);
        Building b = new Building(bb.type(), 0);
        b.put(spot);
        b.daysLeft = cost.days();
        s.addBuilding(b);
    }

    private static void applyUpgrade(World w, UpgradeBuildingCommand c) {
        Site s = site(w, c.siteId());
        Building b = building(s, c.buildingId());
        String why = Construction.whyNotUpgrade(w, s, b);
        if (why != null) throw new CommandRejectedException(why);
        BuildCost cost = Construction.upgradeCost(b.type, b.level + 1);
        pay(s, cost);
        b.daysLeft = cost.days();
    }

    private static void applyRepair(World w, RepairBuildingCommand c) {
        Site s = site(w, c.siteId());
        Building b = building(s, c.buildingId());
        String why = Construction.whyNotRepair(s, b);
        if (why != null) throw new CommandRejectedException(why);
        pay(s, Construction.repairCost(b.type));
        b.repair();
    }

    private static void applyCancel(World w, CancelConstructionCommand c) {
        Site s = site(w, c.siteId());
        Building b = building(s, c.buildingId());
        String why = Construction.whyNotCancel(b);
        if (why != null) throw new CommandRejectedException(why);
        refund(s, Construction.cancelRefund(b));
        if (b.level == 0) s.buildings.remove(b);
        else b.daysLeft = 0;
    }

    private static void applyDemolish(World w, DemolishBuildingCommand c) {
        Site s = site(w, c.siteId());
        Building b = building(s, c.buildingId());
        String why = Construction.whyNotDemolish(w, s, b);
        if (why != null) throw new CommandRejectedException(why);
        refund(s, Construction.demolishRefund(b));
        s.buildings.remove(b);
    }

    /** The first rocket: burns its fuel, and opens the solar system (Plan 16 §6.4). */
    private static void applyLaunch(World w) {
        String why = Road.whyNotLaunch(w);
        if (why != null) throw new CommandRejectedException(why);
        Site hub = w.findSite(Road.HUB);
        Fuels.burn(hub.stockpile, Road.LAUNCH_FUEL);
        w.goals.bump(GoalState.LAUNCHES);
        w.emit(new Event(w.tick, EventSeverity.INFO, EventKind.LAUNCH,
            "Liftoff! " + hub.name + "'s first rocket carries a satellite to orbit", hub.bodyId, hub.id, null));
        RoadPhase.finish(w, hub);
    }

    private static Site site(World w, String siteId) {
        Site s = w.findSite(siteId);
        if (s == null) throw new CommandRejectedException("No such site: " + siteId);
        return s;
    }

    private static Building building(Site s, int id) {
        Building b = s.findBuilding(id);
        if (b == null) throw new CommandRejectedException("No such building at " + s.name + ": " + id);
        return b;
    }

    private static void pay(Site s, BuildCost cost) {
        for (var e : cost.resources().entrySet())
            s.stockpile.put(e.getKey(), Math.max(0.0, s.stockpile.getOrDefault(e.getKey(), 0.0) - e.getValue()));
    }

    /** Adds each amount up to the stockpile's free room; the rest is lost (Plan 8 §3.6). */
    private static void refund(Site s, Map<Resource, Double> amounts) {
        for (var e : amounts.entrySet()) {
            Resource r = e.getKey();
            double have = s.stockpile.getOrDefault(r, 0.0);
            double room = Math.max(0.0, s.stockpileCap.getOrDefault(r, 1000.0) - have);
            s.stockpile.put(r, have + Math.min(e.getValue(), room));
        }
    }

    private static void applyBuildShip(World w, BuildShipCommand bs) {
        Site s = w.findSite(bs.shipyardSiteId());
        if (s == null) throw new CommandRejectedException("No such site: " + bs.shipyardSiteId());
        if (w.findShip(bs.shipId()) != null) throw new CommandRejectedException("Ship id taken: " + bs.shipId());
        String why = ShipYards.whyNotBuild(w, s, bs.shipClass());
        if (why != null) throw new CommandRejectedException(why);
        Building yard = ShipYards.freeYard(w, s);
        pay(s, bs.shipClass().cost());
        Ship ship = new Ship(bs.shipId(), bs.name(), bs.shipClass(), bs.shipyardSiteId());
        ship.state = ShipState.BUILDING;
        ship.buildDaysLeft = bs.shipClass().buildDays();
        ship.yardBuildingId = yard.id;
        w.ships.add(ship);
    }

    private static void applyRetireShip(World w, RetireShipCommand rs) {
        Ship s = w.findShip(rs.shipId());
        if (s == null) throw new CommandRejectedException("No such ship: " + rs.shipId());
        if (s.state == ShipState.IN_TRANSIT) throw new CommandRejectedException("Cannot retire ship in transit");
        if (s.route != null) throw new CommandRejectedException(s.name + " runs a supply route; stop it first");
        if (s.state == ShipState.BUILDING) {
            // Cancelling a build refunds what it cost (Plan 10 §3.5).
            Site yardSite = w.findSite(s.currentSiteId);
            if (yardSite != null) refund(yardSite, s.shipClass.cost().resources());
            w.ships.remove(s);
            return;
        }
        // A LOADING or UNLOADING ship is docked with cargo aboard; hand it to the site it's
        // docked at rather than scrapping it with the hull.
        Site dock = w.findSite(s.currentSiteId);
        if (dock != null) {
            // As far as storage allows; what doesn't fit is lost and said so (Plan 12 §3.4).
            java.util.Map<Resource, Double> lost = new java.util.EnumMap<>(Resource.class);
            for (var entry : s.cargo.entrySet()) {
                double v = entry.getValue();
                if (v > 0) {
                    double over = v - dock.accept(entry.getKey(), v);
                    if (over > 1e-9) lost.merge(entry.getKey(), over, Double::sum);
                }
            }
            // Its tank drains back into the dock's fuel stocks too.
            drainTank(s, dock, lost);
            if (!lost.isEmpty()) {
                w.emit(new Event(w.tick, EventSeverity.WARNING, EventKind.CARGO_LOST,
                    "Retired " + s.name + " at " + dock.name + "; " + TransitPhase.amounts(lost)
                        + " lost (storage full)", dock.bodyId, dock.id, null));
            }
        }
        w.ships.remove(s);
    }

    private static void applyQueueResearch(World w, QueueResearchCommand qr) {
        Tech t = TechCatalog.get(qr.techId());
        if (t == null) throw new CommandRejectedException("Unknown tech: " + qr.techId());
        if (w.tech.researched.contains(qr.techId())) throw new CommandRejectedException("Already researched: " + qr.techId());
        List<String> missing = TechAvailability.missingPrereqs(w.tech, t);
        if (!missing.isEmpty()) {
            List<String> names = missing.stream().map(id -> TechCatalog.get(id).name()).toList();
            throw new CommandRejectedException("Missing prerequisites for " + t.name() + ": " + String.join(", ", names));
        }
        // Preserve any accumulated points from goal rewards or a previously queued tech
        // (a player switching research mid-stream gets to carry their progress forward).
        w.tech.activeId = qr.techId();
    }

    private static void applyBuildSite(World w, BuildSiteCommand bsc) {
        // Validate everything before mutating, so a half-built site never lingers on a body.
        Body body = w.findBody(bsc.bodyId());
        if (body == null) throw new CommandRejectedException("No such body: " + bsc.bodyId());
        Ship colonizer = w.findShip(bsc.colonizerShipId());
        if (colonizer == null || colonizer.shipClass != ShipClass.COLONIZER)
            throw new CommandRejectedException("Need a COLONIZER ship at the body");
        if (!body.id.equals(currentBodyOf(w, colonizer)))
            throw new CommandRejectedException("Colonizer not at target body");
        if (w.findSite(bsc.siteId()) != null)
            throw new CommandRejectedException("Site id taken: " + bsc.siteId());
        Site s = new Site(bsc.siteId(), bsc.name(), bsc.bodyId(), bsc.lat(), bsc.lon(), 100);
        s.population = SETTLERS;
        Placement.place(w, s, BuildingType.HABITAT);
        Placement.place(w, s, BuildingType.LANDING_PAD);
        body.sites.add(s);
        w.survey(body.id, bsc.name());
        // The colonizer's cargo becomes the new colony's starting stock.
        for (var e : colonizer.cargo.entrySet()) {
            if (e.getValue() > 1e-9) s.stockpile.merge(e.getKey(), e.getValue(), Double::sum);
        }
        // So does whatever fuel is left in its tank.
        drainTank(colonizer, s);
        w.ships.remove(colonizer); // colonizer is consumed
    }

    private static void applyDispatchShip(World w, DispatchShipCommand ds) {
        Ship s = w.findShip(ds.shipId());
        if (s == null) throw new CommandRejectedException("No such ship: " + ds.shipId());
        if (s.orbitingBodyId != null && s.shipClass != ShipClass.EXPLORER) {
            Body at = w.findBody(s.orbitingBodyId);
            throw new CommandRejectedException("Ship is orbiting " + (at != null ? at.name : s.orbitingBodyId)
                + "; found a colony or retire it");
        }
        if (s.state == ShipState.BUILDING)
            throw new CommandRejectedException(s.name + " is still being built: " + ShipYards.daysLeftText(w, s));
        if (s.route != null) throw new CommandRejectedException(s.name + " runs a supply route; stop it first");
        if (s.state != ShipState.IDLE) throw new CommandRejectedException("Ship not idle: " + ds.shipId());
        String destBodyId;
        if (ds.destSiteId() != null) {
            Site destSite = w.findSite(ds.destSiteId());
            if (destSite == null) throw new CommandRejectedException("No such dest: " + ds.destSiteId());
            destBodyId = destSite.bodyId;
        } else {
            if (w.findBody(ds.destBodyId()) == null)
                throw new CommandRejectedException("No such body: " + ds.destBodyId());
            if (s.shipClass != ShipClass.COLONIZER && s.shipClass != ShipClass.EXPLORER)
                throw new CommandRejectedException("Only colonizers and explorers can travel to a body without a site");
            destBodyId = ds.destBodyId();
        }
        String overflow = cargoOverflow(s, ds.manifest());
        if (overflow != null) throw new CommandRejectedException(overflow);
        if (s.orbitingBodyId != null) {
            // An explorer in orbit has nowhere to load; it leaves now on its own tank.
            String why = TransitPhase.departFromOrbit(w, s, ds.destSiteId(), ds.destBodyId());
            if (why != null) throw new CommandRejectedException(why);
            return;
        }
        // Spec §3.7: reject up front if the ship clearly can't afford the trip. The
        // departure-time check still runs later, but this saves N ticks of LOADING.
        String shortfall = fuelShortfall(w, s, destBodyId, ds.manifest());
        if (shortfall != null) throw new CommandRejectedException(shortfall);
        // Move into LOADING; transit math runs in loadingAndUnloading() when manifest is filled.
        // Stash dest + manifest on Transit with PENDING_ARRIVAL_TICK; loadingAndUnloading()
        // recomputes the real arrival tick at departure.
        s.state = ShipState.LOADING;
        s.transit = new Transit(s.currentSiteId, ds.destSiteId(), ds.destBodyId(), w.tick,
                                Transit.PENDING_ARRIVAL_TICK, Transit.snapshot(ds.manifest()));
    }

    // ===== Supply routes (Plan 12 §5) =====

    private static void applySetRoute(World w, SetRouteCommand sr) {
        Ship s = w.findShip(sr.shipId());
        if (s == null) throw new CommandRejectedException("No such ship: " + sr.shipId());
        String why = whyNotRoute(w, s, sr.awaySiteId(), sr.outbound(), sr.inbound());
        if (why != null) throw new CommandRejectedException(why);
        s.route = new Route(s.currentSiteId, sr.awaySiteId(), sr.outbound(), sr.inbound(),
            sr.leave() == null ? Route.LeaveRule.WHEN_FULL : sr.leave());
        s.routeLeg = Route.Leg.OUTBOUND;
        s.routeHalt = null;
        s.tripsCompleted = 0;
        TransitPhase.startLoading(w, s);
    }

    /**
     * Why {@code s} can't start a route to {@code awaySiteId} with these manifests, or null if it
     * can. The dispatch dialog asks too, so the player sees the problem before confirming.
     */
    public static String whyNotRoute(World w, Ship s, String awaySiteId,
                                     java.util.Map<Resource, Double> outbound, java.util.Map<Resource, Double> inbound) {
        if (s.shipClass != ShipClass.HAULER && s.shipClass != ShipClass.TANKER)
            return "Only haulers and tankers can run supply routes";
        if (s.route != null) return s.name + " already runs a route; stop it first";
        if (s.state != ShipState.IDLE || s.currentSiteId == null || s.orbitingBodyId != null)
            return s.name + " must be docked and idle at a colony to start a route";
        Site home = w.findSite(s.currentSiteId);
        Site away = awaySiteId == null ? null : w.findSite(awaySiteId);
        if (home == null) return s.name + " must be docked and idle at a colony to start a route";
        if (away == null) return "A route's far end must be a colony";
        if (away.id.equals(home.id)) return "Pick another colony for the far end of the route";
        String over = cargoOverflow(s, outbound == null ? java.util.Map.of() : outbound);
        if (over != null) return over;
        over = cargoOverflow(s, inbound == null ? java.util.Map.of() : inbound);
        if (over != null) return over.replace("Manifest", "Return manifest");
        return roundTripShortfall(w, s, home, away, outbound, inbound);
    }

    /** Fuel value of a round trip from home to away and back, estimated for a ship leaving now. */
    public static double roundTripEstimate(World w, ShipClass c, Site home, Site away,
                                           java.util.Map<Resource, Double> outbound, java.util.Map<Resource, Double> inbound) {
        double out = TransitPhase.estimateFuelBodies(w, c, mass(outbound), home.bodyId, away.bodyId, w.tick);
        long there = TransitPhase.estimateArrival(w, c, home.bodyId, away.bodyId, w.tick);
        double back = TransitPhase.estimateFuelBodies(w, c, mass(inbound), away.bodyId, home.bodyId, there);
        return out + back;
    }

    /**
     * Days a round trip takes for a ship leaving now: both flights, and loading and unloading
     * each way.
     */
    public static long roundTripDays(World w, ShipClass c, Site home, Site away,
                                     java.util.Map<Resource, Double> outbound, java.util.Map<Resource, Double> inbound) {
        long there = TransitPhase.estimateArrival(w, c, home.bodyId, away.bodyId, w.tick);
        long turn = there + TransitPhase.loadDays(outbound) + TransitPhase.loadDays(inbound);
        long back = TransitPhase.estimateArrival(w, c, away.bodyId, home.bodyId, turn);
        return back - w.tick + TransitPhase.loadDays(outbound) + TransitPhase.loadDays(inbound);
    }

    /**
     * Why {@code s} at its route's home can't switch to these loads and far colony, or null.
     * Asked before an edit stops the old route, so a refused edit never costs the player the route.
     */
    public static String whyNotEditRoute(World w, Ship s, String awaySiteId,
                                         java.util.Map<Resource, Double> outbound, java.util.Map<Resource, Double> inbound) {
        Site home = w.findSite(s.route.homeSiteId());
        Site away = awaySiteId == null ? null : w.findSite(awaySiteId);
        if (home == null || away == null) return "A route's far end must be a colony";
        if (away.id.equals(home.id)) return "Pick another colony for the far end of the route";
        String over = cargoOverflow(s, outbound);
        if (over != null) return over;
        over = cargoOverflow(s, inbound);
        if (over != null) return over.replace("Manifest", "Return manifest");
        return roundTripShortfall(w, s, home, away, outbound, inbound);
    }

    private static String roundTripShortfall(World w, Ship s, Site home, Site away,
                                             java.util.Map<Resource, Double> outbound, java.util.Map<Resource, Double> inbound) {
        double need = roundTripEstimate(w, s.shipClass, home, away, outbound, inbound);
        java.util.Map<Resource, Double> left = new java.util.EnumMap<>(Resource.class);
        for (Resource r : Fuels.ALL) {
            Double m = outbound == null ? null : outbound.get(r);
            left.put(r, Math.max(0.0, home.stockpile.getOrDefault(r, 0.0) - (m == null ? 0.0 : m)));
        }
        double have = s.fuelValue() + Fuels.valueOf(left);
        if (have + 1e-9 >= need) return null;
        return String.format("Not enough fuel at %s for the round trip: need ≈%.0f, have %.0f",
                             home.name, need, have);
    }

    private static double mass(java.util.Map<Resource, Double> m) {
        double t = 0;
        if (m != null) for (Double v : m.values()) if (v != null && v > 0) t += v;
        return t;
    }

    private static void applyStopRoute(World w, StopRouteCommand st) {
        Ship s = w.findShip(st.shipId());
        if (s == null) throw new CommandRejectedException("No such ship: " + st.shipId());
        if (s.route == null) throw new CommandRejectedException(s.name + " has no route");
        s.route = null;
        s.routeHalt = null;
        s.loadingDays = 0;
        s.fuelWaitDays = 0;
        if (s.state == ShipState.LOADING) {
            // Hand the load back as far as storage allows; what doesn't fit stays aboard.
            Site at = w.findSite(s.currentSiteId);
            if (at != null) {
                for (var entry : new java.util.EnumMap<>(s.cargo).entrySet()) {
                    double back = at.accept(entry.getKey(), entry.getValue());
                    s.cargo.put(entry.getKey(), entry.getValue() - back > 1e-9 ? entry.getValue() - back : 0.0);
                }
            }
            s.state = ShipState.IDLE;
            s.transit = null;
        }
        // In transit or unloading: the leg finishes as a one-way trip and the ship idles.
    }

    private static void applyResumeRoute(World w, ResumeRouteCommand rr) {
        Ship s = w.findShip(rr.shipId());
        if (s == null) throw new CommandRejectedException("No such ship: " + rr.shipId());
        if (s.route == null) throw new CommandRejectedException(s.name + " has no route");
        if (s.routeHalt == null) throw new CommandRejectedException(s.name + "'s route is running");
        if (s.state != ShipState.IDLE || !s.route.loadAt(s.routeLeg).equals(s.currentSiteId))
            throw new CommandRejectedException(s.name + " isn't where its route left off");
        s.routeHalt = null;
        TransitPhase.startLoading(w, s);
    }

    /** Why {@code s} can't hold {@code manifest}, or null if it fits. */
    public static String cargoOverflow(Ship s, java.util.Map<Resource, Double> manifest) {
        double total = 0.0;
        for (Double v : manifest.values()) if (v != null && v > 0) total += v;
        double cap = s.shipClass.cargoCap();
        if (total <= cap + 1e-9) return null;
        return String.format("Manifest of %.0f is more than %s can carry (%.0f)", total, s.name, cap);
    }

    /**
     * Why {@code s} can't afford a trip from its site to {@code destBodyId} carrying
     * {@code manifest}, estimated for a ship leaving now, or null if it can (or isn't at a
     * site). The dispatch dialog calls this too, so the player sees the problem right away.
     */
    public static String fuelShortfall(World w, Ship s, String destBodyId,
                                       java.util.Map<Resource, Double> manifest) {
        Site originSite = w.findSite(s.currentSiteId);
        if (originSite == null) {
            // In orbit, an explorer flies on what's in its tank.
            if (s.orbitingBodyId == null || destBodyId == null) return null;
            double est = TransitPhase.estimateFuelBodies(w, s.shipClass, 0.0, s.orbitingBodyId, destBodyId, w.tick + 1);
            return s.fuelValue() + 1e-9 >= est ? null : TransitPhase.tankShortfall(s, est);
        }
        double manifestMass = 0.0;
        for (Double v : manifest.values()) if (v != null) manifestMass += v;
        double estCost = TransitPhase.estimateFuelBodies(w, s.shipClass, manifestMass,
                                                         originSite.bodyId, destBodyId, w.tick);
        // The ship tops up from the origin's fuel at departure, after loading any fuel cargo.
        java.util.Map<Resource, Double> left = new java.util.EnumMap<>(Resource.class);
        for (Resource r : Fuels.ALL) {
            Double m = manifest.get(r);
            left.put(r, Math.max(0.0, originSite.stockpile.getOrDefault(r, 0.0) - (m == null ? 0.0 : m)));
        }
        double available = s.fuelValue() + Fuels.valueOf(left);
        if (available >= estCost) return null;
        java.util.Map<Resource, Double> all = new java.util.EnumMap<>(left);
        for (Resource r : Fuels.ALL) all.merge(r, s.tank.getOrDefault(r, 0.0), Double::sum);
        return String.format("Not enough fuel at %s for this trip: need ≈%.0f, have %.0f (%s)",
                             originSite.name, estCost, available, Fuels.describe(all));
    }

    /** Empties {@code s}'s tank into {@code into}'s stock, fuel by fuel, up to its caps. */
    private static void drainTank(Ship s, Site into) { drainTank(s, into, null); }

    /** As {@link #drainTank(Ship, Site)}, adding whatever didn't fit to {@code lost} when given. */
    private static void drainTank(Ship s, Site into, java.util.Map<Resource, Double> lost) {
        for (Resource r : Fuels.ALL) {
            double v = s.tank.getOrDefault(r, 0.0);
            if (v > 1e-9) {
                double over = v - into.accept(r, v);
                if (over > 1e-9 && lost != null) lost.merge(r, over, Double::sum);
            }
            s.tank.put(r, 0.0);
        }
    }

    private static String currentBodyOf(World w, Ship s) {
        if (s.orbitingBodyId != null) return s.orbitingBodyId;
        if (s.currentSiteId == null) return null;
        Site site = w.findSite(s.currentSiteId);
        return site == null ? null : site.bodyId;
    }

    static class CommandRejectedException extends RuntimeException {
        CommandRejectedException(String m) { super(m); }
    }
}
