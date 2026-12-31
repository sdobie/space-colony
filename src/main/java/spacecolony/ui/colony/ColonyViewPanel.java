package spacecolony.ui.colony;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Frame;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.RenderingHints;
import java.awt.Window;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.awt.image.BufferedImage;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Level;
import java.util.logging.Logger;
import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import spacecolony.engine.Engine;
import spacecolony.engine.EngineEvent;
import spacecolony.engine.Selection;
import spacecolony.engine.Speed;
import spacecolony.options.ColonyDetail;
import spacecolony.sim.Body;
import spacecolony.sim.BuildingCatalog;
import spacecolony.sim.BuildingType;
import spacecolony.sim.Construction;
import spacecolony.sim.Footprint;
import spacecolony.sim.Resource;
import spacecolony.sim.Site;
import spacecolony.sim.Placement;
import spacecolony.sim.Unlocks;
import spacecolony.sim.World;
import spacecolony.sim.commands.BuildBuildingCommand;
import spacecolony.sim.commands.Command;
import spacecolony.sim.economy.BuildForecast;
import spacecolony.ui.BuildingInfoPanel;
import spacecolony.ui.UiColors;
import spacecolony.ui.colony.ColonySnapshot.Standing;
import spacecolony.voxel.Camera;
import spacecolony.voxel.Mesh;
import spacecolony.voxel.VoxelRenderer;
import spacecolony.world.ColonyMap;

/**
 * The game's main view (Plan 15): one colony as a 3D voxel landscape, with the bar its buildings
 * are placed from. A thread of its own draws it, from immutable {@link ColonySnapshot}s, while it
 * can be seen; everything else here belongs to the UI thread.
 */
public final class ColonyViewPanel extends JPanel {
    private static final Logger LOG = Logger.getLogger("spacecolony.ui.colony");
    /** Component name the tutorial highlights. */
    public static final String TARGET = "colony.view";
    private static final int FRAME_MS = 33;
    private static final Camera HOME = new Camera(28, 2.5, 26.5, Math.toRadians(38), Math.toRadians(36), 40);

    private final Engine engine;
    private final BuildBar bar;
    private final JPanel card = new JPanel(new java.awt.BorderLayout());
    private final BuildingInfoPanel info = new BuildingInfoPanel();
    private final JLabel blocker = new JLabel();
    private String siteId;
    private Point pressedAt;
    private boolean dragged;

    // Read by the drawing thread
    private volatile ColonySnapshot snapshot;
    private final AtomicReference<Camera> camera = new AtomicReference<>(HOME);
    private volatile BuildingType tool;
    private volatile int turn;
    private volatile Point mouse;
    private volatile int selected;
    private volatile double pace;
    private volatile int scale = ColonyDetail.SHARP.scale();
    private final Set<Integer> held = ConcurrentHashMap.newKeySet();

    // Written by the drawing thread
    private volatile String hint = "";
    private volatile boolean hintIsBad;
    private volatile double frameMs;
    private volatile int frames;

    // Only touched while drawing
    private final Object drawing = new Object();
    private final VoxelRenderer renderer = new VoxelRenderer(ColonyMap.SIZE);
    private final ColonyScene scene = new ColonyScene();
    private ColonySnapshot drawnSnapshot;
    private Camera drawnCamera;
    private long lastFrame;
    private double playClock, waterClock;
    private BufferedImage back;
    /** The first rocket is flying, and the camera is still ours to move. */
    private boolean watching;
    private volatile boolean watchLaunch;

    private final Object swap = new Object();
    private BufferedImage front;
    private volatile Thread thread;

    public ColonyViewPanel(Engine engine) {
        this.engine = engine;
        setName(TARGET);
        setLayout(null);
        setBackground(UiColors.BACKGROUND);
        setFocusable(true);
        bar = new BuildBar(this::pick, this::hover);
        add(bar);
        card.setBorder(BorderFactory.createLineBorder(UiColors.PANEL_BORDER));
        card.setBackground(UiColors.PANEL_BACKGROUND);
        card.add(info, java.awt.BorderLayout.CENTER);
        blocker.setForeground(UiColors.WARNING);
        blocker.setBorder(BorderFactory.createEmptyBorder(0, 12, 10, 12));
        card.add(blocker, java.awt.BorderLayout.SOUTH);
        card.setVisible(false);
        add(card, 0);
        listenToMouse();
        listenToKeys();
        setPace(engine.speed());
        engine.addListener(e -> {
            switch (e) {
                case EngineEvent.SpeedChanged sc -> setPace(sc.speed());
                case EngineEvent.BuildingSelected bs -> { selected = bs.buildingId(); refresh(); }
                case EngineEvent.WorldReplaced wr -> { siteId = null; pick(null); refresh(); }
                case EngineEvent.WorldChanged wc -> refresh();
                case EngineEvent.SelectionChanged sc -> refresh();
                default -> { }
            }
        });
        refresh();
    }

