package spacecolony.ui.colony;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import spacecolony.sim.BuildingType;
import spacecolony.sim.Footprint;
import spacecolony.ui.colony.ColonySnapshot.Planned;
import spacecolony.ui.colony.ColonySnapshot.Standing;
import spacecolony.voxel.Mesh;
import spacecolony.voxel.VoxelModel;
import spacecolony.world.ColonyMap;

/**
 * A colony as meshes: land, paths and buildings that stay put, and the people, cranes, wheels and
 * smoke that move. Follows whatever {@link ColonySnapshot} it was last shown. Used by one thread
 * at a time.
 */
final class ColonyScene {
    private static final int N = ColonyMap.SIZE;
    /** A day's new layers go up one at a time over about this many seconds, a little under a day at 1×. */
    private static final double RISE_SECONDS = 2.4;
    private static final int DEPOT = ColonyMap.SQUARE + 1;
    private static final int MAX_PEOPLE = 40;
    private static final int[] SHIRTS = { 0xE8842C, 0x3C9C94, 0xD8483C, 0x3F6FB5, 0xEFE6D0, 0xE3B93A };

    /** A building as drawn: how many layers show, and the mesh for that. */
    private static final class Shown {
        Standing b;
        int layers;
        double wait;
        Mesh mesh;
    }

    private static final class Walker { int x, z, fromX, fromZ; double f; }

    private ColonySnapshot now;
    private LandMesh.Look look;
    private final Map<Integer, Shown> shown = new HashMap<>();
    private Mesh ground, plants, paving, depot;
    private boolean[][] path = new boolean[N][N];
    private final List<int[]> pathTiles = new ArrayList<>();
    private final List<Walker> walkers = new ArrayList<>();
    private final Random random = new Random(1);
    private boolean dirty;

    LandMesh.Look look() { return look; }

    /** Takes in the latest state of the colony. */
    void show(ColonySnapshot s) {
        boolean newLand = now == null || now.land() != s.land();
        if (newLand) {
            look = LandMesh.Look.of(s.bodyId());
            ground = LandMesh.ground(s.land(), look);
            depot = new Mesh();
            depot.add(BuildingModels.depot().mesh(), DEPOT, s.land().y(DEPOT, DEPOT), DEPOT);
            shown.clear();
            walkers.clear();
            dirty = true;
        }
        boolean moved = newLand;
        if (shown.keySet().removeIf(id -> s.find(id) == null)) moved = true;
        for (Standing b : s.buildings()) {
            Shown old = shown.get(b.id());
            if (old == null) {
                Shown fresh = new Shown();
                fresh.b = b;
                // One already half up when first seen starts there; a new order starts from the ground.
                fresh.layers = target(b);
                shown.put(b.id(), fresh);
                moved = true;
            } else {
                boolean same = old.b.level() == b.level() && old.b.damaged() == b.damaged()
                    && old.b.underConstruction() == b.underConstruction();
                // A finished first level still rises to its full height; an upgrade shows at once.
                if (old.b.level() >= 1 && b.level() != old.b.level()) old.layers = target(b);
                old.b = b;
                if (!same) old.mesh = null;
            }
        }
        now = s;
        if (moved) { layPaths(); dirty = true; }
        int people = s.population() <= 0 ? 0 : Math.min(MAX_PEOPLE, 2 + s.population() / 12);
        while (walkers.size() > people) walkers.removeLast();
        while (walkers.size() < people) walkers.add(new Walker());
        for (Walker w : walkers) if (!path[w.x][w.z] || !path[w.fromX][w.fromZ]) spawn(w);
    }

    private static VoxelModel model(Standing b) { return BuildingModels.get(b.type(), b.level(), b.turn(), b.damaged()); }

    private static int target(Standing b) {
        int top = model(b).top();
        return b.level() >= 1 ? top : Math.max(1, (int) Math.round(top * b.progress()));
    }

