package spacecolony.prototype;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/** Everything standing on the map, split into what stays put and what moves each frame. */
final class Scene {
    static final double BUILD_SECONDS = 7;

    static final class Placed {
        final Models.Type type; final int x, z, turn; final double started;
        Mesh mesh; int layers = -1;
        Placed(Models.Type type, int x, int z, int turn, double started) { this.type = type; this.x = x; this.z = z; this.turn = turn; this.started = started; }
        int w() { return (turn & 1) == 0 ? type.w : type.d; }
        int d() { return (turn & 1) == 0 ? type.d : type.w; }
        double progress(double t) { return Math.min(1, (t - started) / BUILD_SECONDS); }
    }

    final Terrain ground;
    final List<Placed> placed = new ArrayList<>();
    private final Placed[][] at = new Placed[Terrain.N][Terrain.N];
    private final Map<Models.Type, Vox[]> models = new EnumMap<>(Models.Type.class);
    private Mesh groundMesh, trees;
    private final boolean[][] cleared = new boolean[Terrain.N][Terrain.N];
    private final Mesh rocket = Models.rocket().mesh();
    private final List<int[]> pathTiles = new ArrayList<>();
    /** When the rocket lifts off; far future while it waits. */
    double launchAt = 1e18;
    boolean dirty = true;

    Scene(long seed) {
        ground = new Terrain(seed);
        for (int x = 17; x < 44; x++) road(x, 27);
    }

    private void road(int x, int z) {
        if (ground.path[x][z]) return;
        ground.path[x][z] = true;
        pathTiles.add(new int[] {x, z});
        groundMesh = null; trees = null; dirty = true;
    }

    private Vox model(Models.Type t, int turn) {
        return models.computeIfAbsent(t, k -> new Vox[4])[turn & 3] = models.get(t)[turn & 3] != null ? models.get(t)[turn & 3] : Models.of(t).turned(turn);
    }

    /** Why a building can't stand here, or null. */
    String whyNot(Models.Type t, int x, int z, int turn) {
        int w = (turn & 1) == 0 ? t.w : t.d, d = (turn & 1) == 0 ? t.d : t.w;
        if (x < 0 || z < 0 || x + w > Terrain.N || z + d > Terrain.N) return "Off the map";
        boolean wet = false, oreNear = false;
        for (int i = x; i < x + w; i++) for (int k = z; k < z + d; k++) {
            if (at[i][k] != null) return "Something is already here";
            if (ground.path[i][k]) return "A path runs here";
            boolean front = t == Models.Type.PUMP && switch (turn & 3) { case 0 -> k == z + d - 1; case 1 -> i == x; case 2 -> k == z; default -> i == x + w - 1; };
            if (front) { if (!ground.water[i][k]) return "A pump's front must stand in the river"; wet = true; continue; }
            if (ground.water[i][k]) return "Too wet to build on";
            if (ground.height[i][k] != ground.height[t == Models.Type.PUMP ? i : x][t == Models.Type.PUMP ? k : z]) return "The ground isn't level";
        }
        if (t == Models.Type.MINE) {
            for (int i = x - 3; i < x + w + 3; i++) for (int k = z - 3; k < z + d + 3; k++)
                if (i >= 0 && k >= 0 && i < Terrain.N && k < Terrain.N && ground.ore[i][k]) oreNear = true;
            if (!oreNear) return "A mine needs ore within 3 tiles";
        }
        return null;
    }

    Placed place(Models.Type t, int x, int z, int turn, double now) {
        Placed p = new Placed(t, x, z, turn, now);
        for (int i = x; i < x + p.w(); i++) for (int k = z; k < z + p.d(); k++) { at[i][k] = p; }
        for (int i = Math.max(0, x - 1); i < Math.min(Terrain.N, x + p.w() + 1); i++)
            for (int k = Math.max(0, z - 1); k < Math.min(Terrain.N, z + p.d() + 1); k++) cleared[i][k] = true;
        placed.add(p);
        trees = null;
        dirty = true;
        link(p);
        return p;
    }

