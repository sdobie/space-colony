package spacecolony.engine;

import java.util.EnumSet;
import java.util.Set;
import org.junit.jupiter.api.Test;
import spacecolony.sim.Event;
import spacecolony.sim.EventKind;
import spacecolony.sim.EventSeverity;
import spacecolony.sim.Resource;
import spacecolony.sim.World;
import spacecolony.testutil.Edt;
import spacecolony.world.WorldGenerator;
import static org.junit.jupiter.api.Assertions.*;

/** Plan 12 §4.3: chosen events stop the clock and say why. */
class AutoPauseTest {
    private static Engine engineRunningShortOfWater(Set<AutoPauseGroup> groups) {
        World w = WorldGenerator.generate(1L);
        w.randomEventsEnabled = false;
        w.findSite("site-earth-hub").stockpile.put(Resource.WATER, 4.0);
        Engine e = new Engine(w);
        e.autoPause().setGroups(groups);
        e.setSpeed(Speed.X4);
        return e;
    }

    @Test void supplyWarning_pausesWithTheReason() throws Exception {
        Edt.run(() -> {
            Engine e = engineRunningShortOfWater(AutoPauseGroup.DEFAULTS);
            e.tick();
            assertEquals(Speed.PAUSED, e.speed());
            assertTrue(e.autoPause().reason().startsWith("Earth Hub runs out of WATER in "), e.autoPause().reason());
            e.setSpeed(Speed.X1);
            assertNull(e.autoPause().reason(), "picking a speed clears the reason");
        });
    }

    @Test void groupOff_doesntPause() throws Exception {
        Edt.run(() -> {
            Engine e = engineRunningShortOfWater(EnumSet.of(AutoPauseGroup.DISASTER));
            e.tick();
            assertEquals(Speed.X4, e.speed());
            assertNull(e.autoPause().reason());
        });
    }

    @Test void runNTicks_neverPauses() throws Exception {
        Edt.run(() -> {
            Engine e = engineRunningShortOfWater(AutoPauseGroup.DEFAULTS);
            e.setSpeed(Speed.PAUSED);
            e.advanceSilently(3);
            assertNull(e.autoPause().reason());
        });
    }

    @Test void whilePaused_stepDoesntRecordAReason() throws Exception {
        Edt.run(() -> {
            Engine e = engineRunningShortOfWater(AutoPauseGroup.DEFAULTS);
            e.setSpeed(Speed.PAUSED);
            e.step();
            assertNull(e.autoPause().reason());
        });
    }

    @Test void groupsCoverTheirKinds() {
        assertTrue(AutoPauseGroup.SHORTAGE.covers(EventKind.SUPPLY_WARNING));
        for (EventKind k : EnumSet.of(EventKind.METEOR_STRIKE, EventKind.SOLAR_FLARE, EventKind.EQUIPMENT_FAILURE,
                EventKind.DISEASE_OUTBREAK, EventKind.ROUTE_HALTED, EventKind.SHIP_OUT_OF_FUEL,
                EventKind.COLONY_STUCK))
            assertTrue(AutoPauseGroup.DISASTER.covers(k), k.name());
        for (EventKind k : EnumSet.of(EventKind.SHIP_ARRIVED, EventKind.BUILDING_COMPLETED, EventKind.SHIP_COMPLETED,
                EventKind.RESEARCH_COMPLETED, EventKind.GOAL_ACHIEVED))
            assertTrue(AutoPauseGroup.FINISHED.covers(k), k.name());
        assertFalse(AutoPauseGroup.DISASTER.covers(EventKind.SHIP_ARRIVED));
        assertEquals(EnumSet.of(AutoPauseGroup.SHORTAGE, AutoPauseGroup.DISASTER), AutoPauseGroup.DEFAULTS);
    }

    @Test void trigger_picksTheFirstCoveredEvent() {
        AutoPause p = new AutoPause();
        p.setGroups(EnumSet.of(AutoPauseGroup.FINISHED));
        Event a = new Event(1, EventSeverity.WARNING, EventKind.METEOR_STRIKE, "boom", null, null, null);
        Event b = new Event(1, EventSeverity.INFO, EventKind.SHIP_ARRIVED, "arrived", null, null, null);
        assertSame(b, p.trigger(java.util.List.of(a, b)));
        assertNull(p.trigger(java.util.List.of(a)));
    }
}
