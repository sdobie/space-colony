package spacecolony.ui;

import java.util.Map;
import org.junit.jupiter.api.Test;
import spacecolony.engine.Engine;
import spacecolony.engine.Selection;
import spacecolony.sim.Resource;
import spacecolony.sim.Route;
import spacecolony.sim.Ship;
import spacecolony.sim.ShipClass;
import spacecolony.sim.ShipState;
import spacecolony.sim.Site;
import spacecolony.sim.World;
import spacecolony.testutil.Edt;
import spacecolony.world.WorldGenerator;
import static org.junit.jupiter.api.Assertions.*;
import static spacecolony.ui.PanelSmokeTest.allText;
import static spacecolony.ui.PanelSmokeTest.buttonTexts;
import static spacecolony.ui.PanelSmokeTest.paintToImage;

/** Plan 12 §5.5: routes on ship cards, in the detail panel and on the map. */
class RouteUiTest {
    private static World worldWithRoute() {
        World w = WorldGenerator.generate(1L);
        Site mars = new Site("site-mars", "Mars Base", "mars", 0, 0, 100);
        w.findBody("mars").sites.add(mars);
        Ship s = new Ship("h", "Mule", ShipClass.HAULER, "site-earth-hub");
        s.route = new Route("site-earth-hub", "site-mars", Map.of(Resource.WATER, 30.0), Map.of(), Route.LeaveRule.WHEN_FULL);
        s.tripsCompleted = 2;
        w.ships.add(s);
        return w;
    }

    @Test void shipCard_saysRouteWaitAndHalt() {
        World w = worldWithRoute();
        Ship s = w.findShip("h");
        assertEquals("↻ Docked at Earth Hub", ColonyListPanel.shipStatusText(w, s));
        assertEquals("Earth Hub ⇄ Mars Base", ColonyListPanel.routeText(w, s));
        spacecolony.sim.phases.TransitPhase.startLoading(w, s);
        assertEquals("↻ Loading for Mars Base", ColonyListPanel.shipStatusText(w, s));
        s.fuelWaitDays = 2;
        s.setTank(Resource.HYDROGEN, 3.0);
        int need = (int) Math.ceil(spacecolony.sim.phases.TransitPhase.routeFuelNeed(w, s));
        assertTrue(need > 3);
        assertEquals("↻ waiting for fuel 3 / " + need, ColonyListPanel.shipStatusText(w, s));
        s.routeHalt = "not at Mars Base";
        assertEquals("↻ halted: not at Mars Base", ColonyListPanel.shipStatusText(w, s));
    }

    @Test void detailLines() {
        World w = worldWithRoute();
        assertEquals(java.util.List.of("Earth Hub ⇄ Mars Base", "Out: 30 WATER", "Back: nothing",
            "Leaves when the load is aboard", "2 round trips · now outbound to Mars Base"),
            DetailPanel.routeLines(w, w.findShip("h")));
    }

    @Test void detailPanel_waitingForFuel_canStopOrEdit_noResume() throws Exception {
        Edt.run(() -> {
            World w = worldWithRoute();
            Ship s = w.findShip("h");
            spacecolony.sim.phases.TransitPhase.startLoading(w, s);
            s.fuelWaitDays = 1;
            Engine engine = new Engine(w);
            DetailPanel p = new DetailPanel(engine);
            engine.setSelection(Selection.ship("h"));
            p.setSize(330, 700);
            paintToImage(p, 330, 700);
            assertTrue(allText(p).contains("Waiting for fuel at Earth Hub: 0 of ≈"), allText(p));
            var buttons = buttonTexts(p);
            assertTrue(buttons.containsAll(java.util.List.of("Stop route", "Edit route...")), buttons.toString());
            assertFalse(buttons.contains("Resume"), buttons.toString());
            assertTrue(spacecolony.ui.dialogs.DispatchShipDialog.canEditRoute(s));
        });
    }

    @Test void detailPanel_routeButtons() throws Exception {
        Edt.run(() -> {
            World w = worldWithRoute();
            Ship s = w.findShip("h");
            s.routeHalt = "not at Mars Base";
            Engine engine = new Engine(w);
            DetailPanel p = new DetailPanel(engine);
            engine.setSelection(Selection.ship("h"));
            p.setSize(330, 700);
            paintToImage(p, 330, 700);
            String text = allText(p);
            assertTrue(text.contains("Supply route"), text);
            assertTrue(text.contains("Halted: not at Mars Base"), text);
            var buttons = buttonTexts(p);
            assertTrue(buttons.containsAll(java.util.List.of("Stop route", "Resume", "Edit route...")), buttons.toString());
            assertFalse(buttons.contains("Dispatch..."), buttons.toString());
        });
    }

    @Test void systemMap_drawsTheRoute_withATooltip() throws Exception {
        Edt.run(() -> {
            World w = worldWithRoute();
            Engine engine = new Engine(w);
            SystemMapPanel p = new SystemMapPanel(engine);
            p.setSize(900, 700);
            paintToImage(p, 900, 700);
            assertEquals(1, p.routes().size());
            SystemMapPanel.RouteSegment r = p.routes().get(0);
            int mx = (r.x1() + r.x2()) / 2, my = (r.y1() + r.y2()) / 2;
            assertSame(r, p.routeAt(mx, my));
            assertEquals("Mule's supply route: Earth Hub ⇄ Mars Base", p.routeTip(w.findShip("h")));
            w.findShip("h").fuelWaitDays = 1;
            assertEquals("Mule's supply route: Earth Hub ⇄ Mars Base (waiting for fuel)", p.routeTip(w.findShip("h")));
        });
    }

    @Test void routeStatus_whileFlying() {
        World w = worldWithRoute();
        Ship s = w.findShip("h");
        s.state = ShipState.IN_TRANSIT;
        s.currentSiteId = null;
        s.transit = new spacecolony.sim.Transit("site-earth-hub", "site-mars", 0, 12, Map.of());
        assertEquals("↻ → Mars Base · 12d", ColonyListPanel.shipStatusText(w, s));
    }
}