    /** Lays the shortest path from the building's door to the road. */
    private void link(Placed p) {
        int cx = p.x + p.w() / 2, cz = p.z + p.d() / 2;
        int[] start = switch (p.type == Models.Type.PUMP ? (p.turn + 2) & 3 : p.turn & 3) {
            case 0 -> new int[] {cx, p.z + p.d()}; case 1 -> new int[] {p.x - 1, cz};
            case 2 -> new int[] {cx, p.z - 1}; default -> new int[] {p.x + p.w(), cz}; };
        int n = Terrain.N;
        if (start[0] < 0 || start[1] < 0 || start[0] >= n || start[1] >= n || at[start[0]][start[1]] != null) return;
        int[][] from = new int[n][n];
        ArrayDeque<int[]> q = new ArrayDeque<>();
        q.add(start); from[start[0]][start[1]] = -1;
        while (!q.isEmpty()) {
            int[] c = q.poll();
            if (ground.path[c[0]][c[1]]) {
                int x = c[0], z = c[1];
                while (true) {
                    road(x, z);
                    int f = from[x][z];
                    if (f == -1) return;
                    f--; x = f / n; z = f % n;
                }
            }
            for (int[] s : new int[][] {{0, 1}, {1, 0}, {0, -1}, {-1, 0}}) {
                int x = c[0] + s[0], z = c[1] + s[1];
                if (x < 0 || z < 0 || x >= n || z >= n || from[x][z] != 0 || at[x][z] != null || ground.water[x][z]) continue;
                if (Math.abs(ground.height[x][z] - ground.height[c[0]][c[1]]) > 1) continue;
                from[x][z] = c[0] * n + c[1] + 1;
                q.add(new int[] {x, z});
            }
        }
    }

    private float baseY(Placed p) {
        return p.type == Models.Type.PUMP ? Terrain.PLAIN * Terrain.STEP : ground.y(p.x, p.z);
    }

    /** True if the still scene changed since last asked (building progress included). */
    boolean refresh(double t) {
        for (Placed p : placed) {
            Vox v = model(p.type, p.turn);
            int layers = Math.max(1, (int) Math.round(v.h * p.progress(t)));
            if (layers == p.layers) continue;
            p.layers = layers;
            Mesh m = new Mesh();
            m.add(v.mesh(layers), p.x, baseY(p) + .001f, p.z);
            if (layers < v.h) m.add(Models.scaffold(p.w(), p.d(), Math.min(v.h, 30)).mesh(), p.x, baseY(p), p.z);
            p.mesh = m;
            dirty = true;
        }
        boolean d = dirty;
        dirty = false;
        return d;
    }

    List<Mesh> still() {
        if (groundMesh == null) groundMesh = ground.mesh();
        if (trees == null) trees = growTrees();
        List<Mesh> out = new ArrayList<>(List.of(groundMesh, trees));
        for (Placed p : placed) if (p.mesh != null) out.add(p.mesh);
        return out;
    }

    private Mesh growTrees() {
        Mesh m = new Mesh();
        spacecolony.world.SimplexNoise n = new spacecolony.world.SimplexNoise(99);
        for (int x = 0; x < Terrain.N; x++) for (int z = 0; z < Terrain.N; z++) {
            if (ground.water[x][z] || ground.path[x][z] || cleared[x][z]) continue;
            int h = ground.height[x][z];
            double want = n.fractal(x * .09, z * .09, 5, 3, .5, 2) + (h > Terrain.PLAIN ? .08 : -.22), r = Mesh.hash(x, 8, z);
            if (h > Terrain.PLAIN + 9) continue;
            float fx = x + .3f + (float) Mesh.hash(x, 1, z) * .4f, fz = z + .3f + (float) Mesh.hash(x, 2, z) * .4f, y = h * Terrain.STEP;
            if (r < want * 1.25 && !(ground.nearWater(x, z))) tree(m, fx, y, fz, .8f + (float) Mesh.hash(x, 5, z) * .55f, Mesh.hash(x, 6, z) > (h > Terrain.PLAIN ? .3 : .65), x * 91 + z);
            else if (r > .955) m.box(fx - .15f, y, fz - .15f, .35f, .2f, .3f, 0x9E9A8E, 0);
            else if (r > .87) { m.box(fx, y, fz, .13f, .16f, .13f, 0x7DB548, 0); if (r > .92) m.box(fx + .02f, y + .16f, fz + .02f, .09f, .07f, .09f, r > .94 ? 0xF0C64A : 0xE98FB0, 0); }
        }
        return m;
    }

