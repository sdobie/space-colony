package spacecolony.ui.colony;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import spacecolony.sim.Footprint;
import spacecolony.ui.colony.ColonySnapshot.Standing;
import spacecolony.ui.colony.ColonySnapshot.Strike;
import spacecolony.voxel.Mesh;
import spacecolony.world.ColonyMap;

/**
 * Meteors (Plan 17). One falls in real time, even while the game has paused itself to tell the
 * player, and what it hit stays whole until it lands. A crater lies beside a building it wrecked
 * until that is repaired.
 */
final class Meteors {
    private static final int N = ColonyMap.SIZE;
    static final double FALL = 2.2;
    private static final double AFTER = 3.2, APART = .45;
    /** One stone on its way to a tile, or the dust where it came down. {@code id}: the building it hits, or 0. */
    private static final class Stone { int id; double x, y, z, t, size; boolean landed; }

    record Crater(int x, int z, double size) {}

    private final Set<String> seen = new HashSet<>();
    private final List<Stone> stones = new ArrayList<>();

    void clear() { stones.clear(); }

    /** Starts whatever has struck since we last looked; on first sight of a colony, only what struck just now. */
    void show(ColonySnapshot s, boolean fresh) {
        for (Strike k : s.strikes()) {
            if (!seen.add(s.siteId() + "@" + k.day() + k.great()) || fresh && k.day() < s.day() - 1) continue;
            double wait = 0, size = k.great() ? 1.5 : k.hit().size() > 1 ? 1.15 : .85;
            for (int id : k.hit()) {
                Standing b = s.find(id);
                if (b == null) continue;
                Footprint f = Footprint.of(b.type(), b.turn());
                stones.add(stone(id, b.x() + f.w() / 2.0, ColonyScene.floor(s, b) + .6, b.z() + f.d() / 2.0, wait, size));
                wait += APART;
            }
            if (k.hit().isEmpty()) {
                int[] t = miss(s, k.day());
                if (t != null) stones.add(stone(0, t[0] + .5, s.land().y(t[0], t[1]), t[1] + .5, 0, size));
            }
        }
    }

    private static Stone stone(int id, double x, double y, double z, double wait, double size) {
        Stone k = new Stone();
        k.id = id;
        k.x = x;
        k.y = y;
        k.z = z;
        k.t = -wait;
        k.size = size;
        return k;
    }

    /** True when one came down in these {@code dt} seconds. */
    boolean advance(double dt) {
        boolean hit = false;
        for (Stone s : stones) {
            s.t += dt;
            if (!s.landed && s.t >= FALL) hit = s.landed = true;
        }
        stones.removeIf(s -> s.t > FALL + AFTER);
        return hit;
    }

    boolean coming(int building) { return stones.stream().anyMatch(s -> !s.landed && s.id == building); }
    boolean falling() { return stones.stream().anyMatch(s -> !s.landed); }

    /** Where the craters are, given the open ground: {@code taken} is built on, paved or under water. */
    List<Crater> craters(ColonySnapshot s, boolean[][] taken) {
        List<Crater> out = new ArrayList<>();
        for (Standing b : s.buildings()) {
            if (!b.struck() || coming(b.id())) continue;
            Footprint f = Footprint.of(b.type(), b.turn());
            Crater best = null;
            double near = 1e9;
            for (int x = b.x() - 4; x < b.x() + f.w() + 4; x++) for (int z = b.z() - 4; z < b.z() + f.d() + 4; z++) {
                if (!open(s.land(), taken, x, z)) continue;
                double d = Math.hypot(x + .5 - b.x() - f.w() / 2.0, z + .5 - b.z() - f.d() / 2.0) + Mesh.hash(x, b.id(), z) * .8
                    - .3 * (x - b.x() + z - b.z()); // on the side people mostly look from
                if (d < near) { near = d; best = new Crater(x, z, 1); }
            }
            if (best != null) out.add(best);
        }
        return out;
    }

    private static boolean open(ColonyMap land, boolean[][] taken, int x, int z) {
        return ColonyMap.inside(x, z) && !taken[x][z] && !land.water(x, z);
    }

    /** Where a meteor that hit no building came down: somewhere dry near town. */
    private static int[] miss(ColonySnapshot s, long day) {
        for (int i = 0; i < 40; i++) {
            int x = 14 + (int) (Mesh.hash((int) day, i, 1) * 30), z = 14 + (int) (Mesh.hash((int) day, i, 2) * 26);
            if (!s.land().water(x, z) && s.at(x, z) == null && !ColonyMap.inSquare(x, z)) return new int[] {x, z};
        }
        return null;
    }