    // ---- what is shown ----

    /** The colony on show: the last one selected, or the first there is. */
    public Site site() {
        World w = engine.world();
        if (engine.selection().kind() == Selection.Kind.SITE && w.findSite(engine.selection().id()) != null)
            siteId = engine.selection().id();
        Site s = siteId == null ? null : w.findSite(siteId);
        if (s != null) return s;
        for (Body b : w.bodies) for (Site first : b.sites) { siteId = first.id; return first; }
        return null;
    }

    private void refresh() {
        String before = siteId;
        Site s = site();
        if (s == null) { snapshot = null; return; }
        if (!s.id.equals(before)) {
            camera.set(firstLook(engine.world(), s));
            if (before != null) pick(null);
        }
        snapshot = ColonySnapshot.of(engine.world(), s, engine.queuedCommands());
        for (BuildingType t : BuildBar.TYPES) {
            bar.setWhyNot(t, whyNotAfford(s, t));
            bar.setLocked(t, !Unlocks.open(engine.world(), t));
        }
        if (tool != null && !bar.button(tool).isEnabled()) pick(null);
    }

    /** The depot from the south, or the depot and the nearest river bank while there is no pump on it. */
    private static Camera firstLook(World w, Site s) {
        if (s.buildings.stream().anyMatch(b -> b.type == BuildingType.WATER_PUMP) || !Placement.land(w, s).hasWater()) return HOME;
        Placement.Spot bank = Placement.bestSpot(w, s, BuildingType.WATER_PUMP);
        if (bank == null) return HOME;
        return new Camera(HOME.x() + (bank.x() - HOME.x()) * .5, HOME.y(), HOME.z() + (bank.z() - HOME.z()) * .5,
            HOME.yaw(), HOME.pitch(), HOME.dist());
    }

    /** As {@link Construction#whyNotBuild}, once the buildings already ordered today are paid for. */
    private String whyNotAfford(Site s, BuildingType t) {
        Map<Resource, Double> left = new EnumMap<>(s.stockpile);
        for (Command c : engine.queuedCommands())
            if (c instanceof BuildBuildingCommand bb && bb.siteId().equals(s.id))
                Construction.buildCost(bb.type()).resources().forEach((r, v) -> left.merge(r, -v, Double::sum));
        return Construction.whyNotBuild(engine.world(), left, t);
    }

    public void setDetail(ColonyDetail d) { scale = d.scale(); }

    /** People and machines move a little faster at higher speeds, and stop with the clock. */
    private void setPace(Speed s) { pace = switch (s) { case PAUSED -> 0; case X1 -> 1; case X4 -> 1.7; case X16 -> 2.6; }; }

    // ---- placing ----

    /** Chooses what to place next; null puts the ghost away. */
    void pick(BuildingType t) {
        if (t != null && !bar.button(t).isEnabled()) t = null;
        if (t != tool) turn = 0;
        tool = t;
        bar.setPicked(t);
        if (t != null) requestFocusInWindow();
    }

    BuildingType picked() { return tool; }
    int turn() { return turn; }

    void turnGhost() { if (tool != null) turn = (turn + 1) & 3; }

    /** The corner tile of a building centred under (px, py), or null off the land. */
    private int[] cornerAt(BuildingType t, int q, Point p) {
        double[] at = pickPoint(p);
        if (at == null) return null;
        Footprint f = Footprint.of(t, q);
        return new int[] {(int) Math.floor(at[0] - f.w() / 2.0 + .5), (int) Math.floor(at[2] - f.d() / 2.0 + .5)};
    }

    private double[] pickPoint(Point p) {
        if (p == null || getWidth() == 0 || getHeight() == 0) return null;
        return renderer.pick(p.x * renderer.width() / getWidth(), p.y * renderer.height() / getHeight());
    }