    /** How many layers of a building stand, for tests. */
    int layers(int id) { return shown.get(id).layers; }

    /** Moves time on by {@code dt} seconds; true when the still scene must be drawn again. */
    boolean advance(double dt) {
        if (now == null) return false;
        for (Shown s : shown.values()) {
            int target = target(s.b);
            s.wait += dt;
            double each = Math.min(.4, RISE_SECONDS / Math.max(1, target - s.layers));
            if (s.layers < target && s.wait >= each) {
                s.layers = Math.min(target, s.layers + (int) (s.wait / each));
                s.wait = 0;
                s.mesh = null;
            } else if (s.layers > target) { s.layers = target; s.mesh = null; }
            if (s.mesh == null) { s.mesh = build(s); dirty = true; }
        }
        for (Walker w : walkers) walk(w, dt * .65);
        boolean d = dirty;
        dirty = false;
        return d;
    }

    private Mesh build(Shown s) {
        Standing b = s.b;
        VoxelModel v = model(b);
        Mesh m = new Mesh();
        float y = now.land().y(b.x(), b.z());
        m.add(v.mesh(s.layers), b.x(), y + .001f, b.z());
        if (b.underConstruction() || s.layers < v.top()) {
            Footprint f = Footprint.of(b.type(), b.turn());
            m.add(BuildingModels.scaffold(f.w(), f.d(), Math.min(v.top(), 34)).mesh(), b.x(), y, b.z());
        }
        return m;
    }

    /** Everything that stays put. */
    List<Mesh> still() {
        List<Mesh> out = new ArrayList<>(List.of(ground, paving, plants, depot));
        for (Shown s : shown.values()) if (s.mesh != null) out.add(s.mesh);
        return out;
    }

    // ---- paths ----

    /** Joins every door to the depot's square by the shortest way round the buildings. */
    private void layPaths() {
        ColonyMap land = now.land();
        boolean[][] taken = new boolean[N][N], cleared = new boolean[N][N];
        path = new boolean[N][N];
        for (int x = 0; x < N; x++) for (int z = 0; z < N; z++) if (ColonyMap.inSquare(x, z)) {
            boolean depotHere = x >= DEPOT && z >= DEPOT && x < DEPOT + 2 && z < DEPOT + 2;
            taken[x][z] = depotHere;
            path[x][z] = !depotHere;
            cleared[x][z] = true;
        }
        for (Standing b : now.buildings()) {
            Footprint f = Footprint.of(b.type(), b.turn());
            for (int x = b.x() - 1; x <= b.x() + f.w(); x++) for (int z = b.z() - 1; z <= b.z() + f.d(); z++) {
                if (!ColonyMap.inside(x, z)) continue;
                cleared[x][z] = true;
                if (x >= b.x() && z >= b.z() && x < b.x() + f.w() && z < b.z() + f.d()) taken[x][z] = true;
            }
        }
        for (Standing b : now.buildings()) link(land, taken, b);
        pathTiles.clear();
        for (int x = 0; x < N; x++) for (int z = 0; z < N; z++) if (path[x][z]) {
            pathTiles.add(new int[] {x, z});
            cleared[x][z] = true;
        }
        paving = LandMesh.paving(land, path);
        plants = LandMesh.scatter(land, look, cleared);
    }

    /** The tile outside a building's door. */
    static int[] door(BuildingType t, int x, int z, int turn) {
        Footprint f = Footprint.of(t, turn);
        int cx = x + f.w() / 2, cz = z + f.d() / 2;
        return switch (turn & 3) {
            case 0 -> new int[] {cx, z + f.d()};
            case 1 -> new int[] {x - 1, cz};
            case 2 -> new int[] {cx, z - 1};
            default -> new int[] {x + f.w(), cz};
        };
    }

