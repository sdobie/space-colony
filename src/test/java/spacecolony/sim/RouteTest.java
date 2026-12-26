package spacecolony.sim;

import java.util.Map;
import org.junit.jupiter.api.Test;
import spacecolony.save.SaveFile;
import spacecolony.sim.commands.DispatchShipCommand;
import spacecolony.sim.commands.ResumeRouteCommand;
import spacecolony.sim.commands.RetireShipCommand;
import spacecolony.sim.commands.SetRouteCommand;
import spacecolony.sim.commands.StopRouteCommand;
import spacecolony.world.WorldGenerator;
import static org.junit.jupiter.api.Assertions.*;

/** Plan 12 §5: haulers and tankers run standing supply routes. */
class RouteTest {
    private final World w = WorldGenerator.generate(1L);
    private final Site hub = w.findSite("site-earth-hub");
    private final Site mars = new Site("site-mars-test", "Mars Test", "mars", 0, 0, 100);
    private final Ship h = new Ship("h", "Mule", ShipClass.HAULER, hub.id);
    private final Simulator sim = new Simulator();

    RouteTest() {
        w.randomEventsEnabled = false;
        w.findBody("mars").sites.add(mars);
        w.ships.add(h);
        hub.stockpile.put(Resource.HYDROGEN, 1000.0);
        hub.stockpile.put(Resource.WATER, 600.0);
    }

    private void run(int days) { for (int i = 0; i < days; i++) sim.advance(w); }

    private int runUntil(java.util.function.BooleanSupplier done, int max) {
        for (int i = 0; i < max; i++) {
            if (done.getAsBoolean()) return i;
            sim.advance(w);
        }
        fail("not reached in " + max + " days");
        return -1;
    }

    private Event last(EventKind k) {
        Event found = null;
        for (Event e : w.recentEvents) if (e.kind() == k) found = e;
        return found;
    }

    private void setRoute(Map<Resource, Double> out, Map<Resource, Double> in, Route.LeaveRule leave) {
        sim.enqueue(new SetRouteCommand("h", mars.id, out, in, leave));
        sim.advance(w);
    }

    @Test void loopsBackAndForth_countingTrips_withReturnFuelFromHome() {
        setRoute(Map.of(Resource.WATER, 30.0), Map.of(), Route.LeaveRule.WHEN_FULL);
        assertNotNull(h.route);
        assertEquals(hub.id, h.route.homeSiteId());
        runUntil(() -> h.tripsCompleted >= 2, 1000);
        assertNull(h.routeHalt);
        assertTrue(mars.stockpile.get(Resource.WATER) >= 60.0 - 1e-9, "delivered twice: " + mars.stockpile.get(Resource.WATER));
        assertEquals(0.0, mars.stockpile.get(Resource.HYDROGEN), 1e-9, "the way back was fuelled at home");
        assertEquals(2, w.goals.tally(GoalState.ROUTE_TRIPS));
        assertTrue(w.goals.achieved.contains("first-route"));
    }

    @Test void bringsTheInboundLoadHome() {
        mars.stockpile.put(Resource.ICE, 100.0);
        double before = hub.stockpile.get(Resource.ICE);
        setRoute(Map.of(Resource.WATER, 30.0), Map.of(Resource.ICE, 20.0), Route.LeaveRule.WHEN_FULL);
        runUntil(() -> h.tripsCompleted >= 1, 1000);
        assertTrue(hub.stockpile.get(Resource.ICE) - before >= 20.0 - 1e-6, "ice came home");
        assertEquals(80.0, mars.stockpile.get(Resource.ICE), 1e-6);
    }

