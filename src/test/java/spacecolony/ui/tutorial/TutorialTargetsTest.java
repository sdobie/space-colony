package spacecolony.ui.tutorial;

import spacecolony.sim.Worlds;
import java.awt.Component;
import java.awt.GraphicsEnvironment;
import java.awt.Point;
import java.awt.event.InputEvent;
import java.awt.event.MouseEvent;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import javax.swing.AbstractButton;
import javax.swing.JLayeredPane;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import spacecolony.engine.Engine;
import spacecolony.engine.Selection;
import spacecolony.engine.Speed;
import spacecolony.sim.BuildingType;
import spacecolony.sim.Road;
import spacecolony.sim.commands.BuildBuildingCommand;
import spacecolony.sim.commands.QueueResearchCommand;
import spacecolony.testutil.Edt;
import spacecolony.tutorial.TutorialScenario;
import spacecolony.tutorial.TutorialScript;
import spacecolony.ui.ColonyListPanel;
import spacecolony.ui.DetailPanel;
import spacecolony.ui.GameSession;
import spacecolony.ui.SpaceColonyFrame;
import spacecolony.ui.TopBar;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

/** The tutorial on a real game window: every step's highlight finds its button (Plan 6 §5.4). */
class TutorialTargetsTest {
    private Engine engine;
    private SpaceColonyFrame frame;
    private TutorialController tutorial;
    private final AtomicInteger completed = new AtomicInteger();

