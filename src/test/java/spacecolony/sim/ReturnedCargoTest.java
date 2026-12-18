package spacecolony.sim;

import java.util.Map;
import org.junit.jupiter.api.Test;
import spacecolony.sim.commands.RetireShipCommand;
import spacecolony.world.WorldGenerator;
import static org.junit.jupiter.api.Assertions.*;

/** Plan 12 §3.4: cargo handed back from a ship never overfills storage unseen. */
class ReturnedCargoTest {
    private static Event last(World w, EventKind k) {
        Event found = null;
        for (Event e : w.recentEvents) if (e.kind() == k) found = e;
        return found;
    }

    @Test void abortedDeparture_keepsWhatDoesntFitAboard() {
        World w = WorldGenerator.generate(1L);
        Site hub = w.findSite("site-earth-hub");
        Site mars = new Site("site-mars-test", "Mars Test", "mars", 0, 0, 100);
        w.findBody("mars").sites.add(mars);
        hub.stockpile.put(Resource.HYDROGEN, 0.0);
        hub.stockpile.put(Resource.SYNFUEL, 0.0);
        hub.stockpile.put(Resource.METAL, 990.0);
        Ship s = new Ship("h", "H1", ShipClass.HAULER, hub.id);
        s.state = ShipState.LOADING;
        s.transit = new Transit(hub.id, mars.id, 0, Transit.PENDING_ARRIVAL_TICK, Map.of(Resource.METAL, 50.0));
        s.cargo.put(Resource.METAL, 50.0);
        w.ships.add(s);

        new Simulator().advance(w);

        assertEquals(ShipState.IDLE, s.state);
        assertEquals(1000.0, hub.stockpile.get(Resource.METAL), 1e-9);
        assertEquals(40.0, s.cargo.get(Resource.METAL), 1e-9);
        Event e = last(w, EventKind.SHIP_OUT_OF_FUEL);
        assertNotNull(e);
        assertEquals("Ship H1 aborted: insufficient fuel; 40 METAL stays aboard (storage full)", e.message());
    }

    @Test void abortedDeparture_withRoom_returnsEverything() {
        World w = WorldGenerator.generate(1L);
        Site hub = w.findSite("site-earth-hub");
        Site mars = new Site("site-mars-test", "Mars Test", "mars", 0, 0, 100);
        w.findBody("mars").sites.add(mars);
        hub.stockpile.put(Resource.HYDROGEN, 0.0);
        hub.stockpile.put(Resource.METAL, 100.0);
        Ship s = new Ship("h", "H1", ShipClass.HAULER, hub.id);
        s.state = ShipState.LOADING;
        s.transit = new Transit(hub.id, mars.id, 0, Transit.PENDING_ARRIVAL_TICK, Map.of(Resource.METAL, 50.0));
        s.cargo.put(Resource.METAL, 50.0);
        w.ships.add(s);

        new Simulator().advance(w);

        assertEquals(150.0, hub.stockpile.get(Resource.METAL), 1e-9);
        assertEquals(0.0, s.cargo.get(Resource.METAL), 1e-9);
        assertEquals("Ship H1 aborted: insufficient fuel", last(w, EventKind.SHIP_OUT_OF_FUEL).message());
    }

    @Test void retire_reportsWhatWasLost() {
        World w = WorldGenerator.generate(1L);
        Site hub = w.findSite("site-earth-hub");
        hub.stockpile.put(Resource.METAL, 990.0);
        Ship s = new Ship("r", "Old Hauler", ShipClass.HAULER, hub.id);
        s.cargo.put(Resource.METAL, 25.0);
        w.ships.add(s);
        Simulator sim = new Simulator();
        sim.enqueue(new RetireShipCommand("r"));
        sim.advance(w);
        assertNull(w.findShip("r"));
        assertEquals(1000.0, hub.stockpile.get(Resource.METAL), 1e-9);
        Event e = last(w, EventKind.CARGO_LOST);
        assertNotNull(e);
        assertEquals("Retired Old Hauler at Earth Hub; 15 METAL lost (storage full)", e.message());
        assertEquals(hub.id, e.siteId());
    }

    @Test void retire_withRoom_isSilent() {
        World w = WorldGenerator.generate(1L);
        Ship s = new Ship("r", "Old Hauler", ShipClass.HAULER, "site-earth-hub");
        s.cargo.put(Resource.METAL, 25.0);
        w.ships.add(s);
        Simulator sim = new Simulator();
        sim.enqueue(new RetireShipCommand("r"));
        sim.advance(w);
        assertNull(last(w, EventKind.CARGO_LOST));
    }

    @Test void accept_stopsAtTheCap() {
        Site s = new Site("x", "X", "mars", 0, 0, 100);
        s.stockpile.put(Resource.ICE, 980.0);
        assertEquals(20.0, s.accept(Resource.ICE, 50.0), 1e-9);
        assertEquals(1000.0, s.stockpile.get(Resource.ICE), 1e-9);
        assertEquals(0.0, s.accept(Resource.ICE, 5.0), 1e-9);
    }
}