    /** Scorched earth with a broken rim. */
    static void crater(Mesh m, ColonyMap land, Crater c) {
        float s = .125f;
        double r = .5 * c.size;
        float cx = c.x + .5f, cz = c.z + .5f, y = land.y(c.x, c.z);
        for (double i = -1; i < 1; i += s) for (double k = -1; k < 1; k += s) {
            double d = Math.hypot(i + s / 2, k + s / 2), rough = Mesh.hash((int) (i * 8 + 99), c.x * 7 + c.z, (int) (k * 8 + 99));
            if (d > r + .22 * rough) continue;
            int tx = (int) Math.floor(cx + i), tz = (int) Math.floor(cz + k);
            if (!ColonyMap.inside(tx, tz) || land.y(tx, tz) != y) continue;
            float x = (float) (cx + i), z = (float) (cz + k);
            if (d > r * .68) m.box(x, y, z, s, (float) (.05 + .12 * rough), s, Mesh.mix(0x6E5843, 0x4A3D33, rough), Mesh.PLAIN);
            else m.face(Mesh.PY, x, y + .012f, z, s, s, Mesh.mix(0x1E1A19, 0x3A302A, d / r * .8 + rough * .3), Mesh.PLAIN);
        }
        for (int i = 0; i < 4; i++) {
            double a = Mesh.hash(i, c.x, c.z) * 6.28, d = r * .4 * Mesh.hash(i, 5, c.z);
            m.box((float) (cx + Math.cos(a) * d) - .07f, y, (float) (cz + Math.sin(a) * d) - .07f, .14f, .12f, .14f, i == 0 ? 0x7A3B22 : 0x37302D, Mesh.PLAIN);
        }
    }

    void draw(Mesh m) {
        for (Stone s : stones) if (s.t >= 0) { if (s.landed) burst(m, s, s.t - FALL); else fall(m, s, s.t / FALL); }
    }

    /** A burning stone, coming in low from the north-west with its smoke behind it. */
    private static void fall(Mesh m, Stone k, double f) {
        double far = 1 - f * f * .35 - f * .65;
        for (int i = 0; i < 26; i++) {
            double d = far + i * .018 * (1 + i * .05);
            float s = (float) (k.size * (i == 0 ? .75 : (.62 - i * .008) * (1 - i / 34.0)));
            double wob = i * .012;
            float x = (float) (k.x - 15 * d + (Mesh.hash(i, 1, 8) - .5) * wob), y = (float) (k.y + 14 * d), z = (float) (k.z - 12 * d + (Mesh.hash(i, 2, 8) - .5) * wob);
            boolean hot = i < 12;
            m.box(x - s / 2, y - s / 2, z - s / 2, s, s, s, i == 0 ? 0xFFF7DC : hot ? Mesh.mix(0xFFD98A, 0xF2571E, i / 11.0) : Mesh.mix(0x8A8480, 0xC4C0BB, (i - 12) / 14.0),
                hot ? Mesh.GLOW : Mesh.PLAIN);
        }
    }

    /** Fire, flying earth and a ring of dust. */
    private static void burst(Mesh m, Stone k, double t) {
        for (int i = 0; i < 46; i++) {
            double a = Mesh.hash(i, 3, 8) * 2 * Math.PI, v = 1.2 + 2.6 * Mesh.hash(i, 4, 8), rise = 3.5 + 3.5 * Mesh.hash(i, 5, 8), y = rise * t - 5 * t * t;
            if (y < -.6) continue;
            float s = (float) (k.size * (.1 + .16 * Mesh.hash(i, 6, 8)));
            boolean hot = i % 3 == 0 && t < .8;
            m.box((float) (k.x + Math.cos(a) * v * t) - s / 2, (float) (k.y + y), (float) (k.z + Math.sin(a) * v * t) - s / 2, s, s, s,
                hot ? 0xFFA23C : Mesh.mix(0x5C4A3A, 0x2B2624, Mesh.hash(i, 7, 8)), hot ? Mesh.GLOW : Mesh.PLAIN);
        }
        double fade = Math.clamp((AFTER - t) / 1.8, 0, 1);
        for (int i = 0; i < 60; i++) {
            double a = Mesh.hash(i, 1, 9) * 2 * Math.PI, out = (1 - Math.exp(-t * 1.8)) * (.6 + 2.6 * Mesh.hash(i, 2, 9)) * k.size;
            float s = (float) ((.3 + .7 * Mesh.hash(i, 3, 9)) * k.size * Math.min(1, t * 5) * fade);
            if (s < .06) continue;
            m.box((float) (k.x + Math.cos(a) * out) - s / 2, (float) (k.y - .5 + t * .7 * Mesh.hash(i, 4, 9)), (float) (k.z + Math.sin(a) * out) - s / 2, s, s * .85f, s,
                t < .35 && i % 2 == 0 ? 0xFFC46A : Mesh.mix(0x7A6654, 0xB7A48E, Mesh.hash(i, 5, 9)), t < .35 && i % 2 == 0 ? Mesh.GLOW : Mesh.PLAIN);
        }
    }
}
