package spacecolony.sim.phases;

import spacecolony.sim.Body;
import spacecolony.sim.Event;
import spacecolony.sim.EventKind;
import spacecolony.sim.EventSeverity;
import spacecolony.sim.Fuels;
import spacecolony.sim.OrbitalGeometry;
import spacecolony.sim.Resource;
import spacecolony.sim.Route;
import spacecolony.sim.Ship;
import spacecolony.sim.ShipClass;
import spacecolony.sim.ShipState;
import spacecolony.sim.Site;
import spacecolony.sim.TechEffects;
import spacecolony.sim.Transit;
import spacecolony.sim.World;
import java.util.Map;
import spacecolony.sim.economy.FlowLine;
import spacecolony.sim.economy.FlowSource.Shipping;

public final class TransitPhase {
    // Tick rate for loading/unloading: each phase moves up to LOAD_RATE per resource per tick.
    private static final double LOAD_RATE = 25.0;
    private static final double FUEL_K = 0.5;

    private TransitPhase() {}

    public static void advanceTransits(World w) {
        for (Ship s : w.ships) {
            if (s.state == ShipState.IN_TRANSIT && w.tick >= s.transit.arrivalTick()
                    && s.transit.destBodyId() != null) {
                // A trip to a body: wait in orbit (a colonizer with its cargo aboard).
                s.state = ShipState.IDLE;
                s.orbitingBodyId = s.transit.destBodyId();
                s.transit = null;
                Body b = w.findBody(s.orbitingBodyId);
                String bodyName = b != null ? b.name : s.orbitingBodyId;
                String noun = s.shipClass == ShipClass.EXPLORER ? "Explorer " : "Colonizer ";
                w.emit(new Event(w.tick, EventSeverity.INFO, EventKind.SHIP_ARRIVED,
                    noun + s.name + " is orbiting " + bodyName, s.orbitingBodyId, null, s.id));
                if (s.shipClass == ShipClass.EXPLORER) w.survey(s.orbitingBodyId, s.name);
            } else if (s.state == ShipState.IN_TRANSIT && w.tick >= s.transit.arrivalTick()) {
                s.state = ShipState.UNLOADING;
                s.currentSiteId = s.transit.destSiteId();
                // A delivery: cargo arriving at a colony other than the one it left (Plan 12 §6.1).
                if (s.cargoMass() > 1e-9 && !s.currentSiteId.equals(s.transit.originSiteId()))
                    w.goals.bump(spacecolony.sim.GoalState.DELIVERIES);
                // Keep s.transit for the destSiteId; we'll clear it when fully unloaded.
                Site dest = w.findSite(s.currentSiteId);
                String destName = dest != null ? dest.name : s.currentSiteId;
                w.emit(new Event(w.tick, EventSeverity.INFO, EventKind.SHIP_ARRIVED,
                    "Ship " + s.name + " arrived at " + destName, null, s.currentSiteId, s.id));
                if (s.shipClass == ShipClass.EXPLORER && dest != null) w.survey(dest.bodyId, s.name);
            }
        }
    }