    private static void tree(Mesh m, float x, float y, float z, float s, boolean pine, int id) {
        double r = Mesh.hash(id, 4, 4);
        if (pine) {
            m.box(x - .07f * s, y, z - .07f * s, .14f * s, .45f * s, .14f * s, 0x6B4A2C, 0);
            int c = Mesh.mix(0x2F6B3A, 0x47853F, r);
            float w = .95f * s, yy = y + .35f * s;
            for (int i = 0; i < 5; i++) { m.box(x - w / 2, yy, z - w / 2, w, .3f * s, w, Mesh.shade(c, .82 + i * .08), 0); yy += .3f * s; w -= .19f * s; }
        } else {
            m.box(x - .08f * s, y, z - .08f * s, .16f * s, .7f * s, .16f * s, 0x7A5634, 0);
            int c = Mesh.mix(0x5C9433, 0x8DB53C, r);
            if (r > .93) c = 0xD98A3A;
            m.box(x - .5f * s, y + .62f * s, z - .42f * s, 1f * s, .5f * s, .84f * s, Mesh.shade(c, .88), 0);
            m.box(x - .4f * s, y + .55f * s, z - .52f * s, .8f * s, .6f * s, 1.04f * s, Mesh.shade(c, .94), 0);
            m.box(x - .34f * s, y + 1.05f * s, z - .34f * s, .68f * s, .34f * s, .68f * s, Mesh.shade(c, 1.06), 0);
        }
    }

    private static final int[] SHIRTS = { 0xE8842C, 0x3C9C94, 0xD8483C, 0x3F6FB5, 0xEFE6D0, 0xE3B93A };

    List<Mesh> moving(double t) {
        Mesh m = new Mesh();
        // Colonists stroll the paths, choosing a new neighbour tile each second and a half.
        for (int i = 0; i < Math.min(34, placed.size() * 4); i++) person(m, i, t);
        for (Placed p : placed) {
            float by = baseY(p);
            if (p.progress(t) < 1) { crane(m, p, by, t); continue; }
            switch (p.type) {
                case MINE -> wheel(m, p, 9.5, 26, 9.5, 4, t * 1.6, by, Models.STEEL);
                case PUMP -> wheel(m, p, 7, 2, 21, 5, -t * .9, by, Models.WOOD);
                case REFINERY -> { smoke(m, p, 5, 30, 5, t, by, 1); smoke(m, p, 11, 24, 5, t + 1.3, by, .7f); }
                case FACTORY -> smoke(m, p, 5, 22, 4, t, by, .8f);
                case HABITAT -> smoke(m, p, 7.5, 23, 6.5, t, by, .5f);
                case SPACEPORT -> {
                    double up = Math.max(0, t - launchAt - 1.2);
                    float lift = (float) (up * up * 1.1);
                    float[] c = at(p, 28, 3, 28, by);
                    if (lift < 60) m.add(rocket, c[0] - 1, c[1] + lift, c[2] - 1);
                    if (t > launchAt) exhaust(m, c, lift, t - launchAt);
                }
                default -> { }
            }
        }
        return List.of(m);
    }

    /** A model point in map units, following the building's turn. */
    private float[] at(Placed p, double vx, double vy, double vz, float by) {
        double w = p.type.w * 8, d = p.type.d * 8, x = vx, z = vz;
        for (int i = 0; i < (p.turn & 3); i++) { double nx = d - z; z = x; x = nx; double s = w; w = d; d = s; }
        return new float[] { (float) (p.x + x / 8), (float) (by + vy / 8), (float) (p.z + z / 8) };
    }