    private void click(Point p, boolean more) {
        ColonySnapshot s = snapshot;
        if (s == null) return;
        BuildingType t = tool;
        if (t != null) {
            int[] c = cornerAt(t, turn, p);
            if (c != null) place(t, c[0], c[1], turn, more);
            return;
        }
        double[] at = pickPoint(p);
        Standing b = at == null ? null : s.at((int) Math.floor(at[0]), (int) Math.floor(at[2]));
        engine.setSelection(Selection.site(s.siteId()));
        engine.selectBuilding(b == null ? 0 : b.id());
    }

    /** Orders a building if it fits; {@code more} keeps it in hand for the next one. */
    boolean place(BuildingType t, int x, int z, int q, boolean more) {
        ColonySnapshot s = snapshot;
        if (s == null || s.whyNot(t, x, z, q) != null) return false;
        engine.enqueue(new BuildBuildingCommand(s.siteId(), t, x, z, q));
        refresh();
        if (!more) pick(null);
        return true;
    }

    /** Shows the forecast card for {@code t}, above its button. */
    private void hover(BuildingType t) {
        Site s = t == null ? null : site();
        card.setVisible(s != null);
        if (s == null) return;
        info.show(BuildForecast.of(engine.world(), s, t), s, engine.world().tech);
        String why = whyNotAfford(s, t);
        blocker.setText(why);
        blocker.setVisible(why != null);
        Dimension d = card.getPreferredSize();
        int mid = bar.getX() + bar.button(t).getX() + bar.button(t).getWidth() / 2;
        int w = Math.min(d.width, getWidth() - 16), h = Math.min(d.height, bar.getY() - 16);
        card.setBounds(Math.clamp(mid - w / 2, 8, Math.max(8, getWidth() - w - 8)), bar.getY() - h - 8, w, h);
        card.validate();
    }

    BuildBar bar() { return bar; }
    boolean cardShown() { return card.isVisible(); }
    String cardText() { return info.text() + (blocker.isVisible() ? blocker.getText() : ""); }

    /** How much of the bottom of the view the bar covers. */
    public int barHeight() { return getHeight() - bar.getY(); }

    @Override public void doLayout() {
        int w = Math.min(getWidth() - 16, 12 * 78);
        bar.setBounds((getWidth() - w) / 2, getHeight() - BuildBar.HEIGHT - 8, w, BuildBar.HEIGHT);
    }

    // ---- input ----

    private void listenToMouse() {
        MouseAdapter ma = new MouseAdapter() {
            private Point last;
            @Override public void mousePressed(MouseEvent e) {
                requestFocusInWindow();
                last = pressedAt = e.getPoint();
                dragged = false;
            }
            @Override public void mouseDragged(MouseEvent e) {
                if (last == null) return;
                mouse = e.getPoint();
                if (!dragged && e.getPoint().distance(pressedAt) < 4) return;
                dragged = true;
                watchLaunch = false;
                double dx = e.getX() - last.x, dy = e.getY() - last.y;
                last = e.getPoint();
                if (SwingUtilities.isLeftMouseButton(e) && !e.isAltDown()) camera.updateAndGet(c -> c.panned(-dx, -dy, ColonyMap.SIZE));
                else camera.updateAndGet(c -> c.turned(-dx * .008, dy * .006));
            }
            @Override public void mouseMoved(MouseEvent e) { mouse = e.getPoint(); }
            @Override public void mouseExited(MouseEvent e) { mouse = null; }
            @Override public void mouseReleased(MouseEvent e) {
                boolean wasClick = last != null && !dragged;
                last = null;
                if (!wasClick) return;
                if (SwingUtilities.isLeftMouseButton(e)) click(e.getPoint(), e.isShiftDown());
                else if (SwingUtilities.isRightMouseButton(e)) pick(null);
            }
            @Override public void mouseWheelMoved(MouseWheelEvent e) {
                watchLaunch = false;
                camera.updateAndGet(c -> c.zoomed(Math.pow(1.08, e.getPreciseWheelRotation())));
            }
        };
        addMouseListener(ma);
        addMouseMotionListener(ma);
        addMouseWheelListener(ma);
    }

    private void listenToKeys() {
        addKeyListener(new KeyAdapter() {
            @Override public void keyPressed(KeyEvent e) {
                if (e.isControlDown() || e.isMetaDown() || e.isAltDown()) return;
                switch (e.getKeyCode()) {
                    case KeyEvent.VK_R -> turnGhost();
                    case KeyEvent.VK_ESCAPE -> {
                        if (tool != null) pick(null); else engine.selectBuilding(0);
                    }
                    default -> held.add(e.getKeyCode());
                }
            }
            @Override public void keyReleased(KeyEvent e) { held.remove(e.getKeyCode()); }
        });
        addFocusListener(new FocusAdapter() {
            @Override public void focusLost(FocusEvent e) { held.clear(); }
        });
    }