    @Test void after5Days_leavesWithWhatsThere() {
        hub.stockpile.put(Resource.WATER, 10.0);
        setRoute(Map.of(Resource.WATER, 30.0), Map.of(), Route.LeaveRule.AFTER_5_DAYS);   // loading day 1
        run(3);
        assertEquals(ShipState.LOADING, h.state);
        run(2);
        assertEquals(ShipState.IN_TRANSIT, h.state);
        assertTrue(h.cargo.get(Resource.WATER) > 5.0 && h.cargo.get(Resource.WATER) < 30.0, "" + h.cargo.get(Resource.WATER));
    }

    @Test void whenFull_waitsForTheLoad() {
        hub.stockpile.put(Resource.WATER, 10.0);
        setRoute(Map.of(Resource.WATER, 30.0), Map.of(), Route.LeaveRule.WHEN_FULL);
        run(20);
        assertEquals(ShipState.LOADING, h.state);
    }

    @Test void fuelShortfall_halts_andResumeCarriesOn() {
        setRoute(Map.of(Resource.WATER, 30.0), Map.of(), Route.LeaveRule.WHEN_FULL);
        hub.stockpile.put(Resource.HYDROGEN, 0.0);
        hub.stockpile.put(Resource.SYNFUEL, 0.0);
        run(3);
        assertEquals(ShipState.IDLE, h.state);
        assertNotNull(h.routeHalt);
        assertEquals(30.0, h.cargo.get(Resource.WATER), 1e-9, "the load stays aboard");
        Event e = last(EventKind.ROUTE_HALTED);
        assertNotNull(e);
        assertTrue(e.message().startsWith("Route halted: Mule at Earth Hub, not enough fuel for the trip to Mars Test"), e.message());
        hub.stockpile.put(Resource.HYDROGEN, 1000.0);
        sim.enqueue(new ResumeRouteCommand("h"));
        run(3);
        assertNull(h.routeHalt);
        assertEquals(ShipState.IN_TRANSIT, h.state);
    }

    @Test void stopInTransit_finishesTheLegThenIdles() {
        setRoute(Map.of(Resource.WATER, 30.0), Map.of(), Route.LeaveRule.WHEN_FULL);
        runUntil(() -> h.state == ShipState.IN_TRANSIT, 20);
        sim.enqueue(new StopRouteCommand("h"));
        runUntil(() -> h.state == ShipState.IDLE, 500);
        assertNull(h.route);
        assertEquals(mars.id, h.currentSiteId);
        run(5);
        assertEquals(ShipState.IDLE, h.state, "doesn't head home");
    }

    @Test void stopWhileLoading_handsTheLoadBack() {
        double before = hub.stockpile.get(Resource.WATER);
        setRoute(Map.of(Resource.WATER, 100.0), Map.of(), Route.LeaveRule.WHEN_FULL);
        run(1);
        sim.enqueue(new StopRouteCommand("h"));
        sim.advance(w);
        assertEquals(ShipState.IDLE, h.state);
        assertEquals(0.0, h.cargo.get(Resource.WATER), 1e-9);
        assertTrue(hub.stockpile.get(Resource.WATER) > before - 10, "water came back");
    }

    @Test void fullStorageAway_keepsTheRestAboard_andTheRouteGoesOn() {
        mars.stockpile.put(Resource.WATER, 1000.0);
        // The leftover makes the way back heavier than planned; the shortfall comes from Mars's own fuel.
        mars.stockpile.put(Resource.HYDROGEN, 200.0);
        setRoute(Map.of(Resource.WATER, 30.0), Map.of(), Route.LeaveRule.WHEN_FULL);
        runUntil(() -> h.tripsCompleted >= 1, 1000);
        Event e = last(EventKind.STORAGE_FULL);
        assertNotNull(e);
        assertEquals("Mule couldn't unload 30 WATER at Mars Test (storage full)", e.message());
        assertNull(h.routeHalt);
        runUntil(() -> h.state == ShipState.IN_TRANSIT, 50);
        assertEquals(30.0, h.cargo.get(Resource.WATER), 1e-9, "the leftover counts as the next load");
        assertTrue(mars.stockpile.get(Resource.HYDROGEN) < 200.0, "drew the extra fuel at Mars");
    }