    public static void loadingAndUnloading(World w) {
        for (Ship s : w.ships) {
            if (s.state == ShipState.LOADING) {
                Site origin = w.findSite(s.currentSiteId);
                if (origin == null) continue; // shouldn't happen
                // s.transit holds the manifest as cargoSnapshot
                boolean filled = true;
                for (var entry : s.transit.cargoSnapshot().entrySet()) {
                    Resource r = entry.getKey();
                    double target = entry.getValue();
                    double already = s.cargo.getOrDefault(r, 0.0);
                    if (already >= target) continue;
                    double need = target - already;
                    double avail = origin.stockpile.getOrDefault(r, 0.0);
                    double move = Math.min(LOAD_RATE, Math.min(need, avail));
                    if (move > 0) {
                        origin.stockpile.merge(r, -move, Double::sum);
                        s.cargo.merge(r, move, Double::sum);
                        ship(origin, s, Shipping.Kind.LOADING, r, -move);
                    }
                    if (s.cargo.getOrDefault(r, 0.0) + 1e-9 < target) filled = false;
                }
                if (s.route != null) {
                    s.loadingDays++;
                    if (s.route.leave() == Route.LeaveRule.AFTER_5_DAYS && s.loadingDays >= Route.WAIT_DAYS) filled = true;
                }
                if (filled) {
                    // Compute transit and depart.
                    long depart = w.tick;
                    long arrival = computeArrivalTick(w, s, depart);
                    double cost = fuelCostBetweenBodies(w, s.shipClass, s.cargoMass(),
                        origin.bodyId, s.transit.destBody(w), depart, arrival);
                    // A route ship leaving home also takes fuel for the way back (Plan 12 §5.2).
                    double want = cost + returnFuel(w, s, origin, arrival);
                    if (s.fuelValue() < want) {
                        // Draw this trip's shortfall from the origin's fuel, hydrogen first (after
                        // the manifest loaded, so shipped fuel is taken first).
                        drawFuel(origin, s, want - s.fuelValue());
                    }
                    if (s.route != null && s.fuelValue() + 1e-9 < want) {
                        waitForFuel(w, s, origin);
                        continue;
                    }
                    if (s.fuelValue() + 1e-9 < cost) {
                        // Return cargo to origin as far as storage allows; the rest stays aboard
                        // (Plan 12 §3.4). Snapshot via EnumMap for deterministic ordinal order.
                        java.util.Map<Resource, Double> kept = new java.util.EnumMap<>(Resource.class);
                        for (var entry : new java.util.EnumMap<>(s.cargo).entrySet()) {
                            if (entry.getValue() > 0) {
                                double back = origin.accept(entry.getKey(), entry.getValue());
                                if (back > 0) ship(origin, s, Shipping.Kind.RETURNED, entry.getKey(), back);
                                double left = entry.getValue() - back;
                                s.cargo.put(entry.getKey(), left > 1e-9 ? left : 0.0);
                                if (left > 1e-9) kept.put(entry.getKey(), left);
                            }
                        }
                        String msg = "Ship " + s.name + " aborted: insufficient fuel";
                        if (!kept.isEmpty()) msg += "; " + amounts(kept) + " stays aboard (storage full)";
                        w.emit(new Event(w.tick, EventSeverity.WARNING, EventKind.SHIP_OUT_OF_FUEL,
                            msg, null, null, s.id));
                        s.state = ShipState.IDLE;
                        s.transit = null;
                        continue;
                    }
                    if (s.shipClass.tankCap() > 0) {
                        // An explorer departs with a full tank, this trip included, so it can fly on from orbit.
                        double room = s.shipClass.tankCap() - s.fuelValue();
                        if (room > 0) drawFuel(origin, s, room);
                    }
                    Fuels.burn(s.tank, cost);
                    s.fuelWaitDays = 0;
                    s.transit = new Transit(s.transit.originSiteId(), s.transit.destSiteId(),
                                            s.transit.destBodyId(), depart, arrival,
                                            Transit.snapshot(s.cargo), null);
                    s.currentSiteId = null;
                    s.state = ShipState.IN_TRANSIT;
                    w.emit(new Event(w.tick, EventSeverity.INFO, EventKind.SHIP_DEPARTED,
                        "Ship " + s.name + " departed for " + placeName(w, s.transit.destSiteId(), s.transit.destBodyId()),
                        null, null, s.id));
                }
            } else if (s.state == ShipState.UNLOADING) {
                Site dest = w.findSite(s.currentSiteId);
                if (dest == null) continue;
                boolean empty = true;
                boolean movedAny = false;
                // A route ship keeps aboard what its next leg carries anyway (Plan 12 §5.2).
                Map<Resource, Double> keep = s.route != null ? s.route.manifest(Route.other(s.routeLeg)) : Map.of();
                for (Resource r : Resource.values()) {
                    double in = s.cargo.getOrDefault(r, 0.0) - Math.min(s.cargo.getOrDefault(r, 0.0), keep.getOrDefault(r, 0.0));
                    if (in <= 1e-9) continue;
                    // Stop at the destination's storage cap; the rest waits aboard until
                    // there's room (unloading past the cap would be clipped away next tick).
                    double room = Math.max(0.0, dest.stockpileCap.getOrDefault(r, 1000.0)
                                              - dest.stockpile.getOrDefault(r, 0.0));
                    double move = Math.min(LOAD_RATE, Math.min(in, room));
                    s.cargo.merge(r, -move, Double::sum);
                    dest.stockpile.merge(r, move, Double::sum);
                    if (move > 0) { ship(dest, s, Shipping.Kind.UNLOADING, r, move); movedAny = true; }
                    if (in - move > 1e-9) empty = false;
                }
                if (!empty && !movedAny && s.route != null) {
                    // Storage is full: keep the rest aboard for the next visit rather than wait forever.
                    Map<Resource, Double> left = new java.util.EnumMap<>(Resource.class);
                    for (Resource r : Resource.values()) {
                        double extra = s.cargo.getOrDefault(r, 0.0) - Math.min(s.cargo.getOrDefault(r, 0.0), keep.getOrDefault(r, 0.0));
                        if (extra > 1e-9) left.put(r, extra);
                    }
                    w.emit(new Event(w.tick, EventSeverity.WARNING, EventKind.STORAGE_FULL,
                        s.name + " couldn't unload " + amounts(left) + " at " + dest.name + " (storage full)",
                        dest.bodyId, dest.id, s.id));
                    empty = true;
                }
                if (empty) {
                    s.state = ShipState.IDLE;
                    s.transit = null;
                    if (s.route != null) nextLeg(w, s);
                }
            }
        }
    }

