package spacecolony.ui.colony;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;
import javax.swing.SwingUtilities;
import spacecolony.engine.Engine;
import spacecolony.engine.Speed;
import spacecolony.sim.Building;
import spacecolony.sim.BuildingType;
import spacecolony.sim.Road;
import spacecolony.sim.World;
import spacecolony.sim.commands.Command;
import spacecolony.voxel.Camera;
import spacecolony.world.WorldGenerator;

/** Frames of a colony growing, and timings, for {@code ColonyViewDriver}. */
public final class ColonyViewFilm {
    private static final int FPS = 20;

    private ColonyViewFilm() {}

    /** Puts {@code t} in hand with the mouse a little below the middle, or puts it away for null. */
    public static void ghost(ColonyViewPanel v, BuildingType t) {
        v.pick(t);
        v.dispatchEvent(new MouseEvent(v, t == null ? MouseEvent.MOUSE_EXITED : MouseEvent.MOUSE_MOVED, 0, 0,
            v.getWidth() * 22 / 100, v.getHeight() * 66 / 100, 0, false));
    }

    /** A whole opening in half a minute, a frame for every half day or so, then the first launch as it looks in play. */
    public static void shoot(File dir, long seed, java.util.function.Function<World, Command> player) throws Exception {
        dir.mkdirs();
        SwingUtilities.invokeAndWait(() -> {
            World w = WorldGenerator.generate(seed);
            w.randomEventsEnabled = false;
            Engine e = new Engine(w);
            ColonyViewPanel v = new ColonyViewPanel(e);
            e.setSpeed(Speed.X16);
            var hub = w.findSite(Road.HUB);
            double x = v.camera().x(), z = v.camera().z();
            BufferedImage small = new BufferedImage(960, 600, BufferedImage.TYPE_INT_RGB);
            int launched = -1;
            for (int i = 0; launched < 0 || i < launched + 13 * FPS; i++) {
                if (launched < 0) {
                    // The first weeks a day every quarter of a second, then faster.
                    if (i % (w.tick < 30 ? 5 : w.tick < 60 ? 3 : 1) == 0) {
                        Command c = player.apply(w);
                        if (c != null) e.enqueue(c);
                        e.tick();
                    }
                    if (Road.spaceOpen(w)) launched = i;
                    double t = i / (double) FPS;
                    // Eases towards the middle of town.
                    x += (hub.buildings.stream().mapToDouble(b -> b.x + 2).average().orElse(x) - x) * .03;
                    z += (hub.buildings.stream().mapToDouble(b -> b.z + 2).average().orElse(z) - z) * .03;
                    v.setCamera(new Camera(x, 2.5, z, Math.toRadians(38 + t * 1.2), Math.toRadians(36), 34 + Math.min(t, 20) * .7));
                }
                BufferedImage img = v.draw(1920, 1200, (launched < 0 ? 3.0 : 1.0) / FPS);
                Graphics2D g = small.createGraphics();
                g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                g.drawImage(img, 0, 0, 960, 600, null);
                g.dispose();
                try {
                    ImageIO.write(small, "png", new File(dir, String.format("f%04d.png", i)));
                } catch (java.io.IOException bad) {
                    throw new java.io.UncheckedIOException(bad);
                }
                if (i > 120 * FPS) throw new IllegalStateException("never launched");
            }
            e.setSpeed(Speed.PAUSED);
            time(v, "still camera", false);
            time(v, "moving camera", true);
        });
    }