    @Test void refusals() {
        Ship c = new Ship("c", "Ark", ShipClass.COLONIZER, hub.id);
        w.ships.add(c);
        sim.enqueue(new SetRouteCommand("c", mars.id, Map.of(), Map.of(), Route.LeaveRule.WHEN_FULL));
        sim.enqueue(new SetRouteCommand("h", hub.id, Map.of(), Map.of(), Route.LeaveRule.WHEN_FULL));
        sim.enqueue(new SetRouteCommand("h", mars.id, Map.of(Resource.WATER, 500.0), Map.of(), Route.LeaveRule.WHEN_FULL));
        sim.enqueue(new SetRouteCommand("h", mars.id, Map.of(), Map.of(Resource.ICE, 500.0), Route.LeaveRule.WHEN_FULL));
        sim.enqueue(new SetRouteCommand("h", "nowhere", Map.of(), Map.of(), Route.LeaveRule.WHEN_FULL));
        sim.advance(w);
        var msgs = w.recentEvents.stream().filter(e -> e.kind() == EventKind.COMMAND_REJECTED).map(Event::message).toList();
        assertEquals(java.util.List.of(
            "Only haulers and tankers can run supply routes",
            "Pick another colony for the far end of the route",
            "Manifest of 500 is more than Mule can carry (200)",
            "Return manifest of 500 is more than Mule can carry (200)",
            "A route's far end must be a colony"), msgs);
        assertNull(h.route);
    }

    @Test void refusedWithoutFuelForTheRoundTrip() {
        hub.stockpile.put(Resource.HYDROGEN, 0.0);
        sim.enqueue(new SetRouteCommand("h", mars.id, Map.of(Resource.WATER, 30.0), Map.of(), Route.LeaveRule.WHEN_FULL));
        sim.advance(w);
        assertTrue(last(EventKind.COMMAND_REJECTED).message().startsWith("Not enough fuel at Earth Hub for the round trip"));
    }

    @Test void dispatchAndRetire_refusedWhileOnARoute() {
        setRoute(Map.of(Resource.WATER, 300.0 - 100.0), Map.of(), Route.LeaveRule.WHEN_FULL);
        sim.enqueue(new DispatchShipCommand("h", mars.id, Map.of()));
        sim.enqueue(new RetireShipCommand("h"));
        sim.advance(w);
        assertNotNull(w.findShip("h"));
        assertEquals("Mule runs a supply route; stop it first", last(EventKind.COMMAND_REJECTED).message());
    }

    @Test void saveRoundTrip_midRoute() throws Exception {
        mars.stockpile.put(Resource.ICE, 100.0);
        setRoute(Map.of(Resource.WATER, 30.0), Map.of(Resource.ICE, 10.0), Route.LeaveRule.AFTER_5_DAYS);
        runUntil(() -> h.routeLeg == Route.Leg.INBOUND, 500);
        h.routeHalt = "test halt";
        World back = SaveFile.fromJson(SaveFile.toJson(w));
        Ship b = back.findShip("h");
        assertEquals(h.route, b.route);
        assertEquals(Route.Leg.INBOUND, b.routeLeg);
        assertEquals("test halt", b.routeHalt);
        assertEquals(h.tripsCompleted, b.tripsCompleted);
        assertEquals(h.loadingDays, b.loadingDays);
        assertEquals(SaveFile.toJson(w), SaveFile.toJson(back));
    }

    @Test void routeRunsDeterministically() throws Exception {
        setRoute(Map.of(Resource.WATER, 30.0), Map.of(), Route.LeaveRule.WHEN_FULL);
        World copy = SaveFile.fromJson(SaveFile.toJson(w));
        Simulator other = new Simulator();
        for (int i = 0; i < 300; i++) { sim.advance(w); other.advance(copy); }
        assertEquals(SaveFile.toJson(w), SaveFile.toJson(copy));
    }
}
