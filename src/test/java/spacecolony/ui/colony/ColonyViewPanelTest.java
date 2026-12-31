package spacecolony.ui.colony;

import java.awt.Dimension;
import java.awt.GraphicsEnvironment;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseEvent;
import java.util.List;
import javax.swing.JFrame;
import org.junit.jupiter.api.Test;
import spacecolony.engine.Engine;
import spacecolony.engine.EngineEvent.ViewChanged.View;
import spacecolony.engine.Selection;
import spacecolony.sim.Building;
import spacecolony.sim.BuildingType;
import spacecolony.sim.Construction;
import spacecolony.sim.Placement;
import spacecolony.sim.Resource;
import spacecolony.sim.Site;
import spacecolony.sim.commands.BuildBuildingCommand;
import spacecolony.testutil.Edt;
import spacecolony.ui.MainViewPanel;
import spacecolony.voxel.Camera;
import spacecolony.world.WorldGenerator;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

class ColonyViewPanelTest {
    private static final String HUB = "site-earth-hub";
    private Engine engine;
    private ColonyViewPanel view;

    private void open() {
        engine = new Engine(WorldGenerator.generate(4));
        engine.world().randomEventsEnabled = false;
        view = new ColonyViewPanel(engine);
        view.setSize(700, 560);
        view.doLayout();
    }

    private Site hub() { return engine.world().findSite(HUB); }

    /** Looks straight down on a tile, so the middle of the view is over it. */
    private void lookAt(double x, double z) {
        view.setCamera(new Camera(x, 2.5, z, 0, Camera.MAX_PITCH, 30));
        view.draw(700, 560, 0);
    }

    private void mouse(int id, int x, int y, int mods, int button) {
        view.dispatchEvent(new MouseEvent(view, id, 0, mods, x, y, 1, false, button));
    }

    private void click(int mods) {
        mouse(MouseEvent.MOUSE_MOVED, 350, 280, 0, 0);
        mouse(MouseEvent.MOUSE_PRESSED, 350, 280, mods | InputEvent.BUTTON1_DOWN_MASK, MouseEvent.BUTTON1);
        mouse(MouseEvent.MOUSE_RELEASED, 350, 280, mods, MouseEvent.BUTTON1);
    }

    /** Straight to the listener: only a focused component in a window gets dispatched key events. */
    private void key(int code) {
        KeyEvent e = new KeyEvent(view, KeyEvent.KEY_PRESSED, 0, 0, code, KeyEvent.CHAR_UNDEFINED);
        for (var l : view.getKeyListeners()) l.keyPressed(e);
    }

    @Test void clickingABuildingSelectsIt_andBareGroundLetsGo() throws Exception {
        Edt.run(() -> {
            open();
            Building home = hub().buildings.get(0);
            lookAt(home.x + 1.5, home.z + 1.5);
            click(0);
            assertEquals(Selection.site(HUB), engine.selection());
            assertEquals(home.id, engine.selectedBuilding());
            view.draw(700, 560, 0);
            assertEquals("Habitat L1", view.hint());
            lookAt(18, 34);
            click(0);
            assertEquals(0, engine.selectedBuilding());
        });
    }

    @Test void pickClickBuild_theOrderWaitsForTheNextDay() throws Exception {
        Edt.run(() -> {
            open();
            lookAt(18, 34);
            view.bar().button(BuildingType.HABITAT).doClick();
            assertEquals(BuildingType.HABITAT, view.picked());
            click(0);
            assertNull(view.picked(), "put away after one");
            BuildBuildingCommand order = (BuildBuildingCommand) engine.queuedCommands().getFirst();
            assertTrue(Math.abs(order.x() - 16.5) <= 1 && Math.abs(order.z() - 32.5) <= 1, order.toString());
            engine.tick();
            assertEquals(order.x(), hub().buildings.get(5).x);
        });
    }

