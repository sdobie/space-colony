package spacecolony.playtest;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;
import javax.swing.SwingUtilities;
import spacecolony.engine.Engine;
import spacecolony.engine.EngineEvent.ViewChanged.View;
import spacecolony.engine.Selection;
import spacecolony.engine.Speed;
import spacecolony.sim.Building;
import spacecolony.sim.BuildingType;
import spacecolony.sim.EventKind;
import spacecolony.sim.Placement;
import spacecolony.sim.Resource;
import spacecolony.sim.Site;
import spacecolony.sim.World;
import spacecolony.ui.SpaceColonyFrame;
import spacecolony.ui.colony.BuildBar;
import spacecolony.ui.colony.ColonyViewFilm;
import spacecolony.world.WorldGenerator;

/**
 * Plan 15 screenshots, a short film's frames and a frame-time report, from the real game window.
 * Run via {@code ./gradlew colonyShot}; pictures land in build/playtest/colony.
 */
public class ColonyViewDriver {
    private static File dir = new File("build/playtest/colony");

    public static void main(String[] args) throws Exception {
        if (args.length > 0) dir = new File(args[0]);
        dir.mkdirs();
        World w = WorldGenerator.generate(4242);
        w.randomEventsEnabled = false;
        Site hub = w.findSite("site-earth-hub");
        for (Resource r : new Resource[] {Resource.METAL, Resource.COMPONENTS, Resource.ORE}) hub.stockpile.put(r, 600.0);
        Engine[] engine = new Engine[1];
        SpaceColonyFrame[] frame = new SpaceColonyFrame[1];
        SwingUtilities.invokeAndWait(() -> {
            engine[0] = new Engine(w);
            frame[0] = new SpaceColonyFrame(engine[0]);
            engine[0].setSelection(Selection.site(hub.id));
            frame[0].setVisible(true);
        });
        Thread.sleep(2500);
        shot(frame[0], "1-new-game");

        SwingUtilities.invokeAndWait(() -> { for (int i = 0; i < 3; i++) engine[0].tick(); hover(frame[0], BuildingType.REFINERY, MouseEvent.MOUSE_ENTERED); });
        Thread.sleep(400);
        shot(frame[0], "2-forecast");
        SwingUtilities.invokeAndWait(() -> hover(frame[0], BuildingType.REFINERY, MouseEvent.MOUSE_EXITED));

        SwingUtilities.invokeAndWait(() -> ColonyViewFilm.ghost(frame[0].centerView().colonyView(), BuildingType.RESEARCH_LAB));
        Thread.sleep(700);
        shot(frame[0], "3-placing");
        SwingUtilities.invokeAndWait(() -> ColonyViewFilm.ghost(frame[0].centerView().colonyView(), null));

        // A grown town: one of everything, some upgraded, one going up, one damaged.
        SwingUtilities.invokeAndWait(() -> {
            for (BuildingType t : BuildingType.values())
                if (hub.buildings.stream().noneMatch(b -> b.type == t)) Placement.place(w, hub, t);
            Placement.place(w, hub, BuildingType.HABITAT).level = 3;
            Placement.place(w, hub, BuildingType.HABITAT).level = 5;
            Placement.place(w, hub, BuildingType.FARM).level = 4;
            Placement.place(w, hub, BuildingType.RESEARCH_LAB).damage(EventKind.METEOR_STRIKE, 1);
            Building rising = Placement.place(w, hub, BuildingType.FACTORY);
            rising.level = 0;
            rising.daysLeft = 3;
            for (Building b : hub.buildings) if (b.type == BuildingType.POWER_PLANT) b.level = 5;
            hub.population = 300;
            engine[0].tick();
            engine[0].setSpeed(Speed.X1);
            engine[0].selectBuilding(hub.buildings.stream().filter(b -> b.level == 3).findFirst().orElseThrow().id);
        });
        Thread.sleep(2600);
        SwingUtilities.invokeAndWait(() -> engine[0].setSpeed(Speed.PAUSED));
        shot(frame[0], "4-town");
        System.out.printf("frame time in the window (%d x %d drawn): %.1f ms%n", frame[0].centerView().colonyView().getWidth() * 2,
            frame[0].centerView().colonyView().getHeight() * 2, frame[0].centerView().colonyView().frameMs());

        World far = WorldGenerator.generate(77);
        Site mars = new Site("site-mars", "Ares", "mars", 0, 0, 100);
        far.findBody("mars").sites.add(mars);
        mars.population = 80;
        for (BuildingType t : new BuildingType[] {BuildingType.HABITAT, BuildingType.MINE, BuildingType.POWER_PLANT, BuildingType.ELECTROLYZER,
            BuildingType.REFINERY}) Placement.place(far, mars, t);
        SwingUtilities.invokeAndWait(() -> { engine[0].reset(far); engine[0].setSelection(Selection.site("site-mars")); });
        Thread.sleep(1500);
        shot(frame[0], "5-mars");
        SwingUtilities.invokeAndWait(() -> { engine[0].setView(View.SYSTEM_MAP); });
        Thread.sleep(300);
        shot(frame[0], "6-solar-system");
        SwingUtilities.invokeAndWait(frame[0]::dispose);
        ColonyViewFilm.shoot(new File(dir, "film"));
        System.exit(0);
    }

    private static void hover(SpaceColonyFrame f, BuildingType t, int id) {
        java.awt.Component b = find(f.getContentPane(), BuildBar.BUTTON_PREFIX + t);
        b.dispatchEvent(new MouseEvent(b, id, 0, 0, 5, 5, 0, false));
    }

    private static java.awt.Component find(java.awt.Container c, String name) {
        for (var k : c.getComponents()) {
            if (name.equals(k.getName())) return k;
            if (k instanceof java.awt.Container kc) {
                var hit = find(kc, name);
                if (hit != null) return hit;
            }
        }
        return null;
    }

    /** At twice the window's size, as on a high-density screen. */
    private static void shot(SpaceColonyFrame f, String name) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            BufferedImage img = new BufferedImage(f.getWidth() * 2, f.getHeight() * 2, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = img.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.scale(2, 2);
            f.printAll(g);
            g.dispose();
            try {
                ImageIO.write(img, "png", new File(dir, name + ".png"));
            } catch (java.io.IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
            System.out.println("wrote " + name);
        });
    }
}
