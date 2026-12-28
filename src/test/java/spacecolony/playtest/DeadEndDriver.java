package spacecolony.playtest;

import java.nio.file.Files;
import java.nio.file.Path;
import javax.swing.JDialog;
import javax.swing.JMenuItem;
import javax.swing.SwingUtilities;
import spacecolony.engine.Engine;
import spacecolony.engine.Selection;
import spacecolony.engine.Speed;
import spacecolony.sim.Building;
import spacecolony.sim.BuildingType;
import spacecolony.sim.Resource;
import spacecolony.sim.Site;
import spacecolony.ui.BuildingMenu;
import spacecolony.ui.SpaceColonyFrame;
import spacecolony.world.WorldGenerator;

/**
 * Plan 14 screenshots: Earth Hub stuck with aid coming, a stuck outpost, and the warning before
 * demolishing the last mine. Run via {@code ./gradlew deadEndShot}; screenshots land in
 * build/playtest/plan14.
 */
public class DeadEndDriver {
    public static void main(String[] args) throws Exception {
        PlayTestDriver.out = Path.of(args.length > 0 ? args[0] : "build/playtest/plan14");
        Files.createDirectories(PlayTestDriver.out);

        SpaceColonyFrame[] frame = new SpaceColonyFrame[1];
        Engine[] eng = new Engine[1];
        SwingUtilities.invokeAndWait(() -> {
            Engine engine = new Engine(WorldGenerator.generate(42L));
            eng[0] = engine;
            var w = engine.world();
            w.randomEventsEnabled = false;
            Site hub = w.findSite("site-earth-hub");
            hub.buildings.removeIf(b -> b.type != BuildingType.HABITAT && b.type != BuildingType.FARM);
            hub.stockpile.put(Resource.METAL, 12.0);
            hub.stockpile.put(Resource.COMPONENTS, 2.0);
            Site mars = new Site("site-mars", "Mars Base", "mars", 0, 0, 100);
            mars.population = 60;
            mars.addBuilding(new Building(BuildingType.HABITAT, 1));
            mars.stockpile.put(Resource.FOOD, 300.0);
            mars.stockpile.put(Resource.WATER, 300.0);
            w.findBody("mars").sites.add(mars);
            for (int i = 0; i < 6; i++) engine.tick();
            engine.setSelection(Selection.site(hub.id));
            frame[0] = new SpaceColonyFrame(engine);
            frame[0].setSize(1400, 900);
            frame[0].setVisible(true);
            engine.setSpeed(Speed.PAUSED);
        });
        Thread.sleep(1200);
        PlayTestDriver.shot(frame[0].getRootPane(), "plan14-01-hub-stuck-aid-coming");
        SwingUtilities.invokeAndWait(() -> eng[0].setSelection(Selection.site("site-mars")));
        Thread.sleep(400);
        PlayTestDriver.shot(frame[0].getRootPane(), "plan14-02-outpost-stuck");

        SwingUtilities.invokeLater(() -> {
            Site hub = eng[0].world().findSite("site-earth-hub");
            Building mine = hub.addBuilding(new Building(BuildingType.MINE, 1));
            hub.stockpile.put(Resource.METAL, 2.0);
            var menu = BuildingMenu.create(eng[0], hub, mine);
            menu.setInvoker(frame[0].getRootPane());
            for (var c : menu.getComponents())
                if (c instanceof JMenuItem i && BuildingMenu.DEMOLISH.equals(i.getName())) i.doClick();
        });
        JDialog ask = DebugModeDriver.waitForDialog("Demolish");
        Thread.sleep(400);
        PlayTestDriver.shot(ask.getRootPane(), "plan14-03-demolish-warning");
        SwingUtilities.invokeAndWait(ask::dispose);
        SwingUtilities.invokeAndWait(frame[0]::dispose);
        System.exit(0);
    }
}