    private void link(ColonyMap land, boolean[][] taken, Standing b) {
        int[] start = door(b.type(), b.x(), b.z(), b.turn());
        if (!ColonyMap.inside(start[0], start[1]) || taken[start[0]][start[1]] || land.water(start[0], start[1])) return;
        int[][] from = new int[N][N]; // 0 unseen, -1 the start, else 1 + the tile we came from
        ArrayDeque<int[]> q = new ArrayDeque<>();
        q.add(start);
        from[start[0]][start[1]] = -1;
        while (!q.isEmpty()) {
            int[] c = q.poll();
            if (path[c[0]][c[1]]) {
                for (int x = c[0], z = c[1]; ; ) {
                    path[x][z] = true;
                    int f = from[x][z];
                    if (f == -1) return;
                    x = (f - 1) / N;
                    z = (f - 1) % N;
                }
            }
            for (int[] s : STEPS) {
                int x = c[0] + s[0], z = c[1] + s[1];
                if (!ColonyMap.inside(x, z) || from[x][z] != 0 || taken[x][z] || land.water(x, z)) continue;
                if (Math.abs(land.height(x, z) - land.height(c[0], c[1])) > 1) continue;
                from[x][z] = c[0] * N + c[1] + 1;
                q.add(new int[] {x, z});
            }
        }
    }

    private static final int[][] STEPS = {{0, 1}, {1, 0}, {0, -1}, {-1, 0}};

    boolean isPath(int x, int z) { return path[x][z]; }

    // ---- people ----

    private void spawn(Walker w) {
        int[] t = pathTiles.get(random.nextInt(pathTiles.size()));
        w.x = w.fromX = t[0];
        w.z = w.fromZ = t[1];
        w.f = random.nextDouble();
    }

    private void walk(Walker w, double step) {
        w.f += step;
        if (w.f < 1) return;
        w.f -= (int) w.f;
        int px = w.fromX, pz = w.fromZ, go = random.nextInt(4);
        w.fromX = w.x;
        w.fromZ = w.z;
        // Turn back only at a dead end.
        for (int q = 0; q < 4; q++) {
            int[] s = STEPS[(go + q) & 3];
            int x = w.fromX + s[0], z = w.fromZ + s[1];
            if (ColonyMap.inside(x, z) && path[x][z] && (x != px || z != pz)) { w.x = x; w.z = z; return; }
        }
        w.x = px;
        w.z = pz;
    }

    // ---- everything that moves ----

    /** {@code time}: seconds of game animation, which stops while the game is paused. */
    Mesh moving(double time) {
        Mesh m = new Mesh();
        if (now == null) return m;
        for (int i = 0; i < walkers.size(); i++) person(m, walkers.get(i), i, time);
        for (Shown s : shown.values()) {
            Standing b = s.b;
            float y = now.land().y(b.x(), b.z());
            VoxelModel v = model(b);
            if (b.damaged()) smoke(m, b, Footprint.of(b.type()).w() * 4, v.top() * .55, Footprint.of(b.type()).d() * 4, time, y, .8f, 0x2E2B2A, 0x6A6664);
            if (b.underConstruction() || s.layers < v.top()) { crane(m, b, y, v.top() / 8f, time); continue; }
            if (!b.working()) continue;
            switch (b.type()) {
                case MINE -> wheel(m, b, 9.5, 25.5, 10, 3.6, time * 1.6, y);
                case REFINERY -> {
                    smoke(m, b, 4.5, 31, 5, time, y, .6f, 0xD8D8D4, 0xF6F6F4);
                    if (b.level() >= 2) smoke(m, b, 9.5, 26, 5, time + 1.3, y, .45f, 0xD8D8D4, 0xF6F6F4);
                }
                case FURNACE -> {
                    smoke(m, b, 4.5, 22, 4, time, y, .5f, 0xB8B4AE, 0xEFEDEA);
                    if (b.level() >= 2) smoke(m, b, 9.5, 19, 4, time + 1.1, y, .4f, 0xB8B4AE, 0xEFEDEA);
                }
                default -> { }
            }
        }
        for (Planned p : now.planned()) m.add(BuildingModels.get(p.type(), 1, p.turn(), false).mesh().ghost(0x8FD0FF, .55), p.x(), now.land().y(p.x(), p.z()) + .02f, p.z());
        return m;
    }

