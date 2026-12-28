package spacecolony.playtest;

import java.awt.Container;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import spacecolony.engine.Engine;
import spacecolony.engine.Selection;
import spacecolony.engine.Speed;
import spacecolony.sim.Building;
import spacecolony.sim.BuildingType;
import spacecolony.sim.Resource;
import spacecolony.sim.Route;
import spacecolony.sim.Ship;
import spacecolony.sim.ShipClass;
import spacecolony.sim.Site;
import spacecolony.sim.commands.SetRouteCommand;
import spacecolony.ui.SpaceColonyFrame;
import spacecolony.ui.dialogs.DispatchShipDialog;
import spacecolony.world.WorldGenerator;

/**
 * Plan 13 screenshots: a route ship waiting for fuel, and the route form's fuel line when the
 * colony makes too little and when it makes enough. Run via {@code ./gradlew routeFuelShot};
 * screenshots land in build/playtest/plan13.
 */
public class RouteFuelDriver {
    public static void main(String[] args) throws Exception {
        PlayTestDriver.out = Path.of(args.length > 0 ? args[0] : "build/playtest/plan13");
        Files.createDirectories(PlayTestDriver.out);
        SpaceColonyFrame[] frame = new SpaceColonyFrame[1];
        Engine[] eng = new Engine[1];
        SwingUtilities.invokeAndWait(() -> {
            Engine engine = new Engine(WorldGenerator.generate(42L));
            eng[0] = engine;
            var w = engine.world();
            w.randomEventsEnabled = false;
            Site hub = w.findSite("site-earth-hub");
            hub.addBuilding(new Building(BuildingType.FUEL_PLANT, 1));
            hub.addBuilding(new Building(BuildingType.POWER_PLANT, 2));
            hub.stockpile.put(Resource.WATER, 500.0);
            hub.stockpile.put(Resource.FOOD, 500.0);
            Site mars = new Site("site-mars", "Mars Base", "mars", 0, 0, 100);
            mars.addBuilding(new Building(BuildingType.HABITAT, 1));
            w.findBody("mars").sites.add(mars);
            w.ships.add(new Ship("mule", "Mule", ShipClass.HAULER, hub.id));
            w.ships.add(new Ship("ox", "Ox", ShipClass.HAULER, hub.id));
            engine.enqueue(new SetRouteCommand("mule", mars.id, Map.of(Resource.WATER, 100.0),
                Map.of(), Route.LeaveRule.WHEN_FULL));
            engine.tick();
            hub.stockpile.put(Resource.HYDROGEN, 20.0);
            for (int i = 0; i < 12; i++) engine.tick();
            engine.setSelection(Selection.ship("mule"));
            frame[0] = new SpaceColonyFrame(engine);
            frame[0].setSize(1400, 900);
            frame[0].setVisible(true);
            engine.setSpeed(Speed.PAUSED);
        });
        Thread.sleep(1200);
        PlayTestDriver.shot(frame[0].getRootPane(), "plan13-01-waiting-for-fuel");

        form(frame[0], eng[0], "plan13-02-route-form-short");
        SwingUtilities.invokeAndWait(() -> {
            Site hub = eng[0].world().findSite("site-earth-hub");
            hub.stockpile.put(Resource.BIOMASS, 600.0);
            for (Building b : hub.buildings)
                if (b.type == BuildingType.FUEL_PLANT || b.type == BuildingType.POWER_PLANT) b.level = 3;
            eng[0].tick();
        });
        form(frame[0], eng[0], "plan13-03-route-form-enough");
        SwingUtilities.invokeAndWait(frame[0]::dispose);
        System.exit(0);
    }

    private static void form(SpaceColonyFrame frame, Engine engine, String name) throws Exception {
        SwingUtilities.invokeLater(() -> DispatchShipDialog.show(frame, engine, "ox"));
        JDialog dispatch = DebugModeDriver.waitForDialog("Dispatch ox");
        SwingUtilities.invokeAndWait(() -> {
            JComboBox<?> dest = find(dispatch.getContentPane(), JComboBox.class);
            for (int i = 0; i < dest.getItemCount(); i++)
                if (String.valueOf(dest.getItemAt(i)).contains("mars")) dest.setSelectedIndex(i);
            JCheckBox box = find(dispatch.getContentPane(), JCheckBox.class);
            if (!box.isSelected()) box.doClick();
            java.util.List<JTextField> fields = new java.util.ArrayList<>();
            collect(dispatch.getContentPane(), fields);
            fields.get(8).setText("100"); // WATER's send field, as in FunAndFlowDriver
        });
        Thread.sleep(500);
        PlayTestDriver.shot(dispatch.getRootPane(), name);
        SwingUtilities.invokeAndWait(dispatch::dispose);
    }

    private static void collect(Container c, java.util.List<JTextField> out) {
        for (var child : c.getComponents()) {
            if (child instanceof JTextField f) out.add(f);
            else if (child instanceof Container k) collect(k, out);
        }
    }

    private static <T> T find(Container c, Class<T> type) {
        for (var child : c.getComponents()) {
            if (type.isInstance(child)) return type.cast(child);
            if (child instanceof Container k) {
                T t = find(k, type);
                if (t != null) return t;
            }
        }
        return null;
    }
}
