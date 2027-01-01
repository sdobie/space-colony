package spacecolony.voxel;

import java.awt.image.BufferedImage;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class VoxelRendererTest {
    private static final int RED = 0xC02020, GREEN = 0x20C020, GREY = 0x909090;
    /** Straight down on the middle of a 16-tile map. */
    private static final Camera DOWN = new Camera(8, 0, 8, 0, Camera.MAX_PITCH, 30);

    private static Mesh ground() {
        Mesh m = new Mesh();
        m.face(Mesh.PY, 0, 0, 0, 16, 16, GREY, Mesh.PLAIN);
        return m;
    }

    private static BufferedImage draw(VoxelRenderer r, Camera c, Mesh... meshes) {
        List<Mesh> all = List.of(meshes);
        r.renderShadows(all);
        r.renderStatic(all, c);
        return r.renderFrame(List.of(), 0, null);
    }

    private static VoxelRenderer renderer(int w, int h) {
        VoxelRenderer r = new VoxelRenderer(16);
        r.size(w, h);
        return r;
    }

    private static boolean reddish(int rgb) { return ((rgb >> 16) & 255) > 2 * ((rgb >> 8) & 255); }
    private static int brightness(int rgb) { return ((rgb >> 16) & 255) + ((rgb >> 8) & 255) + (rgb & 255); }

    @Test void nearerFaceHidesFarther_whateverTheOrder() {
        Mesh high = new Mesh(), low = new Mesh();
        high.box(7, 3, 7, 2, .2f, 2, RED, Mesh.PLAIN);
        low.box(7, 0, 7, 2, .2f, 2, GREEN, Mesh.PLAIN);
        assertTrue(reddish(draw(renderer(200, 160), DOWN, high, low).getRGB(100, 80)));
        assertTrue(reddish(draw(renderer(200, 160), DOWN, low, high).getRGB(100, 80)));
    }

    @Test void facesPointingAwayAreSkipped() {
        Mesh under = new Mesh();
        under.face(Mesh.NY, 0, 0, 0, 16, 16, RED, Mesh.PLAIN);
        VoxelRenderer r = renderer(200, 160);
        draw(r, DOWN, under);
        assertNull(r.pick(100, 80));
    }

    @Test void aBoxShadesTheGroundAwayFromTheSun() {
        Mesh box = new Mesh();
        box.box(7, 0, 7, 2, 3, 2, RED, Mesh.PLAIN);
        VoxelRenderer r = renderer(400, 320);
        BufferedImage img = draw(r, DOWN, ground(), box);
        // The sun shines towards -x and +z.
        int away = brightness(img.getRGB(pixelX(r, 6.2, 8.4), pixelY(r, 6.2, 8.4)));
        int towards = brightness(img.getRGB(pixelX(r, 10.5, 7), pixelY(r, 10.5, 7)));
        assertTrue(away < towards * .75, away + " against " + towards);
    }

    @Test void pickReturnsThePointUnderAPixel() {
        VoxelRenderer r = renderer(400, 320);
        Mesh box = new Mesh();
        box.box(7, 0, 7, 2, 3, 2, RED, Mesh.PLAIN);
        draw(r, new Camera(8, 0, 8, 0, .9, 20), ground(), box);
        double[] mid = r.pick(200, 160);
        assertEquals(8, mid[0], .2);
        assertTrue(mid[1] > .1 && mid[1] < 3, "on the box: " + mid[1]);
        double[] low = r.pick(200, 300);
        assertEquals(0, low[1], .05);
        assertTrue(low[2] > 9);
        assertNull(r.pick(-1, 5));
        assertNull(r.pick(400, 5));
    }

    @Test void resizingWorks_andFramesAreReusedOnlyAtTheSameSize() {
        VoxelRenderer r = renderer(200, 160);
        BufferedImage a = draw(r, DOWN, ground());
        assertSame(a, r.renderFrame(List.of(), 1, a));
        r.size(90, 70);
        r.renderStatic(List.of(ground()), DOWN);
        BufferedImage b = r.renderFrame(List.of(), 0, a);
        assertEquals(90, b.getWidth());
        assertEquals(70, b.getHeight());
        assertNotNull(r.pick(45, 35));
    }

    @Test void movingThingsLeaveNoTrace() {
        VoxelRenderer r = renderer(200, 160);
        int before = draw(r, DOWN, ground()).getRGB(100, 80);
        Mesh m = new Mesh();
        m.box(7, 1, 7, 2, 1, 2, RED, Mesh.PLAIN);
        assertTrue(reddish(r.renderFrame(List.of(m), 0, null).getRGB(100, 80)));
        assertEquals(before, r.renderFrame(List.of(), 0, null).getRGB(100, 80));
    }

    private static Light night(float lamps, float power) {
        return new Light(.2f, .2f, .3f, .5f, .5f, .6f, 0x0B1430, 0x24365C, 0x503010, 0, lamps, power, 0, null);
    }

    /** Pixels as bright as a lit window, where the whole view is one wall of {@code material}. */
    private static int lit(int material, Light l) {
        Mesh wall = new Mesh();
        wall.face(Mesh.PY, 0, 0, 0, 16, 16, material == Mesh.LAMP ? 0xFFE3A6 : 0x4F8FAE, material);
        VoxelRenderer r = renderer(200, 160);
        r.light(l);
        BufferedImage img = draw(r, DOWN, wall);
        int n = 0;
        for (int x = 0; x < 200; x += 2) for (int y = 0; y < 160; y += 2) if (((img.getRGB(x, y) >> 16) & 255) > 200) n++;
        return n;
    }

    @Test void lampsGoOutWithThePower() {
        int all = lit(Mesh.LAMP, night(1, 1));
        assertTrue(all > 3000);
        assertEquals(0, lit(Mesh.LAMP, night(1, 0)));
        int half = lit(Mesh.LAMP, night(1, .5f));
        assertTrue(half > all * .3 && half < all * .7, "about half the rooms: " + half);
    }

    @Test void eveningWindowsLightUpOnlyAtNightAndWithPower() {
        assertEquals(0, lit(Mesh.EVENING, Light.day(0, 0)));
        assertTrue(lit(Mesh.EVENING, night(1, 1)) > lit(Mesh.LAMP, night(1, 1)) * .8);
        assertEquals(0, lit(Mesh.EVENING, night(1, 0)));
    }

    @Test void lightChangesWithoutDrawingTheStillSceneAgain() {
        VoxelRenderer r = renderer(200, 160);
        int day = brightness(draw(r, DOWN, ground()).getRGB(100, 80));
        r.light(night(0, 1));
        assertTrue(brightness(r.renderFrame(List.of(), 0, null).getRGB(100, 80)) < day * .7);
        r.light(Light.day(0x70A8D6, 0xD0E0EC));
        assertEquals(day, brightness(r.renderFrame(List.of(), 0, null).getRGB(100, 80)));
    }

    @Test void cameraStaysOnTheMap() {
        Camera c = DOWN.panned(1e6, 1e6, 16).zoomed(100).turned(0, 9);
        assertTrue(c.x() <= 12 && c.z() <= 12);
        assertEquals(Camera.MAX_DIST, c.dist());
        assertEquals(Camera.MAX_PITCH, c.pitch());
    }

    /** Finds the pixel showing a ground point by asking {@code pick}. */
    private static int pixelX(VoxelRenderer r, double x, double z) { return find(r, x, z)[0]; }
    private static int pixelY(VoxelRenderer r, double x, double z) { return find(r, x, z)[1]; }
    private static int[] find(VoxelRenderer r, double x, double z) {
        int[] best = null;
        double near = 1e9;
        for (int i = 0; i < r.width(); i++) for (int j = 0; j < r.height(); j++) {
            double[] p = r.pick(i, j);
            if (p == null || p[1] > .05) continue;
            double d = Math.hypot(p[0] - x, p[2] - z);
            if (d < near) { near = d; best = new int[] {i, j}; }
        }
        assertTrue(near < .3, "ground point not visible");
        return best;
    }
}
