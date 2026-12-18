package spacecolony.ui;

import org.junit.jupiter.api.Test;
import spacecolony.engine.Engine;
import spacecolony.engine.Speed;
import spacecolony.sim.GoalCatalog;
import spacecolony.sim.Resource;
import spacecolony.sim.World;
import spacecolony.testutil.Edt;
import spacecolony.world.WorldGenerator;
import static org.junit.jupiter.api.Assertions.*;

/** Plan 12: the top bar's Next goal readout and auto-pause reason. */
class TopBarTest {
    @Test void nextGoal_followsTheChain() {
        World w = WorldGenerator.generate(1L);
        assertEquals("Next: Break Ground", TopBar.nextGoalText(w));
        w.goals.achieved.add("first-building");
        assertEquals("Next: First Light", TopBar.nextGoalText(w));
        GoalCatalog.all().forEach(g -> w.goals.achieved.add(g.id()));
        assertEquals("All goals achieved", TopBar.nextGoalText(w));
    }

    @Test void pauseText_isCut() {
        assertEquals("", TopBar.pauseText(null, 60));
        assertEquals("Paused: Mars Base is out of WATER", TopBar.pauseText("Mars Base is out of WATER", 60));
        String cut = TopBar.pauseText("x".repeat(100), 20);
        assertEquals(20, cut.length());
        assertTrue(cut.endsWith("…"));
    }

    @Test void barShowsNextGoalAndPauseReason() throws Exception {
        Edt.run(() -> {
            World w = WorldGenerator.generate(1L);
            w.randomEventsEnabled = false;
            w.findSite("site-earth-hub").stockpile.put(Resource.WATER, 4.0);
            Engine engine = new Engine(w);
            engine.autoPause().setGroups(spacecolony.engine.AutoPauseGroup.DEFAULTS);
            TopBar bar = new TopBar(engine);
            assertEquals("Next: Break Ground", bar.nextGoalText());
            assertEquals(TopBar.TARGET_NEXT_GOAL, bar.nextGoalButton().getName());
            engine.setSpeed(Speed.X1);
            engine.tick();
            assertTrue(bar.pauseText().startsWith("Paused: Earth Hub runs out of WATER"), bar.pauseText());
            engine.setSpeed(Speed.X1);
            assertEquals("", bar.pauseText());
        });
    }
}