    @BeforeEach void open() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "needs a display; run under xvfb-run");
        Edt.run(() -> {
            engine = new Engine(TutorialScenario.world());
            frame = new SpaceColonyFrame(engine);
            frame.gameLoop().dispose();
            frame.session().setMode(GameSession.Mode.TUTORIAL);
            frame.setSize(1280, 800);
            frame.setVisible(true);
            tutorial = new TutorialController(frame, engine, completed::incrementAndGet);
        });
        flush();
    }

    @AfterEach void close() throws Exception {
        if (frame != null) Edt.run(() -> { tutorial.dispose(); frame.dispose(); });
    }

    @Test void targetNames_matchTheScriptCopies() {
        assertEquals(TopBar.TARGET_X1, TutorialScript.T_X1);
        assertEquals(TopBar.TARGET_X16, TutorialScript.T_X16);
        assertEquals(TopBar.TARGET_TECH, TutorialScript.T_TECH);
        assertEquals(TopBar.TARGET_GOALS, TutorialScript.T_GOALS);
        assertEquals(ColonyListPanel.TARGET, TutorialScript.T_COLONY_LIST);
        assertEquals(ColonyListPanel.cardName(TutorialScript.HUB), TutorialScript.T_HUB_CARD);
        assertEquals(DetailPanel.TARGET, TutorialScript.T_DETAIL);
        assertEquals(spacecolony.ui.colony.BuildBar.BUTTON_PREFIX, TutorialScript.T_BUILD);
        assertEquals(spacecolony.ui.RoadCard.TARGET, TutorialScript.T_ROAD);
    }

    @Test void everyStep_highlightsItsTarget_withTheLabelTheCardNames() throws Exception {
        expect("welcome", null, null);
        next();
        expect("road", TutorialScript.T_ROAD, null);
        next();
        expect("start-clock", TopBar.TARGET_X1, "1×");
        act(() -> engine.setSpeed(Speed.X1));
        building("build-pump", BuildingType.WATER_PUMP, "Pump");
        building("build-farm", BuildingType.FARM, "Farm");
        expect("build-power", TutorialScript.T_BUILD + BuildingType.POWER_PLANT, "Power");

        // The click still reaches the button under the highlight.
        Edt.run(() -> {
            Component target = tutorial.highlight().target();
            JLayeredPane layers = frame.getLayeredPane();
            Point p = SwingUtilities.convertPoint(target, target.getWidth() / 2, target.getHeight() / 2, layers);
            assertFalse(tutorial.highlight().contains(p.x, p.y));
            assertSame(target, SwingUtilities.getDeepestComponentAt(layers, p.x, p.y));
        });
        building("build-power", BuildingType.POWER_PLANT, "Power");
        expect("select-hub", TutorialScript.T_HUB_CARD, null);
        act(() -> pressHighlightedTarget());
        expect("read-dock", DetailPanel.TARGET, null);
        next();
        building("build-habitat", BuildingType.HABITAT, "Habitat");
        expect("foothold", TopBar.TARGET_X16, "16×");
        act(() -> {
            engine.setSpeed(Speed.X16);
            for (int i = 0; i < 60 && engine.world().chapter == Road.Chapter.FOOTHOLD; i++) engine.tick();
        });
        building("build-mine", BuildingType.MINE, "Mine");
        building("build-lab", BuildingType.RESEARCH_LAB, "Lab");
        expect("research", TopBar.TARGET_TECH, "Tech");
        act(() -> { engine.enqueue(new QueueResearchCommand("metalworking")); engine.tick(); });
        expect("goals", TopBar.TARGET_GOALS, "Goals");
        assertEquals(0, completed.get());
    }

    private void next() throws Exception {
        Edt.run(() -> tutorial.next());
        flush();
    }

    private void building(String step, BuildingType type, String label) throws Exception {
        expect(step, TutorialScript.T_BUILD + type, label);
        act(() -> { engine.enqueue(new BuildBuildingCommand(TutorialScript.HUB, type)); engine.tick(); });
    }

    @Test void nextStep_isOnEveryStep_andAdvancesReadingAndActionSteps() throws Exception {
        for (int i = 0; i < TutorialScript.steps().size() - 1; i++) {
            int index = i;
            Edt.run(() -> {
                assertEquals(index, tutorial.progress().index());
                assertEquals(List.of("Exit tutorial", "Next step"), tutorial.card().buttonLabels());
                AbstractButton next = findButton(tutorial.card(), "Next step");
                assertNotNull(next);
                next.doClick();
            });
            flush();
        }
        Edt.run(() -> assertTrue(tutorial.progress().onLastStep()));
    }

    private static AbstractButton findButton(java.awt.Container c, String text) {
        for (Component k : c.getComponents()) {
            if (k instanceof AbstractButton b && text.equals(b.getText())) return b;
            if (k instanceof java.awt.Container kc) {
                AbstractButton hit = findButton(kc, text);
                if (hit != null) return hit;
            }
        }
        return null;
    }

    @Test void lastStep_marksComplete_andKeepPlayingEndsTutorialMode() throws Exception {
        Edt.run(() -> { for (int i = 0; i < TutorialScript.steps().size() - 1; i++) tutorial.skip(); });
        flush();
        Edt.run(() -> {
            assertTrue(tutorial.progress().onLastStep());
            assertEquals(1, completed.get());
            assertEquals(List.of("Main menu", "Keep playing"), tutorial.card().buttonLabels());
            tutorial.keepPlaying();
            engine.tick();
            assertTrue(engine.world().randomEventsEnabled);
            assertEquals(GameSession.Mode.NORMAL, frame.session().mode());
            assertFalse(tutorial.active());
            assertNull(tutorial.card().getParent());
        });
        assertEquals(1, completed.get());
    }

    @Test void newGameFromFileMenu_endsTheTutorial() throws Exception {
        Edt.run(() -> {
            engine.reset(Worlds.established(3L));
            assertFalse(tutorial.active());
            assertEquals(GameSession.Mode.NORMAL, frame.session().mode());
        });
    }

    /** Presses the mouse on whatever sits under the centre of the highlighted target, as a player would. */
    private void pressHighlightedTarget() {
        Component target = tutorial.highlight().target();
        JLayeredPane layers = frame.getLayeredPane();
        Point p = SwingUtilities.convertPoint(target, target.getWidth() / 2, target.getHeight() / 2, layers);
        Component hit = SwingUtilities.getDeepestComponentAt(layers, p.x, p.y);
        assertSame(target, hit);
        Point q = SwingUtilities.convertPoint(layers, p, hit);
        hit.dispatchEvent(new MouseEvent(hit, MouseEvent.MOUSE_PRESSED, System.currentTimeMillis(),
            InputEvent.BUTTON1_DOWN_MASK, q.x, q.y, 1, false, MouseEvent.BUTTON1));
    }

    private void act(Edt.Body body) throws Exception {
        Edt.run(body);
        flush();
    }

    /** Lets the retarget and panel rebuilds queued with invokeLater run. */
    private static void flush() throws Exception {
        for (int i = 0; i < 3; i++) Edt.run(() -> { });
    }

    private void expect(String step, String targetName, String label) throws Exception {
        Edt.run(() -> {
            assertEquals(step, tutorial.progress().current().id());
            Component t = tutorial.highlight().target();
            if (targetName == null) { assertNull(t); return; }
            assertNotNull(t, step + ": no target " + targetName);
            assertEquals(targetName, t.getName());
            assertTrue(t.isShowing());
            if (label != null) assertEquals(label, ((AbstractButton) t).getText());
            assertTrue(tutorial.card().isShowing());
        });
    }
}