    @Test void shiftClickKeepsPlacing_butNotOnTopOfTheLastOne() throws Exception {
        Edt.run(() -> {
            open();
            lookAt(18, 34);
            view.bar().button(BuildingType.FARM).doClick();
            click(InputEvent.SHIFT_DOWN_MASK);
            assertEquals(BuildingType.FARM, view.picked());
            click(InputEvent.SHIFT_DOWN_MASK);
            assertEquals(1, engine.queuedCommands().size());
            view.draw(700, 560, 0);
            assertEquals("A farm is in the way", view.hint());
        });
    }

    @Test void redGhostGivesPlacementsReason_andAClickDoesNothing() throws Exception {
        Edt.run(() -> {
            open();
            lookAt(35, 33);
            view.bar().button(BuildingType.MINE).doClick();
            click(0);
            view.draw(700, 560, 0);
            assertEquals(Placement.whyNot(engine.world(), hub(), BuildingType.MINE, 33, 31, 0), view.hint());
            assertTrue(engine.queuedCommands().isEmpty());
            assertEquals(BuildingType.MINE, view.picked(), "still in hand to try elsewhere");
        });
    }

    @Test void rTurns_escapeAndRightClickCancel() throws Exception {
        Edt.run(() -> {
            open();
            lookAt(18, 34);
            view.bar().button(BuildingType.FACTORY).doClick();
            key(KeyEvent.VK_R);
            assertEquals(1, view.turn());
            click(0);
            assertEquals(1, ((BuildBuildingCommand) engine.queuedCommands().getFirst()).turn());
            view.pick(BuildingType.FARM);
            assertEquals(0, view.turn());
            key(KeyEvent.VK_ESCAPE);
            assertNull(view.picked());
            view.pick(BuildingType.FARM);
            mouse(MouseEvent.MOUSE_PRESSED, 300, 200, InputEvent.BUTTON3_DOWN_MASK, MouseEvent.BUTTON3);
            mouse(MouseEvent.MOUSE_RELEASED, 300, 200, 0, MouseEvent.BUTTON3);
            assertNull(view.picked());
            assertFalse(view.bar().button(BuildingType.FARM).isSelected());
        });
    }

    @Test void draggingMovesTheCameraAndPlacesNothing() throws Exception {
        Edt.run(() -> {
            open();
            lookAt(18, 34);
            view.pick(BuildingType.FARM);
            Camera before = view.camera();
            mouse(MouseEvent.MOUSE_PRESSED, 300, 200, InputEvent.BUTTON1_DOWN_MASK, MouseEvent.BUTTON1);
            mouse(MouseEvent.MOUSE_DRAGGED, 260, 200, InputEvent.BUTTON1_DOWN_MASK, MouseEvent.BUTTON1);
            mouse(MouseEvent.MOUSE_RELEASED, 260, 200, 0, MouseEvent.BUTTON1);
            assertTrue(view.camera().x() > before.x());
            assertTrue(engine.queuedCommands().isEmpty());
        });
    }

    @Test void theBarGreysOutWhatYouCantAfford_countingTodaysOrders() throws Exception {
        Edt.run(() -> {
            open();
            hub().stockpile.put(Resource.METAL, 30.0);
            engine.tick();
            assertTrue(view.bar().button(BuildingType.FARM).isEnabled());
            assertFalse(view.bar().button(BuildingType.SHIPYARD).isEnabled());
            assertEquals(Construction.whyNotBuild(hub(), BuildingType.SHIPYARD),
                view.bar().button(BuildingType.SHIPYARD).getAccessibleContext().getAccessibleDescription());
            var spot = Placement.bestSpot(engine.world(), hub(), BuildingType.HABITAT);
            assertTrue(view.place(BuildingType.HABITAT, spot.x(), spot.z(), spot.turn(), false));
            assertFalse(view.bar().button(BuildingType.FARM).isEnabled(), "25 of the 30 METAL is spoken for");
        });
    }

