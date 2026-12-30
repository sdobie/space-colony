package spacecolony.prototype;

import java.awt.*;
import java.awt.event.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import javax.imageio.ImageIO;
import javax.swing.*;

/**
 * A throwaway preview of the colony view for the Plan 15 design: fly around, place buildings,
 * watch them go up. It isn't wired to the simulation. {@code ./gradlew colonyPrototype}.
 */
public final class ColonyPrototype extends JPanel {
    final Raster raster = new Raster();
    final Scene scene;
    private Models.Type tool;
    private int turn, hoverX = -99, hoverZ;
    private Point mouse;
    private boolean moved = true;
    private final long t0 = System.nanoTime();
    /** Fixed clock for screenshots, or NaN to follow real time. */
    double clock = Double.NaN;
    private double frameMs;

    public ColonyPrototype(boolean live) {
        scene = new Scene(4242);
        setPreferredSize(new Dimension(1100, 720));
        setFocusable(true);
        MouseAdapter ma = new MouseAdapter() {
            private Point last; private boolean dragged;
            @Override public void mousePressed(MouseEvent e) { last = e.getPoint(); dragged = false; requestFocusInWindow(); }
            @Override public void mouseDragged(MouseEvent e) {
                double dx = e.getX() - last.x, dy = e.getY() - last.y;
                if (Math.abs(dx) + Math.abs(dy) > 3) dragged = true;
                if (!dragged) return;
                last = e.getPoint();
                if (SwingUtilities.isRightMouseButton(e) || e.isShiftDown()) {
                    raster.yaw -= dx * .008; raster.pitch = Math.max(.25, Math.min(1.45, raster.pitch + dy * .006));
                } else pan(-dx, -dy);
                moved = true;
            }
            @Override public void mouseMoved(MouseEvent e) { mouse = e.getPoint(); }
            @Override public void mouseReleased(MouseEvent e) {
                if (dragged || tool == null || SwingUtilities.isRightMouseButton(e)) return;
                mouse = e.getPoint(); hover();
                if (scene.whyNot(tool, hoverX, hoverZ, turn) == null) { scene.place(tool, hoverX, hoverZ, turn, now()); if (!e.isShiftDown()) tool = null; }
            }
            @Override public void mouseWheelMoved(MouseWheelEvent e) { raster.dist = Math.max(9, Math.min(95, raster.dist * Math.pow(1.08, e.getPreciseWheelRotation()))); moved = true; }
        };
        addMouseListener(ma); addMouseMotionListener(ma); addMouseWheelListener(ma);
        addKeyListener(new KeyAdapter() {
            @Override public void keyPressed(KeyEvent e) {
                int c = e.getKeyCode();
                if (c >= KeyEvent.VK_0 && c <= KeyEvent.VK_9) pick(Models.Type.values()[(c - KeyEvent.VK_0 + 9) % 10]);
                switch (c) {
                    case KeyEvent.VK_R -> turn = (turn + 1) & 3;
                    case KeyEvent.VK_ESCAPE -> tool = null;
                    case KeyEvent.VK_Q -> { raster.yaw -= .12; moved = true; }
                    case KeyEvent.VK_E -> { raster.yaw += .12; moved = true; }
                    case KeyEvent.VK_W, KeyEvent.VK_UP -> pan(0, -40);
                    case KeyEvent.VK_S, KeyEvent.VK_DOWN -> pan(0, 40);
                    case KeyEvent.VK_A, KeyEvent.VK_LEFT -> pan(-40, 0);
                    case KeyEvent.VK_D, KeyEvent.VK_RIGHT -> pan(40, 0);
                    case KeyEvent.VK_L -> scene.launchAt = now();
                    default -> { }
                }
            }
        });
        if (live) new Timer(16, e -> repaint()).start();
    }

    void pick(Models.Type t) { tool = t; turn = 0; }
    void aim(Models.Type t, int x, int z, int q) { tool = t; hoverX = x; hoverZ = z; turn = q; mouse = null; }

    private void pan(double dx, double dy) {
        double k = raster.dist / 900, c = Math.cos(raster.yaw), s = Math.sin(raster.yaw);
        raster.tx = Math.max(4, Math.min(52, raster.tx + (dx * c + dy * s) * k));
        raster.tz = Math.max(4, Math.min(52, raster.tz + (-dx * s + dy * c) * k));
        moved = true;
    }

    double now() { return Double.isNaN(clock) ? (System.nanoTime() - t0) / 1e9 : clock; }

    private void hover() {
        if (mouse == null || tool == null || getWidth() == 0) return;
        double[] p = raster.pick(mouse.x * raster.w / getWidth(), mouse.y * raster.h / getHeight());
        if (p == null) return;
        int w = (turn & 1) == 0 ? tool.w : tool.d, d = (turn & 1) == 0 ? tool.d : tool.w;
        hoverX = (int) Math.floor(p[0] - w / 2.0 + .5); hoverZ = (int) Math.floor(p[2] - d / 2.0 + .5);
    }

