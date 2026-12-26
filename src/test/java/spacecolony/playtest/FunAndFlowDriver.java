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
import spacecolony.engine.AutoPauseGroup;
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
import spacecolony.ui.GoalsModal;
import spacecolony.ui.SpaceColonyFrame;
import spacecolony.ui.dialogs.BuildBuildingDialog;
import spacecolony.ui.dialogs.DispatchShipDialog;
import spacecolony.world.WorldGenerator;

/**
 * Plan 12 screenshots: days-left gauges on colony cards, the Next goal readout and auto-pause
 * reason in the top bar, a supply route on the map, ship card and detail panel, the dispatch
 * dialog's route form, the Goals window and the electrolysis plant in the build dialog. Run via
 * {@code ./gradlew funAndFlowShot}; screenshots land in build/playtest/plan12.
 */
public class FunAndFlowDriver {
    public static void main(String[] args) throws Exception {
        PlayTestDriver.out = Path.of(args.length > 0 ? args[0] : "build/playtest/plan12");
        Files.createDirectories(PlayTestDriver.out);
        SpaceColonyFrame[] frame = new SpaceColonyFrame[1];
        Engine[] eng = new Engine[1];
        SwingUtilities.invokeAndWait(() -> {
            Engine engine = new Engine(WorldGenerator.generate(42L));
            eng[0] = engine;
            var w = engine.world();
            w.randomEventsEnabled = false;
            Site hub = w.findSite("site-earth-hub");
            hub.addBuilding(new Building(BuildingType.RESEARCH_LAB, 1));
            hub.addBuilding(new Building(BuildingType.ELECTROLYZER, 1));
            hub.stockpile.put(Resource.HYDROGEN, 600.0);
            hub.stockpile.put(Resource.WATER, 400.0);
            hub.stockpile.put(Resource.ICE, 120.0);
            Site mars = new Site("site-mars", "Mars Base", "mars", 0, 0, 100);
            mars.population = 40;
            mars.stockpile.put(Resource.FOOD, 90.0);
            mars.stockpile.put(Resource.WATER, 8.0);
            mars.addBuilding(new Building(BuildingType.HABITAT, 1));
            w.findBody("mars").sites.add(mars);
            w.ships.add(new Ship("mule", "Mule", ShipClass.HAULER, hub.id));
            w.ships.add(new Ship("ox", "Ox", ShipClass.HAULER, hub.id));
            engine.enqueue(new SetRouteCommand("mule", mars.id, Map.of(Resource.WATER, 60.0),
                Map.of(), Route.LeaveRule.WHEN_FULL));
            w.tech.activeId = "ion-drives";
            engine.autoPause().setGroups(AutoPauseGroup.DEFAULTS);
            engine.setSpeed(Speed.X1);
            for (int i = 0; i < 60 && !engine.speed().isPaused(); i++) engine.tick();
            for (int i = 0; i < 12; i++) engine.tick();
            engine.setSelection(Selection.site(mars.id));
            frame[0] = new SpaceColonyFrame(engine);
            frame[0].setSize(1400, 900);
            frame[0].setVisible(true);
            // The frame applies the saved options; keep the pause reason on screen.
            engine.setSpeed(Speed.PAUSED);
        });
        Thread.sleep(1200);
        PlayTestDriver.shot(frame[0].getRootPane(), "plan12-01-days-left-and-route");
        SwingUtilities.invokeAndWait(() -> eng[0].setSelection(Selection.ship("mule")));
        Thread.sleep(600);
        PlayTestDriver.shot(frame[0].getRootPane(), "plan12-02-ship-on-route");

        SwingUtilities.invokeLater(() -> DispatchShipDialog.show(frame[0], eng[0], "ox"));
        JDialog dispatch = DebugModeDriver.waitForDialog("Dispatch ox");
        SwingUtilities.invokeAndWait(() -> {
            JComboBox<?> dest = find(dispatch.getContentPane(), JComboBox.class);
            for (int i = 0; i < dest.getItemCount(); i++)
                if (String.valueOf(dest.getItemAt(i)).contains("mars")) dest.setSelectedIndex(i);
            JCheckBox box = find(dispatch.getContentPane(), JCheckBox.class);
            if (!box.isSelected()) box.doClick();
            java.util.List<JTextField> fields = new java.util.ArrayList<>();
            collect(dispatch.getContentPane(), fields);
            // Rows ORE, METAL, SILICATE, ICE, WATER, ...; each row has its send then bring-back field.
            if (fields.size() >= 20) { fields.get(8).setText("60"); fields.get(7).setText("20"); }
            dispatch.pack();
        });
        Thread.sleep(500);
        PlayTestDriver.shot(dispatch.getRootPane(), "plan12-03-dispatch-route-form");
        SwingUtilities.invokeAndWait(dispatch::dispose);

        SwingUtilities.invokeLater(() -> GoalsModal.show(frame[0], eng[0]));
        JDialog goals = DebugModeDriver.waitForDialog("Goals");
        Thread.sleep(500);
        PlayTestDriver.shot(goals.getRootPane(), "plan12-04-goals");
        SwingUtilities.invokeAndWait(goals::dispose);

        JDialog[] build = new JDialog[1];
        SwingUtilities.invokeAndWait(() -> {
            build[0] = BuildBuildingDialog.create(frame[0], eng[0], "site-earth-hub");
            build[0].setModal(false);
            build[0].setVisible(true);
            javax.swing.JList<?> list = find(build[0].getContentPane(), javax.swing.JList.class);
            list.setSelectedIndex(list.getModel().getSize() - 1);
        });
        Thread.sleep(500);
        PlayTestDriver.shot(build[0].getRootPane(), "plan12-05-build-electrolysis");
        SwingUtilities.invokeAndWait(() -> { build[0].dispose(); frame[0].dispose(); });
        System.exit(0);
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