    @Test void hoveringTheBarShowsTheForecast_andWhyNot() throws Exception {
        Edt.run(() -> {
            open();
            hub().stockpile.put(Resource.METAL, 8.0);
            var button = view.bar().button(BuildingType.FARM);
            button.dispatchEvent(new MouseEvent(button, MouseEvent.MOUSE_ENTERED, 0, 0, 5, 5, 0, false));
            assertTrue(view.cardShown());
            String text = view.cardText();
            assertTrue(text.contains("Grows food from biomass"), text);
            assertTrue(text.contains("At Earth Hub, once built, per day"), text);
            assertTrue(text.contains("3 days, ready in about 4"), text);
            assertTrue(text.contains("4 × 4 tiles"), text);
            assertTrue(text.contains("Need 7 more METAL (have 8 of 15)"), text);
            button.dispatchEvent(new MouseEvent(button, MouseEvent.MOUSE_EXITED, 0, 0, 5, 5, 0, false));
            assertFalse(view.cardShown());
        });
    }

    @Test void aNewWorldStartsAfresh() throws Exception {
        Edt.run(() -> {
            open();
            view.pick(BuildingType.FARM);
            engine.setView(View.SYSTEM_MAP);
            engine.reset(WorldGenerator.generate(9));
            assertNull(view.picked());
            assertEquals(View.COLONY_VIEW, engine.view());
            assertNotNull(view.draw(300, 200, .1));
        });
    }

    @Test void drawsOnlyWhileItCanBeSeen_andSelectingAColonyOpensIt() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless());
        JFrame[] f = new JFrame[1];
        MainViewPanel[] main = new MainViewPanel[1];
        Edt.run(() -> {
            engine = new Engine(WorldGenerator.generate(4));
            main[0] = new MainViewPanel(engine);
            f[0] = new JFrame();
            main[0].setPreferredSize(new Dimension(400, 300));
            f[0].add(main[0]);
            f[0].pack();
            f[0].setVisible(true);
        });
        view = main[0].colonyView();
        try {
            int from = view.frames();
            for (int i = 0; i < 100 && view.frames() < from + 5; i++) Thread.sleep(50);
            assertTrue(view.frames() >= from + 5, "draws by itself");
            Edt.run(() -> engine.setView(View.SYSTEM_MAP));
            Thread.sleep(300);
            int hidden = view.frames();
            Thread.sleep(400);
            assertEquals(hidden, view.frames());
            Edt.run(() -> engine.setSelection(Selection.site(HUB)));
            assertEquals(View.COLONY_VIEW, engine.view());
            Edt.run(() -> { engine.setView(View.SYSTEM_MAP); engine.setSelection(Selection.site(HUB)); });
            assertEquals(View.COLONY_VIEW, engine.view(), "even when it was selected already");
        } finally {
            Edt.run(() -> f[0].dispose());
        }
    }

    @Test void theTabsSwitchViews_andPlanetPicksTheColonysPlanet() throws Exception {
        Edt.run(() -> {
            engine = new Engine(WorldGenerator.generate(4));
            MainViewPanel main = new MainViewPanel(engine);
            for (View v : List.of(View.BODY_VIEW, View.SYSTEM_MAP, View.COLONY_VIEW)) {
                tab(main, v).doClick();
                assertEquals(v, engine.view());
                assertTrue(tab(main, v).isSelected());
                if (v == View.BODY_VIEW) assertEquals(Selection.body("earth"), engine.selection());
            }
            assertEquals(Selection.site(HUB), engine.selection());
        });
    }

    private static javax.swing.AbstractButton tab(java.awt.Container c, View v) {
        for (var k : c.getComponents()) {
            if ((MainViewPanel.TAB_PREFIX + v).equals(k.getName())) return (javax.swing.AbstractButton) k;
            if (k instanceof java.awt.Container kc) {
                var hit = tab(kc, v);
                if (hit != null) return hit;
            }
        }
        return null;
    }
}