    private double held(int plus, int plusAlt, int minus, int minusAlt) {
        return (held.contains(plus) || held.contains(plusAlt) ? 1 : 0) - (held.contains(minus) || held.contains(minusAlt) ? 1 : 0);
    }

    /** Moves the camera by the keys held down. */
    private void glide(double dt) {
        if (held.isEmpty()) return;
        watchLaunch = false;
        double right = held(KeyEvent.VK_D, KeyEvent.VK_RIGHT, KeyEvent.VK_A, KeyEvent.VK_LEFT);
        double down = held(KeyEvent.VK_S, KeyEvent.VK_DOWN, KeyEvent.VK_W, KeyEvent.VK_UP);
        double spin = held(KeyEvent.VK_E, KeyEvent.VK_E, KeyEvent.VK_Q, KeyEvent.VK_Q);
        double out = held(KeyEvent.VK_MINUS, KeyEvent.VK_SUBTRACT, KeyEvent.VK_EQUALS, KeyEvent.VK_ADD);
        camera.updateAndGet(c -> c.panned(right * 520 * dt, down * 520 * dt, ColonyMap.SIZE)
            .turned(spin * 1.6 * dt, 0).zoomed(Math.pow(2.2, out * dt)));
    }

    Camera camera() { return camera.get(); }
    public void setCamera(Camera c) { camera.set(c); }

    // ---- drawing ----

    @Override public void addNotify() {
        super.addNotify();
        if (thread != null) return;
        Thread t = new Thread(this::run, "colony-view");
        t.setDaemon(true);
        thread = t;
        t.start();
    }

    @Override public void removeNotify() {
        Thread t = thread;
        thread = null;
        if (t != null) t.interrupt();
        super.removeNotify();
    }

    private void run() {
        while (thread == Thread.currentThread()) {
            long start = System.nanoTime();
            boolean seen = canBeSeen();
            if (seen) {
                try {
                    draw(getWidth() * scale, getHeight() * scale);
                    repaint();
                } catch (RuntimeException e) {
                    // Keep the game going: say so and try again in a while.
                    LOG.log(Level.SEVERE, "Could not draw the colony", e);
                    start += 1_000_000_000L;
                }
            }
            long spent = (System.nanoTime() - start) / 1_000_000;
            try {
                Thread.sleep(seen ? Math.max(2, FRAME_MS - spent) : 100);
            } catch (InterruptedException e) {
                return;
            }
        }
    }

    private boolean canBeSeen() {
        if (!isShowing() || snapshot == null || getWidth() < 20 || getHeight() < 20) return false;
        Window w = SwingUtilities.getWindowAncestor(this);
        return !(w instanceof Frame f) || (f.getExtendedState() & Frame.ICONIFIED) == 0;
    }

    /** Draws one frame of {@code w} × {@code h} pixels and makes it the one on show. */
    void draw(int w, int h) {
        long now = System.nanoTime();
        double dt = lastFrame == 0 ? 0 : Math.min(.2, (now - lastFrame) / 1e9);
        draw(w, h, dt);
        frameMs = frameMs * .9 + (System.nanoTime() - now) / 1e6 * .1;
    }

    /** As above with {@code dt} seconds gone by, for films and tests. */
    BufferedImage draw(int w, int h, double dt) {
        synchronized (drawing) {
            ColonySnapshot s = snapshot;
            if (s == null) return null;
            lastFrame = System.nanoTime();
            glide(dt);
            waterClock += dt;
            double play = dt * pace;
            playClock += play;
            if (watchLaunch) follow(play);
            else if (Math.abs(camera.get().y() - HOME.y()) > .01) { // back down to the ground afterwards
                double k = 1 - Math.exp(-dt * 2);
                camera.updateAndGet(c -> new Camera(c.x(), c.y() + (HOME.y() - c.y()) * k, c.z(), c.yaw(), c.pitch(), c.dist()));
            }
            Camera c = camera.get();
            boolean still = !c.equals(drawnCamera) || renderer.width() != w || renderer.height() != h;
            renderer.size(w, h);
            if (s != drawnSnapshot) {
                scene.show(s);
                renderer.sky(scene.look().skyTop(), scene.look().skyLow());
                drawnSnapshot = s;
            }
            float[] pad = scene.firstFlight();
            if (pad != null && !watching) { watching = watchLaunch = true; }
            if (pad == null) watching = watchLaunch = false;
            if (scene.advance(play)) { renderer.renderShadows(scene.still()); still = true; }
            if (still) { renderer.renderStatic(scene.still(), c); drawnCamera = c; }
            Mesh moving = scene.moving(playClock);
            overlay(s, moving);
            BufferedImage done = renderer.renderFrame(List.of(moving), waterClock, back);
            synchronized (swap) { back = front; front = done; }
            frames++;
            return done;
        }
    }