    /**
     * Sends a ship idling in orbit (an explorer) straight into transit toward {@code destSiteId}
     * or {@code destBodyId}, paying the trip from its tank. Returns why it can't go, or null
     * once it has left.
     */
    public static String departFromOrbit(World w, Ship s, String destSiteId, String destBodyId) {
        String originBody = s.orbitingBodyId;
        String destBody;
        if (destSiteId != null) {
            Site d = w.findSite(destSiteId);
            destBody = d == null ? null : d.bodyId;
        } else {
            destBody = destBodyId;
        }
        if (originBody == null || destBody == null) return "No route from orbit";
        // Commands run before the clock advances, so the ship leaves on the tick being computed,
        // the same tick a colony departure would. Otherwise ARRIVALS, which runs right after the
        // clock advances, would land a one-day hop in the tick it was ordered.
        long depart = w.tick + 1;
        Transit planned = new Transit(null, destSiteId, destBodyId, depart, Transit.PENDING_ARRIVAL_TICK,
                                      Transit.snapshot(s.cargo), originBody);
        long arrival = arrivalTick(w, s.shipClass, planned, depart);
        double cost = fuelCostBetweenBodies(w, s.shipClass, s.cargoMass(), originBody, destBody, depart, arrival);
        if (s.fuelValue() + 1e-9 < cost) return tankShortfall(s, cost);
        Fuels.burn(s.tank, cost);
        s.transit = new Transit(null, destSiteId, destBodyId, depart, arrival, Transit.snapshot(s.cargo), originBody);
        s.orbitingBodyId = null;
        s.currentSiteId = null;
        s.state = ShipState.IN_TRANSIT;
        w.emit(new Event(depart, EventSeverity.INFO, EventKind.SHIP_DEPARTED,
            "Ship " + s.name + " departed for " + placeName(w, destSiteId, destBody),
            null, null, s.id));
        return null;
    }

    /** "40 ICE and 12 METAL", in resource order, rounded to whole units (at least 1). */
    public static String amounts(java.util.Map<Resource, Double> m) {
        java.util.List<String> parts = new java.util.ArrayList<>();
        for (Resource r : Resource.values()) {
            Double v = m.get(r);
            if (v != null && v > 1e-9) parts.add(String.format("%.0f %s", Math.max(1.0, Math.rint(v)), r));
        }
        if (parts.size() <= 1) return String.join("", parts);
        return String.join(", ", parts.subList(0, parts.size() - 1)) + " and " + parts.get(parts.size() - 1);
    }

    /** Days a route ship waits for fuel before an event says so (Plan 13 §3.2). */
    public static final int FUEL_WAIT_EVENT_DAYS = 5;

    /**
     * A loaded route ship that can't cover its fuel yet stays LOADING and tries again tomorrow,
     * keeping what it has taken aboard (Plan 13 §3.1).
     */
    private static void waitForFuel(World w, Ship s, Site at) {
        s.fuelWaitDays++;
        // Goods that didn't fit in storage when it arrived make the trip dearer: hand them over as room appears.
        Map<Resource, Double> load = s.route.manifest(s.routeLeg);
        for (Resource r : Resource.values()) {
            double extra = s.cargo.getOrDefault(r, 0.0) - load.getOrDefault(r, 0.0);
            double in = extra > 1e-9 ? at.accept(r, Math.min(LOAD_RATE, extra)) : 0.0;
            if (in <= 0) continue;
            s.cargo.merge(r, -in, Double::sum);
            ship(at, s, Shipping.Kind.UNLOADING, r, in);
        }
        if (s.fuelWaitDays == FUEL_WAIT_EVENT_DAYS)
            w.emit(new Event(w.tick, EventSeverity.WARNING, EventKind.ROUTE_HALTED,
                String.format("%s has waited %d days for fuel at %s (needs ≈%.0f, has %.0f)",
                    s.name, s.fuelWaitDays, at.name, routeFuelNeed(w, s), s.fuelValue()),
                at.bodyId, at.id, s.id));
    }

