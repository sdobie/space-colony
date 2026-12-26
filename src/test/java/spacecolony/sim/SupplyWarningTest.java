package spacecolony.sim;

import java.util.List;
import org.junit.jupiter.api.Test;
import spacecolony.world.WorldGenerator;
import static org.junit.jupiter.api.Assertions.*;

/** Plan 12 §4.2: a colony about to run short of FOOD or WATER warns once. */
class SupplyWarningTest {
    private final World w = WorldGenerator.generate(1L);
    private final Site s = new Site("site-x", "Outpost", "mars", 0, 0, 100);
    private final Simulator sim = new Simulator();

    SupplyWarningTest() {
        w.randomEventsEnabled = false;
        w.findBody("mars").sites.add(s);
        s.population = 100;            // drinks 0.5 WATER, eats 1 FOOD a day
        s.stockpile.put(Resource.FOOD, 900.0);
    }

    private List<Event> warnings() {
        return w.recentEvents.stream().filter(e -> e.kind() == EventKind.SUPPLY_WARNING && "site-x".equals(e.siteId())).toList();
    }

    @Test void warnsOnCrossingTenDays_withTheSite() {
        s.stockpile.put(Resource.WATER, 4.0);   // 3.5 after today: 7 days
        sim.advance(w);
        List<Event> ws = warnings();
        assertEquals(1, ws.size());
        assertEquals("Outpost runs out of WATER in 7 days", ws.get(0).message());
        assertEquals(EventSeverity.WARNING, ws.get(0).severity());
        assertEquals("mars", ws.get(0).bodyId());
        assertTrue(s.supplyWarned.contains(Resource.WATER));
    }

    @Test void noWarningWithPlentyLeft() {
        s.stockpile.put(Resource.WATER, 50.0);
        sim.advance(w);
        assertTrue(warnings().isEmpty());
    }

    @Test void warnsOnce_untilBackAboveTwentyDays() {
        s.stockpile.put(Resource.WATER, 4.0);
        sim.advance(w);
        sim.advance(w);
        assertEquals(1, warnings().size(), "no repeat while low");
        s.stockpile.put(Resource.WATER, 8.5);    // 16 days: still armed off
        sim.advance(w);
        s.stockpile.put(Resource.WATER, 4.0);
        sim.advance(w);
        assertEquals(1, warnings().size(), "hovering between 10 and 20 days doesn't re-warn");
        s.stockpile.put(Resource.WATER, 15.5);   // 30 days: re-armed
        sim.advance(w);
        assertFalse(s.supplyWarned.contains(Resource.WATER));
        s.stockpile.put(Resource.WATER, 4.0);
        sim.advance(w);
        assertEquals(2, warnings().size());
    }

    @Test void saysOutOfWhenEmpty() {
        s.stockpile.put(Resource.WATER, 0.0);
        sim.advance(w);
        assertEquals("Outpost is out of WATER", warnings().get(0).message());
    }

    @Test void singularDay() {
        s.stockpile.put(Resource.WATER, 1.0);   // 0.5 after today: 1 day
        sim.advance(w);
        assertEquals("Outpost runs out of WATER in 1 day", warnings().get(0).message());
    }

    @Test void emptyOutpost_neverWarns() {
        s.population = 0;
        s.stockpile.put(Resource.WATER, 0.0);
        s.stockpile.put(Resource.FOOD, 0.0);
        sim.advance(w);
        assertTrue(warnings().isEmpty());
    }

    @Test void foodToo() {
        s.stockpile.put(Resource.WATER, 500.0);
        s.stockpile.put(Resource.FOOD, 6.0);    // 5 after today: 5 days
        sim.advance(w);
        assertEquals("Outpost runs out of FOOD in 5 days", warnings().get(0).message());
    }

    @Test void warnedSetIsSaved() throws Exception {
        s.stockpile.put(Resource.WATER, 4.0);
        sim.advance(w);
        World back = spacecolony.save.SaveFile.fromJson(spacecolony.save.SaveFile.toJson(w));
        assertEquals(java.util.EnumSet.of(Resource.WATER), back.findSite("site-x").supplyWarned);
    }
}
