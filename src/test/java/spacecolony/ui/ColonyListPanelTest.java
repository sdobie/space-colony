package spacecolony.ui;

import java.awt.Component;
import java.awt.Container;
import java.awt.event.InputEvent;
import java.awt.event.MouseEvent;
import org.junit.jupiter.api.Test;
import spacecolony.engine.Engine;
import spacecolony.engine.Selection;
import spacecolony.sim.BuildingType;
import spacecolony.sim.Resource;
import spacecolony.sim.Ship;
import spacecolony.sim.ShipClass;
import spacecolony.sim.ShipState;
import spacecolony.sim.Simulator;
import spacecolony.sim.Site;
import spacecolony.sim.Transit;
import spacecolony.sim.World;
import spacecolony.testutil.Edt;
import spacecolony.world.WorldGenerator;
import static org.junit.jupiter.api.Assertions.*;

class ColonyListPanelTest {
    @Test
    void pressingAColonyCardSelectsThatColony() throws Exception {
        Edt.run(() -> {
            Engine engine = new Engine(earth());
            ColonyListPanel p = new ColonyListPanel(engine);
            p.setSize(260, 600);
            p.doLayout();
            Component card = named(p, ColonyListPanel.cardName("site-earth-hub"));
            assertNotNull(card, "no card for Earth Hub");
            card.dispatchEvent(new MouseEvent(card, MouseEvent.MOUSE_PRESSED, 0L, InputEvent.BUTTON1_DOWN_MASK,
                10, 10, 1, false, MouseEvent.BUTTON1));
            assertEquals(Selection.site("site-earth-hub"), engine.selection());
        });
    }

    private static Component named(Container root, String name) {
        for (Component c : root.getComponents()) {
            if (name.equals(c.getName())) return c;
            if (c instanceof Container inner && named(inner, name) instanceof Component found) return found;
        }
        return null;
    }

    private static World earth() {
        World w = WorldGenerator.generate(42L);
        w.randomEventsEnabled = false;
        return w;
    }

    @Test
    void healthyColonyIsPlain() {
        World w = earth();
        new Simulator().advance(w);
        assertEquals(UiColors.FOREGROUND, ColonyListPanel.rowColor(w.findSite("site-earth-hub")));
    }

    @Test
    void noFoodIsRed() {
        World w = earth();
        w.findSite("site-earth-hub").stockpile.put(Resource.FOOD, 0.0);
        assertEquals(UiColors.ERROR, ColonyListPanel.rowColor(w.findSite("site-earth-hub")));
    }

    @Test
    void waterRunningOutIsAmber() {
        World w = earth();
        Site hub = w.findSite("site-earth-hub");
        hub.stockpile.put(Resource.WATER, 4.0);   // -0.8 a day: 5 days
        new Simulator().advance(w);
        assertEquals(UiColors.WARNING, ColonyListPanel.rowColor(hub));
    }

    @Test
    void daysLeft_shownWhenFallingWithin99Days() {
        World w = earth();
        Site hub = w.findSite("site-earth-hub");
        assertTrue(ColonyListPanel.daysLeft(hub, Resource.WATER).isEmpty(), "no day yet");
        hub.stockpile.put(Resource.WATER, 30.0);   // -0.8 a day
        new Simulator().advance(w);
        assertEquals(37, ColonyListPanel.daysLeft(hub, Resource.WATER).getAsInt());
        assertEquals("WATER 29 / 1000, empty in 37 days", ColonyListPanel.gaugeTip(hub, Resource.WATER));
        hub.stockpile.put(Resource.WATER, 500.0);
        new Simulator().advance(w);
        assertTrue(ColonyListPanel.daysLeft(hub, Resource.WATER).isEmpty(), "over 99 days");
        hub.stockpile.put(Resource.WATER, 0.0);
        new Simulator().advance(w);
        assertEquals(0, ColonyListPanel.daysLeft(hub, Resource.WATER).getAsInt());
    }