    /**
     * Fuel value a route ship loading for its current leg needs in its tank to leave today: this
     * trip and, from home, the way back with its margin. 0 when it isn't loading for a route.
     */
    public static double routeFuelNeed(World w, Ship s) {
        if (s.route == null || s.state != ShipState.LOADING || s.transit == null) return 0.0;
        Site at = w.findSite(s.currentSiteId);
        if (at == null) return 0.0;
        long arrival = computeArrivalTick(w, s, w.tick);
        return fuelCostBetweenBodies(w, s.shipClass, s.cargoMass(), at.bodyId, s.transit.destBody(w), w.tick, arrival)
            + returnFuel(w, s, at, arrival);
    }

    /** Extra on the estimated fuel for a route's way back, taken at home (Plan 12 §5.2). */
    public static final double RETURN_FUEL_MARGIN = 1.25;

    /** A route ship has delivered its leg: count a round trip on arriving home, then load the next leg. */
    private static void nextLeg(World w, Ship s) {
        if (s.routeLeg == Route.Leg.INBOUND) {
            s.tripsCompleted++;
            w.goals.bump(spacecolony.sim.GoalState.ROUTE_TRIPS);
        }
        s.routeLeg = Route.other(s.routeLeg);
        if (!s.route.loadAt(s.routeLeg).equals(s.currentSiteId)) {
            // Shouldn't happen: the ship is not at the colony its next leg starts from.
            s.routeHalt = "not at " + s.route.loadAt(s.routeLeg);
            return;
        }
        startLoading(w, s);
    }

    /**
     * Fuel a route ship leaving home takes for the way back, estimated for the inbound manifest
     * from its arrival; 0 for any other trip.
     */
    private static double returnFuel(World w, Ship s, Site origin, long arrival) {
        if (s.route == null || s.routeLeg != Route.Leg.OUTBOUND) return 0.0;
        Site away = w.findSite(s.route.awaySiteId());
        if (away == null) return 0.0;
        // The ship leaves away only after loading there, when the bodies have moved on: allow a margin.
        return RETURN_FUEL_MARGIN
            * estimateFuelBodies(w, s.shipClass, Route.mass(s.route.inbound()), away.bodyId, origin.bodyId, arrival);
    }

    /** Days to load (or unload) {@code manifest}: each resource moves up to {@link #LOAD_RATE} a day. */
    public static long loadDays(Map<Resource, Double> manifest) {
        double most = 0;
        if (manifest != null) for (Double v : manifest.values()) if (v != null) most = Math.max(most, v);
        return (long) Math.ceil(most / LOAD_RATE - 1e-9);
    }

    /** Arrival tick of a trip from one body to another leaving at {@code depart}, as the transit math gives it. */
    public static long estimateArrival(World w, ShipClass c, String originBodyId, String destBodyId, long depart) {
        Transit planned = new Transit(null, null, destBodyId, depart, Transit.PENDING_ARRIVAL_TICK,
                                      Map.of(), originBodyId);
        return arrivalTick(w, c, planned, depart);
    }

    /**
     * Starts a route ship loading its current leg at the colony it is docked at (Plan 12 §5.2):
     * the same LOADING state and manifest-on-transit a dispatch uses.
     */
    public static void startLoading(World w, Ship s) {
        Route r = s.route;
        s.state = ShipState.LOADING;
        s.loadingDays = 0;
        s.fuelWaitDays = 0;
        s.transit = new Transit(s.currentSiteId, r.deliverTo(s.routeLeg), null, w.tick,
                                Transit.PENDING_ARRIVAL_TICK, Transit.snapshot(r.manifest(s.routeLeg)));
    }

    /** A destination as the player knows it: the colony's or body's name, else its id. */
    static String placeName(World w, String siteId, String bodyId) {
        if (siteId != null) {
            Site site = w.findSite(siteId);
            return site != null ? site.name : siteId;
        }
        Body b = bodyId == null ? null : w.findBody(bodyId);
        return b != null ? b.name : String.valueOf(bodyId);
    }

    /** The message for a trip of {@code cost} that {@code s}'s tank can't cover. */
    public static String tankShortfall(Ship s, double cost) {
        return String.format("Not enough fuel in %s's tank: need ≈%.0f, have %.0f. Send it to a colony to refuel.",
                             s.name, cost, s.fuelValue());
    }

    /** Moves up to {@code value} of fuel from {@code origin}'s stock into {@code s}'s tank, hydrogen first, with ledger lines. */
    private static void drawFuel(Site origin, Ship s, double value) {
        double[] moved = Fuels.transfer(origin.stockpile, s.tank, value);
        for (int i = 0; i < moved.length; i++)
            if (moved[i] > 0) ship(origin, s, Shipping.Kind.FUEL, Fuels.ALL.get(i), -moved[i]);
    }