    /** The building about to be placed, see-through, on a green or red plot. */
    void ghost(Mesh into, BuildingType t, int x, int z, int turn, boolean fits) {
        ColonyMap land = now.land();
        int tint = fits ? 0x6CFF8A : 0xFF5A48;
        Footprint f = Footprint.of(t, turn);
        float y = land.y(Math.clamp(x, 0, N - 1), Math.clamp(z, 0, N - 1));
        into.add(BuildingModels.get(t, 1, turn, false).mesh().ghost(tint, .45), x, y + .02f, z);
        for (int i = x; i < x + f.w(); i++) for (int k = z; k < z + f.d(); k++)
            if (ColonyMap.inside(i, k)) into.face(Mesh.PY, i + .04f, Math.max(land.water(i, k) ? ColonyMap.WATER_Y : 0, land.y(i, k)) + .03f,
                k + .04f, .92f, .92f, tint, Mesh.GLOW);
        int[] d = door(t, x, z, turn);
        if (ColonyMap.inside(d[0], d[1])) into.face(Mesh.PY, d[0] + .25f, land.y(d[0], d[1]) + .04f, d[1] + .25f, .5f, .5f, 0xFFFFFF, Mesh.GLOW);
    }

    /** A bright frame on the ground around a building. */
    void outline(Mesh into, Standing b, int rgb) {
        Footprint f = Footprint.of(b.type(), b.turn());
        float y = now.land().y(b.x(), b.z()), t = .1f, x = b.x() - t, z = b.z() - t, w = f.w() + 2 * t, d = f.d() + 2 * t;
        into.box(x, y, z, w, .12f, t, rgb, Mesh.GLOW);
        into.box(x, y, z + d - t, w, .12f, t, rgb, Mesh.GLOW);
        into.box(x, y, z, t, .12f, d, rgb, Mesh.GLOW);
        into.box(x + w - t, y, z, t, .12f, d, rgb, Mesh.GLOW);
    }

    /** A model point in map units, following the building's turn. */
    private static float[] at(Standing b, double vx, double vy, double vz, float y) {
        Footprint f = Footprint.of(b.type());
        double w = f.w() * 8, d = f.d() * 8, x = vx, z = vz;
        for (int i = 0; i < (b.turn() & 3); i++) {
            double nx = d - z;
            z = x;
            x = nx;
            double s = w;
            w = d;
            d = s;
        }
        return new float[] { (float) (b.x() + x / 8), (float) (y + vy / 8), (float) (b.z() + z / 8) };
    }

    private void person(Mesh m, Walker w, int i, double t) {
        double f = w.f;
        float lane = .3f + (float) Mesh.hash(i, 3, 3) * .4f;
        float x = (float) (w.fromX + (w.x - w.fromX) * f) + lane, z = (float) (w.fromZ + (w.z - w.fromZ) * f) + lane;
        float y = (float) (now.land().y(w.fromX, w.fromZ) * (1 - f) + now.land().y(w.x, w.z) * f) + .02f
            + (float) Math.abs(Math.sin(t * 7 + i)) * .03f;
        boolean suit = !now.land().living();
        m.box(x - .07f, y, z - .06f, .14f, .14f, .12f, suit ? 0xC9CDD2 : 0x3B4252, Mesh.PLAIN);
        m.box(x - .09f, y + .14f, z - .075f, .18f, .19f, .15f, suit ? 0xEDEFF1 : SHIRTS[i % SHIRTS.length], Mesh.PLAIN);
        if (suit) {
            m.box(x - .09f, y + .33f, z - .09f, .18f, .18f, .18f, 0xE3A83C, Mesh.PLAIN);
            m.box(x - .07f, y + .17f, z - .15f, .14f, .17f, .08f, SHIRTS[i % SHIRTS.length], Mesh.PLAIN);
            return;
        }
        m.box(x - .07f, y + .33f, z - .07f, .14f, .14f, .14f, Mesh.mix(0xE8BE98, 0x7A4E30, Mesh.hash(i, 9, 2)), Mesh.PLAIN);
        m.box(x - .08f, y + .44f, z - .08f, .16f, .06f, .16f, i % 3 == 0 ? 0xF0C030 : 0x5A3B22, Mesh.PLAIN);
        if (i % 4 == 1) m.box(x - .1f, y + .2f, z + .08f, .2f, .16f, .14f, 0xB98A4E, Mesh.PLAIN);
    }

