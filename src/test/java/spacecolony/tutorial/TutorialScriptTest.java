package spacecolony.tutorial;

import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import spacecolony.engine.Engine;
import spacecolony.engine.Selection;
import spacecolony.engine.Speed;
import spacecolony.sim.BuildingType;
import spacecolony.sim.Road;
import spacecolony.sim.World;
import spacecolony.sim.commands.BuildBuildingCommand;
import spacecolony.sim.commands.QueueResearchCommand;
import spacecolony.testutil.Edt;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Walks the whole tutorial headless, doing what the UI would do at each step.
 */
class TutorialScriptTest {
    /** Every bold label in the card text; TutorialTargetsTest checks these against the real UI. */
    static final Set<String> LABELS = Set.of("Earth Hub", "1×", "16×", "Pump", "Farm", "Power", "Habitat", "Mine", "Lab",
        "R", "Tech", "Metalworking", "Goals", "Keep playing", "Main menu");

    private static TutorialContext ctx(Engine e) {
        return new TutorialContext(e.world(), e.speed(), e.selection(), e.view());
    }

    @Test void scenario_hasEventsOff_andTimeToRead() {
        World w = TutorialScenario.world();
        assertFalse(w.randomEventsEnabled);
        assertTrue(w.findSite(TutorialScript.HUB).buildings.isEmpty(), "the player places everything");
        assertEquals(TutorialScenario.TUTORIAL_SEED, w.seed);
        for (int i = 0; i < 120; i++) new spacecolony.sim.Simulator().advance(w);
        assertTrue(w.findSite(TutorialScript.HUB).population >= 40, "a slow reader loses nobody");
    }

    @Test void fullWalkthrough() throws Exception {
        Edt.run(() -> {
            Engine e = new Engine(TutorialScenario.world());
            TutorialProgress p = new TutorialProgress(TutorialScript.steps());
            assertEquals("welcome", p.current().id());
            p.next();
            assertStep(p, e, "road");
            p.next();
            assertStep(p, e, "start-clock");
            e.setSpeed(Speed.X1);
            assertStep(p, e, "build-pump");
            build(e, BuildingType.WATER_PUMP);
            assertStep(p, e, "build-farm");
            build(e, BuildingType.FARM);
            assertStep(p, e, "build-power");
            build(e, BuildingType.POWER_PLANT);
            assertStep(p, e, "select-hub");
            e.setSelection(Selection.site(TutorialScript.HUB));
            assertStep(p, e, "read-dock");
            p.next();
            assertStep(p, e, "build-habitat");
            build(e, BuildingType.HABITAT);
            assertStep(p, e, "foothold");
            for (int i = 0; i < 60 && e.world().chapter == Road.Chapter.FOOTHOLD; i++) e.tick();
            assertStep(p, e, "build-mine");
            build(e, BuildingType.MINE);
            assertStep(p, e, "build-lab");
            build(e, BuildingType.RESEARCH_LAB);
            assertStep(p, e, "research");
            e.enqueue(new QueueResearchCommand("metalworking"));
            e.tick();
            assertStep(p, e, "goals");
            p.next();
            assertEquals("finish", p.current().id());
            assertTrue(p.onLastStep());
        });
    }

    @Test void workingAhead_skipsDoneSteps() throws Exception {
        Edt.run(() -> {
            Engine e = new Engine(TutorialScenario.world());
            TutorialProgress p = new TutorialProgress(TutorialScript.steps());
            p.next();
            p.next();
            e.setSpeed(Speed.X1);
            build(e, BuildingType.FARM);
            assertStep(p, e, "build-pump");
            build(e, BuildingType.WATER_PUMP);
            assertStep(p, e, "build-power");
        });
    }

    private static void build(Engine e, BuildingType type) {
        e.enqueue(new BuildBuildingCommand(TutorialScript.HUB, type));
        e.tick();
        assertTrue(e.world().findSite(TutorialScript.HUB).buildings.stream().anyMatch(b -> b.type == type), "no " + type);
    }

    @Test void boldLabels_areAllKnown() {
        Pattern bold = Pattern.compile("<b>(.*?)</b>");
        for (TutorialStep s : TutorialScript.steps()) {
            Matcher m = bold.matcher(s.html());
            while (m.find()) assertTrue(LABELS.contains(m.group(1)), s.id() + ": unknown label " + m.group(1));
        }
    }

    private static void assertStep(TutorialProgress p, Engine e, String id) {
        p.update(ctx(e));
        assertEquals(id, p.current().id());
    }
}