    /**
     * Fuel a ship of class {@code c} carrying {@code cargoMass} burns flying from the origin
     * site's body at {@code t0} to the destination site's body at {@code t1}, under the
     * world's current tech. Used at departure and (as an estimate) by the debug map overlay.
     */
    public static double fuelCost(World w, ShipClass c, double cargoMass,
                                  String originSiteId, String destSiteId, long t0, long t1) {
        return fuelCostBetweenBodies(w, c, cargoMass, bodyOfSite(w, originSiteId),
                                     bodyOfSite(w, destSiteId), t0, t1);
    }

    /** As {@link #fuelCost}, for a trip to a body that may have no site. */
    public static double fuelCostToBody(World w, ShipClass c, double cargoMass,
                                        String originSiteId, String destBodyId, long t0, long t1) {
        return fuelCostBetweenBodies(w, c, cargoMass, bodyOfSite(w, originSiteId), destBodyId, t0, t1);
    }

    /** As {@link #fuelCost}, between two bodies; for trips that start in orbit. */
    public static double fuelCostBodies(World w, ShipClass c, double cargoMass,
                                        String originBodyId, String destBodyId, long t0, long t1) {
        return fuelCostBetweenBodies(w, c, cargoMass, originBodyId, destBodyId, t0, t1);
    }

    /**
     * Fuel a ship of class {@code c} carrying {@code cargoMass} would burn leaving
     * {@code originBodyId} at {@code depart} for {@code destBodyId}, flying to where the
     * destination will be when it gets there. Trips last weeks, so today's positions alone
     * can be far off.
     */
    public static double estimateFuelBodies(World w, ShipClass c, double cargoMass,
                                            String originBodyId, String destBodyId, long depart) {
        Transit planned = new Transit(null, null, destBodyId, depart, Transit.PENDING_ARRIVAL_TICK,
                                      Map.of(), originBodyId);
        long arrival = arrivalTick(w, c, planned, depart);
        return fuelCostBetweenBodies(w, c, cargoMass, originBodyId, destBodyId, depart, arrival);
    }

    private static double fuelCostBetweenBodies(World w, ShipClass c, double cargoMass,
                                                String originBodyId, String destBodyId, long t0, long t1) {
        double dist = distanceBetweenBodiesAtTicks(w, originBodyId, destBodyId, t0, t1);
        return FUEL_K * c.fuelFactor() * (c.dryMass() + cargoMass) * dist * TechEffects.fuelCostMultiplier(w.tech);
    }

    private static long computeArrivalTick(World w, Ship s, long depart) {
        return arrivalTick(w, s.shipClass, s.transit, depart);
    }

    private static long arrivalTick(World w, ShipClass c, Transit transit, long depart) {
        double speed = c.speed();
        String originBody = transit.originBody(w);
        String destBody = transit.destBody(w);
        // A hop between sites on one body takes a day and ignores the body's own orbital motion.
        if (originBody == null || destBody == null || originBody.equals(destBody)) return depart + 1;
        double[] op = OrbitalGeometry.bodyPosition(w, originBody, depart);
        long t = depart + 1;
        for (int iter = 0; iter < 6; iter++) {
            double[] dp = OrbitalGeometry.bodyPosition(w, destBody, t);
            double dx = dp[0] - op[0], dy = dp[1] - op[1];
            double dist = Math.sqrt(dx * dx + dy * dy);
            long newT = depart + (long) Math.ceil(dist / speed);
            if (newT == t) return t;
            t = newT;
        }
        return t;
    }

    private static String bodyOfSite(World w, String siteId) {
        Site s = siteId == null ? null : w.findSite(siteId);
        return s == null ? null : s.bodyId;
    }

    private static double distanceBetweenBodiesAtTicks(World w, String originBodyId, String destBodyId,
                                                       long t0, long t1) {
        // Same body: the sites travel together, so the trip is free (not the planet's day of orbit).
        if (originBodyId == null || destBodyId == null || originBodyId.equals(destBodyId)) return 0.0;
        double[] op = OrbitalGeometry.bodyPosition(w, originBodyId, t0);
        double[] dp = OrbitalGeometry.bodyPosition(w, destBodyId, t1);
        double dx = dp[0] - op[0], dy = dp[1] - op[1];
        return Math.sqrt(dx * dx + dy * dy);
    }

    /** Record a stock movement on the site's day report, so the ledger adds up. */
    private static void ship(Site site, Ship s, Shipping.Kind kind, Resource r, double amount) {
        if (site.lastDay != null)
            site.lastDay.add(new FlowLine(new Shipping(s.id, s.name, kind), r, amount, amount));
    }
}