    /**
     * A day and a night with a power cut in a grown town, then a landing, a meteor with its dust, and a solar flare that
     * puts the lights out: a frame every twentieth of a second, and a still of each.
     */
    public static void shootTown(File dir, World w) {
        dir.mkdirs();
        var hub = w.findSite(Road.HUB);
        Engine e = new Engine(w);
        e.setSelection(spacecolony.engine.Selection.site(hub.id));
        ColonyViewPanel v = new ColonyViewPanel(e);
        e.setSpeed(Speed.X1);
        double x = hub.buildings.stream().mapToDouble(b -> b.x + 2).average().orElse(29), z = hub.buildings.stream().mapToDouble(b -> b.z + 2).average().orElse(29);
        int[] n = {0};
        java.util.function.BiConsumer<Double, Double> roll = (seconds, rate) -> {
            for (int i = 0; i < seconds * FPS; i++, n[0]++) {
                double t = n[0] / (double) FPS;
                v.setCamera(new Camera(x, 2, z, Math.toRadians(30 + t * 1.1), Math.toRadians(33), 40));
                if (e.world().tick > 0 && n[0] % (3 * FPS) == 0 && rate > 1) e.tick();
                save(v.draw(1920, 1200, rate / FPS), new File(dir, String.format("f%04d.png", n[0])), 960, 600);
            }
        };
        java.util.function.Consumer<String> still = name -> save(v.draw(2800, 1800, 0), new File(dir, name + ".png"), 1400, 900);
        roll.accept(5.0, 2.0);
        still.accept("day");
        roll.accept(9.0, 6.4);
        still.accept("night");
        // The power fails for a moment
        hub.lastDay.powerFactor = 0;
        v.refresh();
        roll.accept(2.5, 1.0);
        still.accept("power-cut");
        hub.lastDay.powerFactor = 1;
        v.refresh();
        roll.accept(1.5, 1.0);
        roll.accept(5.0, 6.4);
        // A visitor
        w.ships.clear();
        e.setSpeed(Speed.X1);
        v.refresh();
        w.ships.add(new spacecolony.sim.Ship("visitor", "Visitor", spacecolony.sim.ShipClass.COLONIZER, hub.id));
        v.refresh();
        roll.accept(6.5, 1.0);
        still.accept("landing");
        roll.accept(4.0, 1.0);
        hub.buildings.stream().filter(b -> b.type == BuildingType.HABITAT).findFirst().orElseThrow().damage(spacecolony.sim.EventKind.METEOR_STRIKE, w.tick);
        hub.buildings.stream().filter(b -> b.type == BuildingType.FARM).findFirst().orElseThrow().damage(spacecolony.sim.EventKind.METEOR_STRIKE, w.tick);
        w.emit(new spacecolony.sim.Event(w.tick, spacecolony.sim.EventSeverity.ERROR, spacecolony.sim.EventKind.METEOR_STRIKE, "Catastrophic meteor", hub.bodyId, hub.id, null));
        hub.dustDays = 60;
        hub.dustFactor = .5;
        v.refresh();
        roll.accept(1.8, 1.0);
        still.accept("meteor");
        roll.accept(1.2, 1.0);
        still.accept("impact");
        roll.accept(4.0, 1.0);
        still.accept("crater");
        hub.dustDays = 0;
        for (Building b : hub.buildings) if (b.type == BuildingType.POWER_PLANT) b.offlineDays = 9;
        hub.lastDay.powerFactor = 0;
        v.refresh();
        roll.accept(7.0, 1.0);
        still.accept("flare");
        System.out.println("the town's film: " + n[0] + " frames");
        e.setSpeed(Speed.X1);
        time(v, "town, still camera", false);
        time(v, "town, moving camera", true);
    }

    /** The same young colony on each world but Earth: a still, and four seconds of the camera coming in. */
    public static void shootWorlds(File dir) {
        dir.mkdirs();
        int n = 0;
        for (String body : new String[] {"mars", "venus", "mercury", "belt-a", "io", "europa", "jovian"}) {
            World w = spacecolony.sim.Worlds.established(77);
            w.randomEventsEnabled = false;
            w.chapter = Road.Chapter.OPEN;
            var s = new spacecolony.sim.Site("site-far", "Far Hub", body, 0, 0, 100);
            w.findBody(body).sites.add(s);
            s.population = 200;
            for (var r : spacecolony.sim.Resource.values()) s.stockpile.put(r, 180.0);
            for (BuildingType t : new BuildingType[] {BuildingType.LANDING_PAD, BuildingType.HABITAT, BuildingType.MINE, BuildingType.POWER_PLANT, BuildingType.FARM,
                BuildingType.REFINERY, BuildingType.HABITAT, BuildingType.RESEARCH_LAB, BuildingType.MINE, BuildingType.FACTORY}) spacecolony.sim.Placement.place(w, s, t);
            s.buildings.get(6).level = 3;
            w.ships.add(new spacecolony.sim.Ship("h", "Pioneer", spacecolony.sim.ShipClass.COLONIZER, s.id));
            Engine e = new Engine(w);
            e.setSelection(spacecolony.engine.Selection.site(s.id));
            ColonyViewPanel v = new ColonyViewPanel(e);
            e.setSpeed(Speed.X1);
            for (int i = 0; i < 60; i++) v.draw(200, 130, .2);
            for (int i = 0; i < 4 * FPS; i++, n++) {
                double f = i / (4.0 * FPS), in = f * f * (3 - 2 * f);
                v.setCamera(new Camera(29, 1, 27, Math.toRadians(24 + 20 * f), Math.toRadians(32 - 9 * in), 90 - 46 * in));
                save(v.draw(1920, 1200, 1.0 / FPS), new File(dir, String.format("f%04d.png", n)), 960, 600);
            }
            v.setCamera(new Camera(29, 1, 28, Math.toRadians(38), Math.toRadians(27), 50));
            save(v.draw(2800, 1800, 0), new File(dir, body + ".png"), 1400, 900);
            time(v, body + ", still camera", false);
        }
    }

    private static void save(BufferedImage img, File to, int w, int h) {
        BufferedImage small = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = small.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.drawImage(img, 0, 0, w, h, null);
        g.dispose();
        try {
            ImageIO.write(small, "png", to);
        } catch (java.io.IOException bad) {
            throw new java.io.UncheckedIOException(bad);
        }
    }

    private static void time(ColonyViewPanel v, String what, boolean move) {
        for (int i = 0; i < 10; i++) v.draw(1460, 1200, .03);
        long s = System.nanoTime();
        for (int i = 0; i < 60; i++) {
            if (move) v.setCamera(v.camera().turned(.01, 0));
            v.draw(1460, 1200, .03);
        }
        System.out.printf("%s, 1460 x 1200: %.1f ms a frame%n", what, (System.nanoTime() - s) / 6e7);
    }
}
