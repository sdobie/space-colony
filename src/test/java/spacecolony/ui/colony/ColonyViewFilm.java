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