    private void person(Mesh m, int i, double t) {
        if (pathTiles.isEmpty()) return;
        double speed = .65, clock = t * speed + i * 7.31;
        int step = (int) clock;
        int[] a = pathTiles.get((i * 37) % pathTiles.size()), prev = a;
        // Replay the walk from its start each frame: cheap for a prototype, and repeatable.
        for (int k = 0; k <= step % 40; k++) {
            int[] next = a;
            int go = (int) (Mesh.hash(i, k, 5) * 4);
            for (int q = 0; q < 4; q++) {
                int[] s = switch ((go + q) & 3) { case 0 -> new int[] {1, 0}; case 1 -> new int[] {0, 1}; case 2 -> new int[] {-1, 0}; default -> new int[] {0, -1}; };
                int x = a[0] + s[0], z = a[1] + s[1];
                if (x < 0 || z < 0 || x >= Terrain.N || z >= Terrain.N || !ground.path[x][z] || (x == prev[0] && z == prev[1] && q < 3)) continue;
                next = new int[] {x, z};
                break;
            }
            prev = a; a = next;
        }
        double f = clock - step;
        float lane = .3f + (float) Mesh.hash(i, 3, 3) * .4f;
        float x = (float) (prev[0] + (a[0] - prev[0]) * f) + lane, z = (float) (prev[1] + (a[1] - prev[1]) * f) + lane;
        float y = (float) (ground.y(prev[0], prev[1]) * (1 - f) + ground.y(a[0], a[1]) * f) + (float) Math.abs(Math.sin(t * 7 + i)) * .03f;
        int c = SHIRTS[i % SHIRTS.length];
        m.box(x - .07f, y, z - .06f, .14f, .14f, .12f, 0x3B4252, 0);
        m.box(x - .09f, y + .14f, z - .075f, .18f, .19f, .15f, c, 0);
        m.box(x - .07f, y + .33f, z - .07f, .14f, .14f, .14f, 0xE2B48C, 0);
        m.box(x - .08f, y + .44f, z - .08f, .16f, .06f, .16f, i % 3 == 0 ? 0xF0C030 : 0x5A3B22, 0);
        if (i % 4 == 1) m.box(x - .1f, y + .2f, z + .08f, .2f, .16f, .14f, 0xB98A4E, 0);
    }

    private void wheel(Mesh m, Placed p, double cx, double cy, double cz, double r, double a, float by, int rgb) {
        float s = 1 / 8f;
        boolean flat = (p.turn & 1) == 0;
        float[] c = at(p, cx, cy, cz, by);
        for (int i = 0; i < 28; i++) wheelBit(m, c, r, i * Math.PI / 14, flat, rgb, s);
        for (int k = 0; k < 6; k++) for (double q = .5; q < r; q += .8) wheelBit(m, c, q, a + k * Math.PI / 3, flat, Mesh.shade(rgb, .8), s);
        for (int k = 0; k < 6; k++) wheelBit(m, c, r + .7, a + k * Math.PI / 3, flat, Models.DWOOD, s);
    }

    private static void wheelBit(Mesh m, float[] c, double r, double a, boolean flat, int rgb, float s) {
        float along = (float) (Math.cos(a) * r * s), up = (float) (Math.sin(a) * r * s);
        if (flat) m.box(c[0] - s / 2, c[1] + up - s / 2, c[2] + along - s / 2, s, s, s, rgb, 0);
        else m.box(c[0] + along - s / 2, c[1] + up - s / 2, c[2] - s / 2, s, s, s, rgb, 0);
    }

    private void smoke(Mesh m, Placed p, double vx, double vy, double vz, double t, float by, float size) {
        float[] c = at(p, vx, vy, vz, by);
        for (int i = 0; i < 7; i++) {
            double age = (t * .5 + i / 7.0) % 1;
            float s = (float) (size * (.18 + .42 * Math.sin(Math.PI * Math.min(1, age * 1.15))));
            if (s < .05) continue;
            float x = c[0] + (float) (age * 1.3 + Math.sin(i * 9 + age * 4) * .12), y = c[1] + (float) age * 2.5f, z = c[2] - (float) age * .5f;
            m.box(x - s / 2, y, z - s / 2, s, s * .9f, s, Mesh.mix(0xD8D8D4, 0xF6F6F4, age), 0);
        }
    }

