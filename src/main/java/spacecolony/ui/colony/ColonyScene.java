package spacecolony.ui.colony;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import spacecolony.sim.BuildingType;
import spacecolony.sim.Construction;
import spacecolony.sim.Footprint;
import spacecolony.sim.Placement;
import spacecolony.ui.colony.ColonySnapshot.Planned;
import spacecolony.ui.colony.ColonySnapshot.Standing;
import spacecolony.voxel.Light;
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
    private static final int DEPOT = ColonyMap.SQUARE + 1, BAY_ROW = DEPOT + 2;
    /** Seconds from one state of a field to the next. */
    private static final double SEASON = 12;
    /** A building as drawn: how many layers show, and the mesh for that. */
    private static final class Shown {
        Standing b;
        int layers;
        double wait;
        Mesh mesh;
        /** What stands in its fields, for a farm. */
        BuildingModels.Field field;
    }

    /** What is on show, and what we were last told, which differ while a meteor falls. */
    private ColonySnapshot now, latest;
    /** Tiles with something on them, a path or water, and the depot's bays. */
    private boolean[][] built = new boolean[N][N];
    private final boolean[][] bays = new boolean[N][N];
    private Look look;
    private final Map<Integer, Shown> shown = new HashMap<>();
    private Mesh ground, plants, paving, depot, craters;
    private boolean[][] path = new boolean[N][N];
    private final Stores stores = new Stores();
    private final Townsfolk people = new Townsfolk();
    private final Flights flights = new Flights();
    private final Meteors meteors = new Meteors();
    private List<Meteors.Crater> holes = List.of();
    private boolean dirty;
    /** How the fields are getting on, how dark it is, and the air and power on show, which change gently. */
    private double season, night, dust, power = 1;

    Look look() { return look; }

    /** Takes in the latest state of the colony. */
    void show(ColonySnapshot told) {
        boolean elsewhere = now == null || now.land() != told.land();
        if (elsewhere) meteors.clear();
        meteors.show(told, elsewhere);
        ColonySnapshot s = beforeImpact(told);
        boolean newLand = elsewhere;
        if (newLand) {
            look = Look.of(s.bodyId());
            ground = LandMesh.ground(s.land(), look);
            ground.add(LandMesh.floats(s.land()), 0, 0, 0);
            depot = new Mesh();
            float y = s.land().y(DEPOT, DEPOT);
            depot.add(BuildingModels.depot().recoloured(look.style().recolour(false)).mesh(), DEPOT, y, DEPOT);
            Stores.bays(depot, ColonyMap.SQUARE, y + .02f, BAY_ROW);
            shown.clear();
            people.clear();
            dust = s.town().dust();
            power = s.town().power();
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
                if (!same || b.type() == BuildingType.SPACEPORT && b.underConstruction()) old.mesh = null;
            }
        }
        now = s;
        latest = told;
        if (moved || !holes.equals(meteors.craters(s, built))) { layPaths(); dirty = true; }
        stores.show(s.town().stock(), ColonyMap.SQUARE, s.land().y(DEPOT, DEPOT) + .02f, BAY_ROW, DEPOT, DEPOT);
        flights.show(s, newLand);
        people.show(s, path, bays, new int[] {DEPOT + 2, DEPOT + 1});
    }

    /** What a meteor is still falling towards looks whole until it lands. */
    private ColonySnapshot beforeImpact(ColonySnapshot s) {
        if (!meteors.falling()) return s;
        return new ColonySnapshot(s.siteId(), s.bodyId(), s.land(), s.buildings().stream().map(b -> meteors.coming(b.id()) ? b.unhurt() : b).toList(),
            s.planned(), s.population(), s.day(), s.town(), s.ships(), s.left(), s.strikes());
    }

    private VoxelModel model(Standing b) { return BuildingModels.get(b.type(), b.level(), b.turn(), b.damaged(), look.style()); }

    private BuildingModels.Field field(Standing b) {
        if (b.type() != BuildingType.FARM || b.damaged()) return null;
        if (b.dry()) return BuildingModels.Field.DRY;
        // Neighbours are at different points of the year, but all change together.
        return BuildingModels.Field.values()[(int) ((season / SEASON + 3 + b.id() % 3 * 2) % 6)];
    }

    private int target(Standing b) {
        int top = model(b).top();
        return b.level() >= 1 ? top : Math.max(1, (int) Math.round(top * b.progress()));
    }

    /** How many layers of a building stand, for tests. */
    int layers(int id) { return shown.get(id).layers; }

    /** Moves time on by {@code dt} seconds; true when the still scene must be drawn again. */
    boolean advance(double dt) { return advance(dt, dt); }

    /** As above, with {@code real} seconds gone by outside the game, which may be paused. */
    boolean advance(double dt, double real) {
        if (now == null) return false;
        if (meteors.advance(real)) show(latest);
        season += dt;
        double ease = 1 - Math.exp(-real * 1.5);
        dust += (now.town().dust() - dust) * ease;
        power += (now.town().power() - power) * ease;
        for (Shown s : shown.values()) {
            int target = target(s.b);
            s.wait += dt;
            double each = Math.min(.4, RISE_SECONDS / Math.max(1, target - s.layers));
            if (s.layers < target && s.wait >= each) {
                s.layers = Math.min(target, s.layers + (int) (s.wait / each));
                s.wait = 0;
                s.mesh = null;
            } else if (s.layers > target) { s.layers = target; s.mesh = null; }
            if (s.b.working() || s.b.dry() || s.field == null) {
                BuildingModels.Field f = field(s.b);
                if (f != s.field) { s.field = f; s.mesh = null; }
            }
            if (s.mesh == null) { s.mesh = build(s); dirty = true; }
        }
        people.advance(dt, night);
        flights.advance(dt);
        boolean d = dirty;
        dirty = false;
        return d;
    }

    private Mesh build(Shown s) {
        Standing b = s.b;
        VoxelModel v = s.field == null || b.damaged() ? model(b) : BuildingModels.farm(b.level(), b.turn(), s.field, look.style());
        Mesh m = new Mesh();
        float y = floor(now, b);
        m.add(v.mesh(s.layers), b.x(), y + .001f, b.z());
        if (b.type() == BuildingType.WATER_PUMP) for (double[] p : new double[][] {{1, 22.5}, {10, 22.5}, {1, 17}, {10, 17}}) {
            float[] c = at(b, p[0], 0, p[1], y); // piles, from the river bed to the deck
            m.box(c[0] - .06f, ColonyMap.WATER_Y - .7f, c[2] - .06f, .12f, y - ColonyMap.WATER_Y + .7f, .12f, BuildingModels.CHARCOAL, Mesh.PLAIN);
        }
        // A spaceport's next stage rises among the ones that stand.
        boolean stage = b.type() == BuildingType.SPACEPORT && b.underConstruction() && b.level() >= 1 && b.level() < Construction.MAX_LEVEL;
        if (stage) {
            VoxelModel next = BuildingModels.get(b.type(), b.level() + 1, b.turn(), false, look.style());
            m.add(next.mesh((int) Math.round(next.top() * b.progress())), b.x(), y, b.z());
        }
        if (!stage && (b.underConstruction() || s.layers < v.top())) {
            Footprint f = Footprint.of(b.type(), b.turn());
            m.add(BuildingModels.scaffold(f.w(), f.d(), Math.min(v.top(), 34)).mesh(), b.x(), y, b.z());
        }
        return m;
    }

    /** Everything that stays put. */
    List<Mesh> still() {
        List<Mesh> out = new ArrayList<>(List.of(ground, paving, plants, depot, craters));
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
        for (int x = 0; x < N; x++) for (int z = 0; z < N; z++) {
            if (path[x][z]) cleared[x][z] = true;
            built[x][z] = taken[x][z] || path[x][z];
            bays[x][z] = ColonyMap.inSquare(x, z) && z == BAY_ROW;
        }
        holes = meteors.craters(now, built);
        craters = new Mesh();
        for (Meteors.Crater c : holes) {
            Meteors.crater(craters, land, c);
            for (int x = c.x() - 1; x <= c.x() + 1; x++) for (int z = c.z() - 1; z <= c.z() + 1; z++) if (ColonyMap.inside(x, z)) cleared[x][z] = true;
        }
        paving = LandMesh.paving(land, path);
        plants = LandMesh.scatter(land, look, cleared);
    }

    /** The tile outside a building's door: at its front, or for a pump, whose front is in the river, at its back. */
    static int[] door(BuildingType t, int x, int z, int turn) {
        Footprint f = Footprint.of(t, turn);
        if (t == BuildingType.WATER_PUMP) turn += 2;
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
        if (!ColonyMap.inside(start[0], start[1]) || taken[start[0]][start[1]] || !land.firm(start[0], start[1])) return;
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
                if (!ColonyMap.inside(x, z) || from[x][z] != 0 || taken[x][z] || !land.firm(x, z)) continue;
                if (Math.abs(land.height(x, z) - land.height(c[0], c[1])) > 1) continue;
                from[x][z] = c[0] * N + c[1] + 1;
                q.add(new int[] {x, z});
            }
        }
    }

    private static final int[][] STEPS = {{0, 1}, {1, 0}, {0, -1}, {-1, 0}};

    boolean isPath(int x, int z) { return path[x][z]; }

    // ---- everything that moves ----

    /** {@code time}: seconds of game animation, which stops while the game is paused. */
    Mesh moving(double time) {
        Mesh m = new Mesh();
        if (now == null) return m;
        m.add(stores.mesh(), 0, 0, 0);
        Weather.draw(m, now.land(), look, time);
        people.draw(m, now.land(), time, night);
        for (Shown s : shown.values()) {
            Standing b = s.b;
            float y = floor(now, b);
            VoxelModel v = model(b);
            if (b.damaged()) smoke(m, b, Footprint.of(b.type()).w() * 4, v.top() * .55, Footprint.of(b.type()).d() * 4, time, y, 1.25f, 0x2E2B2A, 0x6A6664);
            if (b.offline()) sparks(m, b, v.top(), time, y);
            if (b.underConstruction() || s.layers < v.top()) { crane(m, b, y, v.top() / 8f, time); continue; }
            if (!b.working()) continue;
            switch (b.type()) {
                case WATER_PUMP -> wheel(m, b, 13, 1, 19.5, 3.4, time * 1.1, y);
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
        flights.draw(m);
        meteors.draw(m);
        for (Planned p : now.planned()) m.add(BuildingModels.get(p.type(), 1, p.turn(), false, look.style()).mesh().ghost(0x8FD0FF, .55), p.x(), Placement.floor(now.land(), p.type(), p.x(), p.z(), p.turn()) + .02f, p.z());
        return m;
    }

    static float floor(ColonySnapshot s, Standing b) { return Placement.floor(s.land(), b.type(), b.x(), b.z(), b.turn()); }

    /** The light at {@code time}, on the clock {@link #moving} goes by. */
    Light light(double time) {
        night = Daylight.night(time);
        // Losing a tenth of the power puts out a good deal more than a tenth of the lights, so that it shows.
        return Daylight.at(time, look, dust, now.town().flare(), power * power);
    }

    /** The middle of the pad the first rocket is leaving, or null when it isn't. */
    float[] firstFlight() { return flights.firstPad(); }
    double flightHeight() { return flights.firstHeight(); }

    Townsfolk people() { return people; }
    Flights flights() { return flights; }
    Stores stores() { return stores; }
    BuildingModels.Field field(int id) { return shown.get(id).field; }
    int craters() { return holes.size(); }
    boolean meteorFalling() { return meteors.falling(); }

    /** Now and then a spark jumps from a plant that a flare has knocked out. */
    private static void sparks(Mesh m, Standing b, int top, double t, float y) {
        Footprint f = Footprint.of(b.type());
        for (int i = 0; i < 5; i++) {
            double beat = t * .45 + i * .37, age = beat - Math.floor(beat);
            if (age > .35) continue;
            int n = (int) Math.floor(beat);
            float[] c = at(b, (.15 + .7 * Mesh.hash(n, i, 1)) * f.w() * 8, top * (.35 + .4 * Mesh.hash(n, i, 2)), (.15 + .7 * Mesh.hash(n, i, 3)) * f.d() * 8, y);
            for (int k = 0; k < 6; k++) {
                double a = Mesh.hash(n, i, k + 10) * 6.28, out = age * (1 + 2 * Mesh.hash(k, n, i));
                float s = (float) (.2 * (1 - age * 2));
                m.box((float) (c[0] + Math.cos(a) * out), (float) (c[1] + 1.6 * age - 5 * age * age), (float) (c[2] + Math.sin(a) * out), s, s, s, k % 2 == 0 ? 0xD8F6FF : 0x7CC8FF, Mesh.GLOW);
            }
        }
    }

    /** The building about to be placed, see-through, on a green or red plot. */
    void ghost(Mesh into, BuildingType t, int x, int z, int turn, boolean fits) {
        ColonyMap land = now.land();
        int tint = fits ? 0x6CFF8A : 0xFF5A48;
        Footprint f = Footprint.of(t, turn);
        float y = Placement.floor(land, t, x, z, turn);
        into.add(BuildingModels.get(t, 1, turn, false, look.style()).mesh().ghost(tint, .45), x, y + .02f, z);
        for (int i = x; i < x + f.w(); i++) for (int k = z; k < z + f.d(); k++)
            if (ColonyMap.inside(i, k)) into.face(Mesh.PY, i + .04f, Math.max(land.water(i, k) ? ColonyMap.WATER_Y : 0, land.y(i, k)) + .03f,
                k + .04f, .92f, .92f, tint, Mesh.GLOW);
        int[] d = door(t, x, z, turn);
        if (ColonyMap.inside(d[0], d[1])) into.face(Mesh.PY, d[0] + .25f, land.y(d[0], d[1]) + .04f, d[1] + .25f, .5f, .5f, 0xFFFFFF, Mesh.GLOW);
    }

    /** A bright frame on the ground around a building. */
    void outline(Mesh into, Standing b, int rgb) {
        Footprint f = Footprint.of(b.type(), b.turn());
        float y = floor(now, b), t = .1f, x = b.x() - t, z = b.z() - t, w = f.w() + 2 * t, d = f.d() + 2 * t;
        into.box(x, y, z, w, .12f, t, rgb, Mesh.GLOW);
        into.box(x, y, z + d - t, w, .12f, t, rgb, Mesh.GLOW);
        into.box(x, y, z, t, .12f, d, rgb, Mesh.GLOW);
        into.box(x + w - t, y, z, t, .12f, d, rgb, Mesh.GLOW);
    }

    /** A model point in map units, following the building's turn. */
    static float[] at(Standing b, double vx, double vy, double vz, float y) {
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