    void moved() { moved = true; }

    /** Draws at twice the panel's size: native on a Retina screen, smoothed elsewhere. */
    BufferedImage frame(int w, int h) {
        long s = System.nanoTime();
        double t = now();
        if (raster.w != w || raster.h != h) { raster.size(w, h); moved = true; }
        if (scene.refresh(t)) { raster.renderShadows(scene.still()); moved = true; }
        if (moved) { raster.renderStatic(scene.still()); moved = false; }
        hover();
        List<Mesh> mv = new ArrayList<>(scene.moving(t));
        if (tool != null && hoverX > -50) mv.add(scene.ghost(tool, hoverX, hoverZ, turn));
        BufferedImage img = raster.renderFrame(mv, t);
        double ms = (System.nanoTime() - s) / 1e6;
        frameMs = frameMs == 0 ? ms : frameMs * .9 + ms * .1;
        return img;
    }

    @Override protected void paintComponent(Graphics g0) {
        Graphics2D g = (Graphics2D) g0;
        int w = getWidth(), h = getHeight();
        if (w < 20 || h < 20) return;
        BufferedImage img = frame(w * 2, h * 2);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.drawImage(img, 0, 0, w, h, null);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        toolbar(g, w, h);
    }

    private void toolbar(Graphics2D g, int w, int h) {
        g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 12));
        String line = tool == null ? "Pick a building: keys 1 to 9 and 0. Drag to pan, right-drag to turn, wheel to zoom, L to launch."
            : tool.label + ": " + (scene.whyNot(tool, hoverX, hoverZ, turn) == null ? "click to build, R to turn, Esc to cancel" : scene.whyNot(tool, hoverX, hoverZ, turn));
        FontMetrics fm = g.getFontMetrics();
        int tw = fm.stringWidth(line);
        g.setColor(new Color(18, 24, 34, 205));
        g.fillRoundRect((w - tw) / 2 - 12, h - 34, tw + 24, 24, 12, 12);
        g.setColor(tool != null && scene.whyNot(tool, hoverX, hoverZ, turn) != null ? new Color(255, 150, 130) : Color.WHITE);
        g.drawString(line, (w - tw) / 2, h - 18);
        if (Double.isNaN(clock)) { g.setColor(new Color(255, 255, 255, 170)); g.drawString(String.format("%.0f ms a frame", frameMs), 10, 18); }
    }

    /** A colony a good way into the opening, everything finished. */
    void furnish(boolean port) {
        double done = -100;
        Models.Type[] t = Models.Type.values();
        Object[][] plan = {
            {Models.Type.HABITAT, 22, 23, 0}, {Models.Type.HABITAT, 26, 23, 0}, {Models.Type.HABITAT, 22, 29, 2},
            {Models.Type.LAB, 30, 23, 0}, {Models.Type.FACTORY, 17, 29, 2}, {Models.Type.REFINERY, 18, 23, 0},
            {Models.Type.STORE, 26, 29, 2}, {Models.Type.FARM, 29, 29, 2}, {Models.Type.FARM, 34, 29, 2},
            {Models.Type.SOLAR, 34, 23, 0}, {Models.Type.SOLAR, 14, 25, 3} };
        for (Object[] p : plan) if (scene.whyNot((Models.Type) p[0], (int) p[1], (int) p[2], (int) p[3]) == null) scene.place((Models.Type) p[0], (int) p[1], (int) p[2], (int) p[3], done);
            else System.out.println("skipped " + p[0] + ": " + scene.whyNot((Models.Type) p[0], (int) p[1], (int) p[2], (int) p[3]));
        first(Models.Type.MINE, 18, 17, done); first(Models.Type.PUMP, 25, 36, done);
        if (port) first(Models.Type.SPACEPORT, 38, 17, done);
    }

    /** Places a building at the nearest spot to (x, z) that takes it. */
    Scene.Placed first(Models.Type t, int x, int z, double when) {
        int bx = -1, bz = -1; double best = 1e9;
        for (int i = 0; i < Terrain.N; i++) for (int k = 0; k < Terrain.N; k++) {
            double d = Math.hypot(i - x, k - z);
            if (d < best && scene.whyNot(t, i, k, 0) == null) { best = d; bx = i; bz = k; }
        }
        if (bx < 0) { System.out.println("no room for " + t); return null; }
        return scene.place(t, bx, bz, 0, when);
    }

    private static void view(ColonyPrototype p, double x, double z, double yaw, double pitch, double dist) {
        p.raster.tx = x; p.raster.tz = z; p.raster.yaw = Math.toRadians(yaw); p.raster.pitch = Math.toRadians(pitch); p.raster.dist = dist; p.moved();
    }

    private static void save(BufferedImage img, File f) throws Exception { f.getParentFile().mkdirs(); ImageIO.write(img, "png", f); System.out.println("wrote " + f); }

    public static void main(String[] args) throws Exception {
        if (args.length > 0 && args[0].equals("--film")) { film(new File(args[1])); return; }
        if (args.length > 0 && args[0].equals("--window")) { window(new File(args[1])); return; }
        if (args.length > 0 && args[0].equals("--shots")) { shots(new File(args[1])); return; }
        SwingUtilities.invokeLater(() -> {
            JFrame f = new JFrame("Colony view prototype");
            ColonyPrototype p = new ColonyPrototype(true);
            p.furnish(true);
            f.add(p); f.pack(); f.setLocationRelativeTo(null); f.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE); f.setVisible(true);
            p.requestFocusInWindow();
        });
    }

    static void shots(File dir) throws Exception {
        ColonyPrototype p = new ColonyPrototype(false);
        p.clock = 20;
        p.furnish(true);
        view(p, 28, 27, 38, 36, 52);
        save(p.frame(2200, 1440), new File(dir, "wide.png"));
        view(p, 25, 27, 32, 30, 20);
        save(p.frame(2200, 1440), new File(dir, "close.png"));
        long s = System.nanoTime();
        for (int i = 0; i < 60; i++) { p.clock += .016; p.frame(1460, 1200); }
        System.out.printf("1460x1200, %d threads: still camera %.1f ms%n", Runtime.getRuntime().availableProcessors(), (System.nanoTime() - s) / 6e7);
        s = System.nanoTime();
        for (int i = 0; i < 60; i++) { p.clock += .016; p.raster.yaw += .01; p.moved(); p.frame(1460, 1200); }
        System.out.printf("moving camera %.1f ms%n", (System.nanoTime() - s) / 6e7);
        int faces = 0; for (Mesh m : p.scene.still()) faces += m.n;
        System.out.println("faces " + faces);
    }

    /** A short film, frame by frame: place a lab, watch it go up, then a launch. */
    static void film(File dir) throws Exception {
        ColonyPrototype p = new ColonyPrototype(false);
        p.clock = 0;
        p.furnish(true);
        Scene.Placed old = null;
        dir.mkdirs();
        int fps = 20, n = 0;
        BufferedImage small = new BufferedImage(960, 600, BufferedImage.TYPE_INT_RGB);
        for (double t = 0; t < 26; t += 1.0 / fps) {
            p.clock = t;
            if (t < 13) {
                double k = t / 13;
                view(p, 27 + 1 * k, 25, 24 + 22 * k, 34, 30 - 3 * k);
                if (t < 2.6) { double q = Math.min(1, t / 1.9); p.aim(Models.Type.LAB, (int) Math.round(33 - 3 * q), (int) Math.round(18 + q), 0); }
                else if (p.tool != null) { p.tool = null; p.scene.place(Models.Type.LAB, 30, 19, 0, t); }
            } else {
                double k = Math.min(1, (t - 13) / 9);
                view(p, 37, 24, 60 - 16 * k, 25, 34 + 10 * k);
                p.raster.ty = 3 + 5 * Math.max(0, k - .35);
                if (p.scene.launchAt > 1e17) p.scene.launchAt = 15.5;
            }
            BufferedImage img = p.frame(1920, 1200);
            Graphics2D g = small.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.drawImage(img, 0, 0, 960, 600, null); g.dispose();
            ImageIO.write(small, "png", new File(dir, String.format("f%04d.png", n++)));
        }
    }

    /** The real game window with this view in its centre, to judge the proportions. */
    static void window(File out) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            spacecolony.engine.Engine e = new spacecolony.engine.Engine(spacecolony.world.WorldGenerator.generate(42));
            spacecolony.ui.SpaceColonyFrame f = new spacecolony.ui.SpaceColonyFrame(e);
            ColonyPrototype p = new ColonyPrototype(false);
            p.clock = 20;
            p.furnish(false);
            p.aim(Models.Type.LAB, 31, 19, 0);
            view(p, 27, 26, 36, 35, 36);
            f.getContentPane().remove(f.centerView());
            f.add(p, BorderLayout.CENTER);
            e.setSelection(spacecolony.engine.Selection.site("site-earth-hub"));
            f.setVisible(true); f.validate();
            BufferedImage img = new BufferedImage(f.getWidth() * 2, f.getHeight() * 2, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = img.createGraphics(); g.scale(2, 2); f.printAll(g); g.dispose();
            try { save(img, out); } catch (Exception x) { throw new RuntimeException(x); }
        });
        System.exit(0);
    }
}
