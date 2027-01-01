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
import spacecolony.sim.BuildingType;
import spacecolony.sim.Placement;
import spacecolony.sim.Road;
import spacecolony.sim.Site;
import spacecolony.sim.World;
import spacecolony.sim.commands.Command;
import spacecolony.sim.commands.LaunchCommand;
import spacecolony.ui.SpaceColonyFrame;
import spacecolony.ui.colony.BuildBar;
import spacecolony.ui.colony.ColonyViewFilm;
import spacecolony.sim.Worlds;
import spacecolony.world.WorldGenerator;

/**
 * Screenshots of the road to space and the living town and other worlds (Plans 15 to 18), the frames of three short films and a frame-time report, from the real game window.
 * Run via {@code ./gradlew colonyShot}, or {@code --args="DIR window|town|opening|worlds"} for one part of it; pictures land in build/playtest/colony.
 */
public class ColonyViewDriver {
    private static final long SEED = 4242;
    private static File dir = new File("build/playtest/colony");

    public static void main(String[] args) throws Exception {
        if (args.length > 0) dir = new File(args[0]);
        dir.mkdirs();
        String part = args.length > 1 ? args[1] : "all";
        if (part.equals("opening")) { ColonyViewFilm.shoot(new File(dir, "film"), SEED, ColonyViewDriver::order); System.exit(0); }
        if (part.equals("worlds")) { SwingUtilities.invokeAndWait(() -> ColonyViewFilm.shootWorlds(new File(dir, "worlds"))); System.exit(0); }
        if (part.equals("town")) { SwingUtilities.invokeAndWait(ColonyViewDriver::town); System.exit(0); }
        World w = WorldGenerator.generate(SEED);
        w.randomEventsEnabled = false;
        Site hub = w.findSite(Road.HUB);
        Engine[] engine = new Engine[1];
        SpaceColonyFrame[] frame = new SpaceColonyFrame[1];
        SwingUtilities.invokeAndWait(() -> {
            engine[0] = new Engine(w);
            frame[0] = new SpaceColonyFrame(engine[0]);
            engine[0].setSelection(Selection.site(hub.id));
            frame[0].setVisible(true);
        });
        Thread.sleep(1500);
        shot(frame[0], "1-new-game");
        SwingUtilities.invokeAndWait(() -> hover(frame[0], BuildingType.WATER_PUMP, MouseEvent.MOUSE_ENTERED));
        Thread.sleep(400);
        shot(frame[0], "2-forecast");
        SwingUtilities.invokeAndWait(() -> {
            hover(frame[0], BuildingType.WATER_PUMP, MouseEvent.MOUSE_EXITED);
            engine[0].setView(View.SYSTEM_MAP);
        });
        Thread.sleep(300);
        shot(frame[0], "3-solar-system-closed");
        SwingUtilities.invokeAndWait(() -> engine[0].setView(View.COLONY_VIEW));

        // The play-tester plays on, a day at a time, until the rocket could go.
        SwingUtilities.invokeAndWait(() -> play(engine[0], () -> w.chapter == Road.Chapter.STANDING && hub.buildings.size() >= 9));
        run(engine[0], 2600);
        shot(frame[0], "4-chapter-two");
        SwingUtilities.invokeAndWait(() -> play(engine[0], () -> Road.whyNotLaunch(w) == null));
        SwingUtilities.invokeAndWait(() -> engine[0].selectBuilding(
            hub.buildings.stream().filter(b -> b.type == BuildingType.SPACEPORT).findFirst().orElseThrow().id));
        run(engine[0], 2900);
        shot(frame[0], "5-ready-to-launch");
        System.out.printf("frame time in the window (%d x %d drawn): %.1f ms%n", frame[0].centerView().colonyView().getWidth() * 2,
            frame[0].centerView().colonyView().getHeight() * 2, frame[0].centerView().colonyView().frameMs());
        SwingUtilities.invokeAndWait(() -> { engine[0].enqueue(new LaunchCommand()); engine[0].tick(); });
        run(engine[0], 5400);
        shot(frame[0], "6-liftoff");

        World far = Worlds.established(77);
        Site mars = new Site("site-mars", "Ares", "mars", 0, 0, 100);
        far.findBody("mars").sites.add(mars);
        mars.population = 80;
        for (BuildingType t : new BuildingType[] {BuildingType.LANDING_PAD, BuildingType.HABITAT, BuildingType.MINE, BuildingType.POWER_PLANT, BuildingType.ELECTROLYZER,
            BuildingType.REFINERY}) Placement.place(far, mars, t);
        SwingUtilities.invokeAndWait(() -> { engine[0].reset(far); engine[0].setSelection(Selection.site("site-mars")); });
        run(engine[0], 1500);
        shot(frame[0], "7-mars");
        SwingUtilities.invokeAndWait(() -> { engine[0].setView(View.SYSTEM_MAP); });
        Thread.sleep(300);
        shot(frame[0], "8-solar-system");
        SwingUtilities.invokeAndWait(frame[0]::dispose);
        if (part.equals("window")) System.exit(0);
        SwingUtilities.invokeAndWait(ColonyViewDriver::town);
        SwingUtilities.invokeAndWait(() -> ColonyViewFilm.shootWorlds(new File(dir, "worlds")));
        rngReset();
        ColonyViewFilm.shoot(new File(dir, "film"), SEED, ColonyViewDriver::order);
        System.exit(0);
    }

    /** A grown town by day and night, and through a run of bad luck. */
    private static void town() {
        rngReset();
        World w = WorldGenerator.generate(SEED);
        w.randomEventsEnabled = false;
        Site hub = w.findSite(Road.HUB);
        Engine e = new Engine(w);
        play(e, () -> Road.whyNotLaunch(w) == null);
        e.enqueue(new LaunchCommand());
        play(e, () -> hub.buildings.size() >= 20 && hub.population > 250);
        System.out.println("the town: " + hub.buildings.size() + " buildings, " + hub.population + " people, day " + w.tick);
        ColonyViewFilm.shootTown(new File(dir, "town"), w);
    }

    private static void rngReset() { ContinuousPlayTester.rng = null; }

    /** What a balanced play-tester would order today, or null. */
    private static Command order(World w) {
        ContinuousPlayTester.seed = SEED;
        ContinuousPlayTester.style = ContinuousPlayTester.Style.BALANCED;
        if (ContinuousPlayTester.rng == null) ContinuousPlayTester.rng = new java.util.Random(SEED);
        var plan = ContinuousPlayTester.choose(w);
        return plan == null ? null : plan.cmd();
    }

    /** Lets the clock run, and with it everything that moves, then pauses it. */
    private static void run(Engine e, int ms) throws Exception {
        SwingUtilities.invokeAndWait(() -> e.setSpeed(Speed.X1));
        Thread.sleep(ms);
        SwingUtilities.invokeAndWait(() -> e.setSpeed(Speed.PAUSED));
    }

    private static void play(Engine e, java.util.function.BooleanSupplier until) {
        for (int i = 0; i < 900 && !until.getAsBoolean(); i++) {
            Command c = order(e.world());
            if (c != null) e.enqueue(c);
            e.tick();
        }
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