    private static void wheel(Mesh m, Standing b, double cx, double cy, double cz, double r, double a, float y) {
        boolean flat = (b.turn() & 1) == 0;
        float[] c = at(b, cx, cy, cz, y);
        for (int i = 0; i < 28; i++) wheelBit(m, c, r, i * Math.PI / 14, flat, BuildingModels.CHARCOAL);
        for (int k = 0; k < 6; k++) for (double q = .5; q < r; q += .8)
            wheelBit(m, c, q, a + k * Math.PI / 3, flat, Mesh.shade(BuildingModels.CHARCOAL, .8));
        for (int k = 0; k < 6; k++) wheelBit(m, c, r + .7, a + k * Math.PI / 3, flat, BuildingModels.ORANGE);
    }

    private static void wheelBit(Mesh m, float[] c, double r, double a, boolean flat, int rgb) {
        float s = 1 / 8f, along = (float) (Math.cos(a) * r * s), up = (float) (Math.sin(a) * r * s);
        if (flat) m.box(c[0] - s / 2, c[1] + up - s / 2, c[2] + along - s / 2, s, s, s, rgb, Mesh.PLAIN);
        else m.box(c[0] + along - s / 2, c[1] + up - s / 2, c[2] - s / 2, s, s, s, rgb, Mesh.PLAIN);
    }

    private static void smoke(Mesh m, Standing b, double vx, double vy, double vz, double t, float y, float size,
                              int from, int to) {
        float[] c = at(b, vx, vy, vz, y);
        for (int i = 0; i < 7; i++) {
            double age = (t * .5 + i / 7.0) % 1;
            float s = (float) (size * (.18 + .42 * Math.sin(Math.PI * Math.min(1, age * 1.15))));
            if (s < .05) continue;
            float x = c[0] + (float) (age * 1.3 + Math.sin(i * 9 + age * 4) * .12), up = c[1] + (float) age * 2.5f, z = c[2] - (float) age * .5f;
            m.box(x - s / 2, up, z - s / 2, s, s * .9f, s, Mesh.mix(from, to, age), Mesh.PLAIN);
        }
    }

    private static void crane(Mesh m, Standing b, float y, float height, double t) {
        float tall = height + 1.5f, x = b.x() + .1f, z = b.z() + .1f, top = y + tall, w = Footprint.of(b.type(), b.turn()).w() * .8f;
        m.box(x, y, z, .16f, tall, .16f, 0xE3B02C, Mesh.PLAIN);
        m.box(x - .6f, top, z, w + 1, .14f, .16f, 0xE3B02C, Mesh.PLAIN);
        m.box(x - .7f, top - .25f, z - .05f, .35f, .35f, .26f, 0x50555C, Mesh.PLAIN);
        float hx = x + w * (float) (.55 + .4 * Math.sin(t * 1.1)), drop = .9f + (float) Math.sin(t * 1.9) * .4f;
        m.box(hx, top - drop, z + .05f, .04f, drop, .04f, 0x30343A, Mesh.PLAIN);
        m.box(hx - .2f, top - drop - .3f, z - .13f, .45f, .3f, .4f, 0xB98A4E, Mesh.PLAIN);
    }
}