    /** Eases the camera towards the pad and up after the first rocket, until the player takes it back. */
    private void follow(double dt) {
        float[] pad = scene.firstFlight();
        if (pad == null) return;
        double k = 1 - Math.exp(-dt * 1.6);
        camera.updateAndGet(c -> new Camera(c.x() + (pad[0] - c.x()) * k, c.y() + (Math.min(scene.flightHeight() * .8, 16) + pad[1] + 2 - c.y()) * k,
            c.z() + (pad[2] - c.z()) * k, c.yaw(), c.pitch() + (.42 - c.pitch()) * k, c.dist() + (34 - c.dist()) * k));
    }

    /** The ghost in hand or the outlines, and the line of words that goes with them. */
    private void overlay(ColonySnapshot s, Mesh moving) {
        Standing sel = s.find(selected);
        if (sel != null) scene.outline(moving, sel, 0x78D0FF);
        BuildingType t = tool;
        int q = turn;
        if (t != null) {
            String name = BuildingCatalog.displayName(t);
            int[] c = mouse == null ? null : cornerAt(t, q, mouse);
            if (c == null) { say(name + ": click where it should go. R turns it, Esc cancels.", false); return; }
            String why = s.whyNot(t, c[0], c[1], q);
            scene.ghost(moving, t, c[0], c[1], q, why == null);
            String ground = why != null ? null : Placement.groundWords(s.land(), t, c[0], c[1], q);
            say(why != null ? why : ground != null ? name + ": click to build, R to turn. " + ground
                : name + ": click to build, R to turn, Shift-click for several, Esc to cancel", why != null);
            return;
        }
        double[] at = mouse == null ? null : pickPoint(mouse);
        Standing b = at == null ? null : s.at((int) Math.floor(at[0]), (int) Math.floor(at[2]));
        if (b != null) {
            if (b != sel) scene.outline(moving, b, 0xFFFFFF);
            String name = BuildingCatalog.displayName(b.type());
            say(b.level() == 0 ? name + ", being built" : name + " L" + b.level()
                + (b.damaged() ? ", damaged" : b.underConstruction() ? ", being upgraded" : ""), false);
        } else if (!s.planned().isEmpty() && pace == 0) say("Work starts when the clock runs.", false);
        else say("Pick a building below. Drag to move, right-drag to turn, wheel to zoom.", false);
    }

    private void say(String text, boolean bad) { hint = text; hintIsBad = bad; }

    String hint() { return hint; }
    int frames() { return frames; }
    /** Average milliseconds to draw a frame lately. */
    public double frameMs() { return frameMs; }

    @Override protected void paintComponent(Graphics g0) {
        super.paintComponent(g0);
        int w = getWidth(), h = getHeight();
        if (w < 20 || h < 20) return;
        // The first paint, and one off screen, can't wait for the drawing thread.
        if (front == null) draw(w * scale, h * scale, 0);
        Graphics2D g = (Graphics2D) g0.create();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        synchronized (swap) { if (front != null) g.drawImage(front, 0, 0, w, h, null); }
        String text = hint;
        if (!text.isEmpty()) {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.setFont(getFont().deriveFont(Font.BOLD, 12f));
            FontMetrics fm = g.getFontMetrics();
            int tw = fm.stringWidth(text), y = bar.getY() - 32;
            g.setColor(new Color(13, 20, 33, 215));
            g.fillRoundRect((w - tw) / 2 - 12, y, tw + 24, 24, 12, 12);
            g.setColor(hintIsBad ? new Color(255, 150, 130) : UiColors.FOREGROUND);
            g.drawString(text, (w - tw) / 2, y + 16);
        }
        g.dispose();
    }
}