    @Test
    void daysLeftColours() {
        assertEquals(UiColors.FOREGROUND_DIM, ColonyListPanel.daysLeftColor(45));
        assertEquals(UiColors.WARNING, ColonyListPanel.daysLeftColor(30));
        assertEquals(UiColors.WARNING, ColonyListPanel.daysLeftColor(11));
        assertEquals(UiColors.ERROR, ColonyListPanel.daysLeftColor(10));
        assertEquals(UiColors.ERROR, ColonyListPanel.daysLeftColor(0));
    }

    @Test
    void starvedBuildingIsAmber() {
        World w = earth();
        Site hub = w.findSite("site-earth-hub");
        hub.stockpile.put(Resource.BIOMASS, 0.0);
        new Simulator().advance(w);
        assertTrue(hub.buildings.stream().anyMatch(b -> b.type == BuildingType.FARM));
        assertEquals(UiColors.WARNING, ColonyListPanel.rowColor(hub));
    }

    /** Plan 14 §5: a colony declared stuck is amber on its card and explained in its panel. */
    @Test
    void stuckColonyIsAmber_andItsPanelSaysWhatToDo() throws Exception {
        World w = earth();
        Site hub = w.findSite("site-earth-hub");
        new Simulator().advance(w);
        hub.stuckDays = 4;
        assertEquals(UiColors.FOREGROUND, ColonyListPanel.rowColor(hub));
        hub.stuckDays = 5;
        w.aidUsed = true;
        w.aidArrivesTick = w.tick + 3;
        assertEquals(UiColors.WARNING, ColonyListPanel.rowColor(hub));
        Edt.run(() -> {
            Engine engine = new Engine(w);
            engine.setSelection(Selection.site(hub.id));
            assertTrue(labels(new DetailPanel(engine)).contains("Earth is sending emergency supplies, due in 3 days."));
        });
    }

    private static String labels(java.awt.Container c) {
        StringBuilder sb = new StringBuilder();
        for (Component k : c.getComponents()) {
            if (k instanceof javax.swing.JLabel l) sb.append(l.getText()).append('\n');
            if (k instanceof java.awt.Container kc) sb.append(labels(kc));
        }
        return sb.toString();
    }

    @Test
    void shipStatusSaysWhereTheShipIsOrIsHeaded() {
        World w = earth();
        Ship s = new Ship("x1", "Mule", ShipClass.HAULER, "site-earth-hub");
        assertEquals("Docked at Earth Hub", ColonyListPanel.shipStatusText(w, s));

        s.state = ShipState.LOADING;
        s.transit = new Transit("site-earth-hub", null, "mars", w.tick, Transit.PENDING_ARRIVAL_TICK, Transit.snapshot(s.cargo));
        assertEquals("Loading for Mars", ColonyListPanel.shipStatusText(w, s));

        s.state = ShipState.IN_TRANSIT;
        s.currentSiteId = null;
        s.transit = new Transit("site-earth-hub", null, "mars", w.tick, w.tick + 12, Transit.snapshot(s.cargo));
        assertEquals("→ Mars · 12d", ColonyListPanel.shipStatusText(w, s));

        s.state = ShipState.IDLE;
        s.transit = null;
        s.orbitingBodyId = "mars";
        assertEquals("Orbiting Mars", ColonyListPanel.shipStatusText(w, s));
    }

    @Test
    void empireTotalsSumEveryColony() {
        World w = earth();
        new Simulator().advance(w);
        Site hub = w.findSite("site-earth-hub");
        var t = ColonyListPanel.EmpireTotals.of(w);
        assertEquals(hub.population, t.population());
        assertEquals(hub.stockpile.get(Resource.FOOD), t.stock().get(Resource.FOOD), 1e-9);
        assertEquals(hub.lastDay.net(Resource.WATER), t.net().get(Resource.WATER), 1e-9);
    }

    @Test
    void compactFiguresFitATile() {
        assertEquals("212", ColonyListPanel.compact(212.4));
        assertEquals("1.2k", ColonyListPanel.compact(1234));
        assertEquals("12k", ColonyListPanel.compact(12_345));
    }
}
