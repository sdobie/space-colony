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
import spacecolony.sim.Placement;
import spacecolony.sim.Resource;
import spacecolony.sim.Site;
import spacecolony.sim.World;
import spacecolony.voxel.Camera;
import spacecolony.world.WorldGenerator;

/** Frames of a colony growing, and timings, for {@code ColonyViewDriver}. */
public final class ColonyViewFilm {
    private ColonyViewFilm() {}

    /** Puts {@code t} in hand with the mouse a little below the middle, or puts it away for null. */
    public static void ghost(ColonyViewPanel v, BuildingType t) {
        v.pick(t);
        v.dispatchEvent(new MouseEvent(v, t == null ? MouseEvent.MOUSE_EXITED : MouseEvent.MOUSE_MOVED, 0, 0,
            v.getWidth() * 22 / 100, v.getHeight() * 66 / 100, 0, false));
    }

    public static void shoot(File dir) throws Exception {
        dir.mkdirs();
        SwingUtilities.invokeAndWait(() -> {
            World w = WorldGenerator.generate(4242);
            w.randomEventsEnabled = false;
            Site hub = w.findSite("site-earth-hub");
            hub.stockpile.put(Resource.METAL, 900.0);
            hub.stockpile.put(Resource.COMPONENTS, 900.0);
            Engine e = new Engine(w);
            ColonyViewPanel v = new ColonyViewPanel(e);
            e.setSpeed(Speed.X1);
            BuildingType[] order = {BuildingType.RESEARCH_LAB, BuildingType.HABITAT, BuildingType.REFINERY, BuildingType.FACTORY,
                BuildingType.FARM, BuildingType.HABITAT, BuildingType.ELECTROLYZER, BuildingType.FUEL_PLANT};
            BufferedImage small = new BufferedImage(960, 600, BufferedImage.TYPE_INT_RGB);
            int fps = 20, next = 0;
            for (int i = 0; i < 24 * fps; i++) {
                double t = i / (double) fps;
                // A day every 1.5 seconds here, so the film stays short.
                if (i % (fps * 3 / 2) == 0) e.tick();
                if (i % (fps * 2) == fps && next < order.length) {
                    var p = Placement.bestSpot(w, hub, order[next]);
                    v.place(order[next++], p.x(), p.z(), p.turn(), false);
                }
                v.setCamera(new Camera(28 - t * .05, 2.5, 26, Math.toRadians(20 + t * 2.2), Math.toRadians(35), 26 + t * .5));
                BufferedImage img = v.draw(1920, 1200, 1.0 / fps);
                Graphics2D g = small.createGraphics();
                g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                g.drawImage(img, 0, 0, 960, 600, null);
                g.dispose();
                try {
                    ImageIO.write(small, "png", new File(dir, String.format("f%04d.png", i)));
                } catch (java.io.IOException x) {
                    throw new java.io.UncheckedIOException(x);
                }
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
