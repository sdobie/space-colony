package spacecolony.sim;

import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import spacecolony.save.SaveFile;
import spacecolony.world.WorldGenerator;
import static org.junit.jupiter.api.Assertions.*;

/** Plan 14 §3: Earth Hub's one emergency shipment. */
class EarthAidTest {
    private World w;
    private Site hub;
    private final Simulator sim = new Simulator();

    @BeforeEach void strand() {
        w = WorldGenerator.generate(1L);
        w.randomEventsEnabled = false;
        hub = w.findSite("site-earth-hub");
        empty();
    }

    /** No buildings and no materials, but food and water for a while. */
    private void empty() {
        hub.buildings.clear();
        for (Resource r : Resource.values()) hub.stockpile.put(r, 0.0);
        hub.stockpile.put(Resource.FOOD, 100.0);
        hub.stockpile.put(Resource.WATER, 100.0);
    }

    private void days(int n) { for (int i = 0; i < n; i++) sim.advance(w); }

    private List<String> messages(EventKind k) {
        return w.recentEvents.stream().filter(e -> e.kind() == k).map(Event::message).toList();
    }

    @Test void orderedOnDayFive_landsFiveDaysLater() {
        days(5);
        assertTrue(w.aidUsed);
        assertEquals(w.tick + 5, w.aidArrivesTick);
        assertEquals(List.of(hub.name + " has run out of building materials. Earth is sending emergency supplies,"
            + " due in 5 days."), messages(EventKind.COLONY_STUCK));
        days(4);
        assertTrue(messages(EventKind.AID_ARRIVED).isEmpty());
        assertEquals(0.0, hub.stockpile.get(Resource.METAL));
        assertTrue(DeadEnd.message(w, hub).endsWith("due in 1 day."), DeadEnd.message(w, hub));
        double food = hub.stockpile.get(Resource.FOOD);
        days(1);
        assertEquals(100.0, hub.stockpile.get(Resource.METAL));
        assertEquals(50.0, hub.stockpile.get(Resource.COMPONENTS));
        assertEquals(100.0, hub.stockpile.get(Resource.BIOMASS));
        assertTrue(hub.stockpile.get(Resource.FOOD) > food + 390);
        List<String> landed = messages(EventKind.AID_ARRIVED);
        assertEquals(1, landed.size());
        assertTrue(landed.get(0).startsWith("Emergency supplies reached " + hub.name + ": "), landed.get(0));
        assertTrue(landed.get(0).contains("100 METAL") && landed.get(0).contains("50 COMPONENTS"), landed.get(0));
        assertTrue(landed.get(0).endsWith("There won't be another shipment."), landed.get(0));
        assertEquals(World.NO_AID, w.aidArrivesTick);
        assertEquals(0, hub.stuckDays);
    }

    @Test void respectsStorageCaps() {
        days(9);
        hub.stockpile.put(Resource.WATER, 900.0);
        days(1);
        assertEquals(1000.0, hub.stockpile.get(Resource.WATER), 1e-9);
        String msg = messages(EventKind.AID_ARRIVED).get(0);
        assertFalse(msg.contains("400 WATER"), "says what fitted: " + msg);
    }

    @Test void stuckAgain_getsNoMoreAid_andCantRecoverAlone() {
        days(10);
        empty();
        days(5);
        assertEquals(hub.name + " is stuck again, and Earth can't send more. It can't recover.",
            messages(EventKind.COLONY_STUCK).get(1));
        days(20);
        assertEquals(0.0, hub.stockpile.get(Resource.METAL));
        assertEquals(1, messages(EventKind.AID_ARRIVED).size());
        assertEquals(2, messages(EventKind.COLONY_STUCK).size());
    }

    @Test void stuckAgain_withAnotherColony_canStillBeSupplied() {
        days(10);
        Site mars = new Site("site-m", "Mars Base", "mars", 0, 0, 100);
        mars.population = 100;
        mars.stockpile.put(Resource.METAL, 500.0);
        w.findBody("mars").sites.add(mars);
        empty();
        days(5);
        assertEquals(hub.name + " is stuck again, and Earth can't send more. Only a shipment from another colony can save it.",
            messages(EventKind.COLONY_STUCK).get(1));
    }

    @Test void stuckAgain_withBuildingsToScrap_saysSo() {
        days(10);
        empty();
        hub.addBuilding(new Building(BuildingType.SHIPYARD, 1)); // refunds 25 METAL, 10 COMPONENTS: a furnace
        days(5);
        assertEquals(hub.name + " is stuck again, and Earth can't send more. Demolishing buildings for their refunds"
            + " could pay for a new one.", messages(EventKind.COLONY_STUCK).get(1));
    }

    @Test void saveWhileOnTheWay_playsOnTheSame() throws Exception {
        days(7);
        World back = SaveFile.fromJson(SaveFile.toJson(w));
        Simulator other = new Simulator();
        for (int i = 0; i < 10; i++) { sim.advance(w); other.advance(back); }
        assertEquals(SaveFile.toJson(w), SaveFile.toJson(back));
        assertEquals(1, messages(EventKind.AID_ARRIVED).size());
    }
}