    private void crane(Mesh m, Placed p, float by, double t) {
        float x = p.x + .1f, z = p.z + .1f, top = by + 4.6f, w = p.w() * .8f;
        m.box(x, by, z, .16f, 4.6f, .16f, 0xE3B02C, 0);
        m.box(x - .6f, top, z, w + 1, .14f, .16f, 0xE3B02C, 0);
        m.box(x - .7f, top - .25f, z - .05f, .35f, .35f, .26f, 0x50555C, 0);
        float hx = x + w * (float) (.55 + .4 * Math.sin(t * 1.1)), drop = 1.1f + (float) Math.sin(t * 1.9) * .6f;
        m.box(hx, top - drop, z + .05f, .04f, drop, .04f, 0x30343A, 0);
        m.box(hx - .2f, top - drop - .3f, z - .13f, .45f, .3f, .4f, 0xB98A4E, 0);
    }

    private void exhaust(Mesh m, float[] c, float lift, double t) {
        float y = c[1] + lift;
        for (int i = 0; i < 9 && lift < 60; i++) {
            float s = .75f - i * .07f, j = (float) (Mesh.hash(i, (int) (t * 24), 1) - .5) * .18f;
            m.box(c[0] - s / 2 + j, y - .3f - i * .32f, c[2] - s / 2 - j, s, .34f, s, i < 2 ? 0xFFF6D0 : i < 5 ? 0xFFC04A : 0xF27A2A, Mesh.GLOW);
        }
        for (int i = 0; i < 90; i++) {
            double born = i * .035, age = (t - born) / 3.2;
            if (age < 0 || age > 1) continue;
            double a = Mesh.hash(i, 1, 1) * Math.PI * 2, r = .5 + age * (3 + 3 * Mesh.hash(i, 2, 2));
            float s = (float) (.5 + 1.2 * Math.sin(Math.PI * Math.min(1, age * 1.05)) * (.6 + .6 * Mesh.hash(i, 5, 1)));
            m.box(c[0] + (float) (Math.cos(a) * r) - s / 2, c[1] + (float) (age * 1.6 * Mesh.hash(i, 3, 3)), c[2] + (float) (Math.sin(a) * r) - s / 2, s, s * .8f, s, Mesh.mix(0xE9DCC8, 0xF7F7F5, age), 0);
        }
    }

    /** The building about to be placed, see-through, on a green or red plot. */
    Mesh ghost(Models.Type t, int x, int z, int turn) {
        boolean ok = whyNot(t, x, z, turn) == null;
        Mesh src = model(t, turn).mesh(), m = new Mesh();
        int gx = Math.max(0, Math.min(Terrain.N - 1, x)), gz = Math.max(0, Math.min(Terrain.N - 1, z));
        float y = t == Models.Type.PUMP ? Terrain.PLAIN * Terrain.STEP : ground.y(gx, gz);
        int tint = ok ? 0x6CFF8A : 0xFF5A48;
        for (int i = 0; i < src.n; i++) src.col[i] = (src.col[i] & 0x07000000) | Mesh.mix(Mesh.shade(src.col[i] & 0xffffff, ((src.col[i] >> 24) & 7) == 2 ? 1 : .8), tint, .45) | Mesh.GHOST << 27;
        m.add(src, x, y + .02f, z);
        int w = (turn & 1) == 0 ? t.w : t.d, d = (turn & 1) == 0 ? t.d : t.w;
        for (int i = x; i < x + w; i++) for (int k = z; k < z + d; k++)
            if (i >= 0 && k >= 0 && i < Terrain.N && k < Terrain.N) m.face(Mesh.PY, i + .04f, Math.max(Terrain.WATER_Y, ground.y(i, k)) + .015f, k + .04f, .92f, .92f, tint, Mesh.GLOW);
        return m;
    }
}
