package spacecolony.ui.dialogs;

import java.util.Map;
import org.junit.jupiter.api.Test;
import spacecolony.sim.Resource;
import spacecolony.sim.Route;
import spacecolony.sim.Ship;
import spacecolony.sim.ShipClass;
import spacecolony.sim.Site;
import spacecolony.sim.World;
import spacecolony.sim.commands.DispatchShipCommand;
import spacecolony.sim.commands.SetRouteCommand;
import spacecolony.sim.commands.StopRouteCommand;
import spacecolony.testutil.Edt;
import spacecolony.world.WorldGenerator;
import static org.junit.jupiter.api.Assertions.*;

/** Plan 12 §5.5: the dispatch form's "Repeat as a supply route". */
class DispatchRouteFormTest {
    private final World w = WorldGenerator.generate(1L);
    private final Ship h = new Ship("h", "Mule", ShipClass.HAULER, "site-earth-hub");

    DispatchRouteFormTest() {
        w.findBody("mars").sites.add(new Site("site-mars", "Mars Base", "mars", 0, 0, 100));
        w.ships.add(h);
        w.findSite("site-earth-hub").stockpile.put(Resource.HYDROGEN, 1000.0);
    }

    private DispatchShipDialog.Form form(Ship s) {
        return new DispatchShipDialog.Form(w, s, DispatchShipDialog.destinations(w, s));
    }

    @Test void routeBox_onlyForHaulersAndTankers() throws Exception {
        Edt.run(() -> {
            assertTrue(DispatchShipDialog.canRoute(h));
            assertFalse(DispatchShipDialog.canRoute(new Ship("c", "Ark", ShipClass.COLONIZER, "site-earth-hub")));
            DispatchShipDialog.Form f = form(h);
            assertFalse(f.route.isSelected());
            assertFalse(f.leave.isEnabled());
            assertFalse(f.back.get(Resource.ICE).isEnabled());
            f.route.doClick();
            assertTrue(f.leave.isEnabled());
            assertTrue(f.back.get(Resource.ICE).isEnabled());
        });
    }

    @Test void ticked_sendsSetRoute() throws Exception {
        Edt.run(() -> {
            DispatchShipDialog.Form f = form(h);
            f.dest.setSelectedItem("site-mars");
            f.route.doClick();
            f.send.get(Resource.WATER).setText("30");
            f.back.get(Resource.ICE).setText("10");
            f.leave.setSelectedItem(DispatchShipDialog.LEAVE_AFTER_5);
            assertTrue(f.fuelLine.getText().startsWith("<html>Round trip ≈"), f.fuelLine.getText());
            var o = f.outcome(w);
            assertNull(o.error());
            assertEquals(java.util.List.of(new SetRouteCommand("h", "site-mars", Map.of(Resource.WATER, 30.0),
                Map.of(Resource.ICE, 10.0), Route.LeaveRule.AFTER_5_DAYS)), o.commands());
        });
    }

    @Test void fuelLine_showsBurnAgainstWhatHomeMakes_andFollowsTyping() throws Exception {
        Edt.run(() -> {
            Site hub = w.findSite("site-earth-hub");
            DispatchShipDialog.Form f = form(h);
            f.dest.setSelectedItem("site-mars");
            f.route.doClick();
            String empty = f.fuelLine.getText();
            f.send.get(Resource.WATER).setText("100");
            String loaded = f.fuelLine.getText();
            assertNotEquals(empty, loaded, "typing a load updates the line");
            assertTrue(loaded.matches("<html>Round trip ≈\\d+ fuel every ≈\\d+ days, about \\d\\.\\d a day\\.<br>Earth Hub made 0\\.0 yesterday\\.</html>"), loaded);
            assertEquals(DispatchShipDialog.FUEL_SHORT, f.fuelLine.getForeground());
            assertNotNull(f.fuelLine.getToolTipText());

            hub.stockpile.put(Resource.BIOMASS, 500.0);
            hub.addBuilding(new spacecolony.sim.Building(spacecolony.sim.BuildingType.FUEL_PLANT, 4));
            hub.addBuilding(new spacecolony.sim.Building(spacecolony.sim.BuildingType.POWER_PLANT, 3));
            f.sync(w);
            assertTrue(f.fuelLine.getText().contains("Earth Hub made 4.0 yesterday"), f.fuelLine.getText());
            assertEquals(spacecolony.ui.UiColors.FOREGROUND_DIM, f.fuelLine.getForeground());
            assertNull(f.fuelLine.getToolTipText());
        });
    }

    @Test void edit_whileWaitingForFuel_worksIfAffordable_elseKeepsTheRoute() throws Exception {
        Edt.run(() -> {
            h.route = new Route("site-earth-hub", "site-mars", Map.of(Resource.WATER, 100.0), Map.of(), Route.LeaveRule.WHEN_FULL);
            spacecolony.sim.phases.TransitPhase.startLoading(w, h);
            h.fuelWaitDays = 2;
            assertEquals(2, form(h).outcome(w).commands().size());
            w.findSite("site-earth-hub").stockpile.put(Resource.HYDROGEN, 1.0);
            var o = form(h).outcome(w);
            assertEquals("Not enough fuel", o.title());
            assertTrue(o.commands().isEmpty(), "a refused edit leaves the old route alone");
        });
    }

    @Test void unticked_sendsAPlainDispatch() throws Exception {
        Edt.run(() -> {
            DispatchShipDialog.Form f = form(h);
            f.dest.setSelectedItem("site-mars");
            f.send.get(Resource.WATER).setText("30");
            var o = f.outcome(w);
            assertEquals(java.util.List.of(new DispatchShipCommand("h", "site-mars", Map.of(Resource.WATER, 30.0))), o.commands());
        });
    }

    @Test void routeToItsOwnColony_isRefused() throws Exception {
        Edt.run(() -> {
            DispatchShipDialog.Form f = form(h);
            f.dest.setSelectedItem("site-earth-hub");
            f.route.doClick();
            var o = f.outcome(w);
            assertEquals("Pick another colony for the far end of the route.", o.error());
        });
    }

    @Test void edit_stopsTheOldRouteFirst_onlyAtHome() throws Exception {
        Edt.run(() -> {
            h.route = new Route("site-earth-hub", "site-mars", Map.of(Resource.WATER, 30.0), Map.of(), Route.LeaveRule.WHEN_FULL);
            DispatchShipDialog.Form f = form(h);
            assertTrue(f.route.isSelected(), "prefilled");
            assertEquals("30", f.send.get(Resource.WATER).getText());
            f.send.get(Resource.WATER).setText("40");
            var o = f.outcome(w);
            assertEquals(2, o.commands().size());
            assertEquals(new StopRouteCommand("h"), o.commands().get(0));
            h.currentSiteId = "site-mars";
            assertEquals(DispatchShipDialog.EDIT_WHEN_HOME + ".", form(h).outcome(w).error());
        });
    }
}
