package spacecolony.ui.colony;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import spacecolony.sim.BuildingType;
import spacecolony.sim.Construction;
import spacecolony.sim.ShipClass;
import spacecolony.ui.colony.ColonySnapshot.Craft;
import spacecolony.ui.colony.ColonySnapshot.Departure;
import spacecolony.ui.colony.ColonySnapshot.Standing;
import spacecolony.voxel.Mesh;
import spacecolony.voxel.VoxelModel;

/**
 * Rockets and ships (Plans 16 and 17): standing on a spaceport or a landing pad, one to a pad, lifting
 * off, and coming down. With more ships than pads the rest are in the hangar, out of sight.
 */
final class Flights {
    /** From the engines lighting to the last of the smoke. */
    static final double SECONDS = 15;
    private static final double HOLD = 1.8;
    /** A landing: this long coming down, then the dust settles. */
    static final double DESCENT = 8, SETTLE = 4;
    private static final int MOST = 4;

    /** A ship's shape, and its engines: how far each is from the middle, in tiles, and how wide. */
    private record Hull(VoxelModel model, Mesh mesh, float[][] engines) {
        Hull(VoxelModel model, float[]... engines) { this(model, model.mesh(), engines); }
        float half() { return model.w / 16f; }
    }

    private static final Hull ROCKET = new Hull(BuildingModels.rocket(), new float[] {-.87f, .5f, 1.7f}, new float[] {0, .85f, 2.4f}, new float[] {.87f, .5f, 1.7f});
    private static final Map<ShipClass, Hull> HULLS = new EnumMap<>(Map.of(
        ShipClass.HAULER, new Hull(BuildingModels.hauler(), new float[] {0, .7f, 1.9f}),
        ShipClass.TANKER, new Hull(BuildingModels.tanker(), new float[] {0, .8f, 2f}),
        ShipClass.COLONIZER, new Hull(BuildingModels.colonizer(), new float[] {-.4f, .6f, 2f}, new float[] {.4f, .6f, 2f}),
        ShipClass.EXPLORER, new Hull(BuildingModels.explorer(), new float[] {0, .45f, 1.5f})));

    private static final class Flight {
        final String ship;
        final Hull hull;
        final Standing pad;
        final boolean first, landing;
        double t;

        Flight(String ship, Hull hull, Standing pad, boolean first, boolean landing) {
            this.ship = ship;
            this.hull = hull;
            this.pad = pad;
            this.first = first;
            this.landing = landing;
        }
        double seconds() { return landing ? DESCENT + SETTLE : SECONDS; }
    }

    private final List<Flight> flying = new ArrayList<>();
    /** Which pad each ship has. */
    private final Map<String, Integer> berths = new HashMap<>();
    private Set<Departure> gone = Set.of();
    private Set<String> here = Set.of();
    private ColonySnapshot now;

    /** {@code fresh}: a colony not on show until now, where nothing is news. */
    void show(ColonySnapshot s, boolean fresh) {
        now = s;
        Set<String> ids = new HashSet<>();
        for (Craft c : s.ships()) ids.add(c.id());
        if (fresh) {
            flying.clear();
            berths.clear();
        } else {
            for (Departure d : s.left()) if (!gone.contains(d)) {
                Standing pad = d.first() ? null : s.find(berths.getOrDefault(d.ship(), 0));
                if (pad == null) pad = d.first() ? port() : pads().stream().findFirst().orElse(null);
                if (pad != null) add(new Flight(d.ship(), d.first() ? ROCKET : HULLS.get(d.type()), pad, d.first(), false));
            }
        }
        berths.keySet().retainAll(ids);
        flying.removeIf(f -> s.find(f.pad.id()) == null || f.landing && !ids.contains(f.ship));
        // A ship being built has its own port's pad; the others keep theirs, or take a free one.
        for (Craft c : s.ships()) if (c.yard() != 0) {
            berths.values().removeIf(p -> p == c.yard());
            berths.put(c.id(), c.yard());
        }
        List<Integer> free = new ArrayList<>();
        for (Standing b : pads()) if (b.rocket() == 0) free.add(b.id());
        berths.values().removeIf(p -> s.find(p) == null);
        free.removeAll(berths.values());
        for (Craft c : s.ships()) {
            boolean news = !fresh && !here.contains(c.id()) && c.yard() == 0;
            if (!berths.containsKey(c.id())) {
                if (free.isEmpty()) continue;
                berths.put(c.id(), free.removeFirst());
            }
            if (news) add(new Flight(c.id(), HULLS.get(c.type()), s.find(berths.get(c.id())), false, true));
        }
        gone = s.left();
        here = ids;
    }

    private void add(Flight f) {
        if (flying.size() >= MOST) flying.removeFirst();
        flying.add(f);
    }

    /** Pads in use: the spaceports that can launch, then the landing pads. */
    private List<Standing> pads() {
        List<Standing> out = new ArrayList<>();
        for (Standing b : now.buildings()) if (b.type() == BuildingType.SPACEPORT && b.level() >= Construction.SPACEPORT_READY) out.add(b);
        for (Standing b : now.buildings()) if (b.type() == BuildingType.LANDING_PAD && b.level() >= 1) out.add(b);
        return out;
    }

    private Standing port() { return pads().stream().filter(b -> b.type() == BuildingType.SPACEPORT).findFirst().orElse(null); }

    void advance(double dt) {
        for (Iterator<Flight> i = flying.iterator(); i.hasNext(); ) {
            Flight f = i.next();
            if ((f.t += dt) > f.seconds()) i.remove();
        }
    }

    /** The pad a ship has, or 0; for tests. */
    int berth(String ship) { return berths.getOrDefault(ship, 0); }
    boolean landing(String ship) { return flying.stream().anyMatch(f -> f.landing && f.ship.equals(ship)); }
    boolean leaving(String ship) { return flying.stream().anyMatch(f -> !f.landing && f.ship.equals(ship)); }

    private Flight first() { return flying.stream().filter(f -> f.first).findFirst().orElse(null); }
    /** The middle of the pad the first rocket is leaving, or null when it isn't. */
    float[] firstPad() { Flight f = first(); return f == null ? null : pad(f.pad); }
    double firstHeight() { Flight f = first(); return f == null ? 0 : climb(f.t); }

    /** How high, in tiles, a rocket is {@code t} seconds after its engines light. */
    static double climb(double t) { double u = Math.max(0, t - HOLD); return .42 * u * u; }
    /** How high a ship is {@code t} seconds into its landing. */
    static double descend(double t) { double u = Math.max(0, DESCENT - t); return .55 * u * u; }

    private float[] pad(Standing b) {
        float y = ColonyScene.floor(now, b);
        return b.type() == BuildingType.SPACEPORT ? ColonyScene.at(b, BuildingModels.PAD_X, BuildingModels.PAD_TOP, BuildingModels.PAD_Z, y)
            : ColonyScene.at(b, 16, 2, 16, y);
    }

    void draw(Mesh m) {
        for (Standing b : now.buildings())
            if (b.rocket() > 0 && flying.stream().noneMatch(f -> f.first)) put(m, ROCKET, pad(b), 1, 0, 0);
        for (Craft c : now.ships()) {
            Standing b = now.find(berths.getOrDefault(c.id(), 0));
            if (b == null || landing(c.id()) || flying.stream().anyMatch(f -> !f.landing && f.pad.id() == b.id() && f.t < HOLD + 3)) continue;
            put(m, HULLS.get(c.type()), pad(b), c.built(), 0, 0);
        }
        for (Flight f : flying) if (f.landing) land(m, f); else leave(m, f);
    }

    private static void put(Mesh m, Hull h, float[] c, double built, float dx, float up) {
        m.add(built >= 1 ? h.mesh : h.model.mesh((int) Math.round(built * h.model.h)), c[0] - h.half() + dx, c[1] + up, c[2] - h.half());
    }

    private static void flame(Mesh m, Hull h, float[] c, float base, double strength, double t) {
        for (int i = 0; i < h.engines.length; i++) {
            float[] e = h.engines[i];
            double reach = e[2] * strength * (.85 + .15 * Math.sin(t * 47 + i * 2));
            for (int k = 0; k < 10; k++) {
                float s = e[1] * (1 - k / 11f), y = base - (float) (reach * (k + 1) / 10);
                if (y < c[1] - .3f) break;
                m.box(c[0] + e[0] - s / 2, y, c[2] - s / 2, s, (float) reach / 10, s, Mesh.mix(0xFFF6D0, 0xFF6A1E, k / 9.0), Mesh.GLOW);
            }
        }
    }

    /** The rocket on its flame, the cloud it leaves on the ground and the trail behind it. */
    private void leave(Mesh m, Flight fl) {
        double t = fl.t, up = climb(t), shake = t < HOLD + 1 ? .015 * Math.sin(t * 60) : 0;
        float[] c = pad(fl.pad);
        put(m, fl.hull, c, 1, (float) shake, (float) up);
        if (t > .3) flame(m, fl.hull, c, c[1] + (float) up + (fl.first ? 0 : .3f), Math.min(1, t - .3), t);
        double fade = Math.clamp((SECONDS - t) / 5, 0, 1);
        cloud(m, c, 130, t, 3, 1.6, 4.4, fade);
        for (int i = 0; i < 170; i++) {
            double high = i * .3;
            if (high > up - 2) break;
            double age = t - HOLD - Math.sqrt(high / .42);
            float s = (float) ((.35 + .16 * age) * fade);
            puff(m, c[0] + age * .18 + (Mesh.hash(i, 7, 5) - .5) * (.3 + age * .2), c[1] + high, c[2] + (Mesh.hash(i, 8, 5) - .5) * (.3 + age * .2), s, i);
        }
    }

    /** Down on its engines, slower and slower, blowing the dust off the pad. */
    private void land(Mesh m, Flight fl) {
        double t = fl.t, up = descend(t);
        float[] c = pad(fl.pad);
        put(m, fl.hull, c, 1, 0, (float) up);
        if (t < DESCENT) flame(m, fl.hull, c, c[1] + (float) up + .3f, .55 + .3 * Math.min(1, up / 6), t);
        double from = DESCENT - 2.6;
        if (t > from) cloud(m, c, 70, t - from, 2.2, 1.2, 2.8, Math.clamp((DESCENT + SETTLE - t) / 3.5, 0, 1));
    }

    private static void cloud(Mesh m, float[] c, int puffs, double t, double over, double near, double far, double fade) {
        for (int i = 0; i < puffs; i++) {
            double a = Mesh.hash(i, 1, 5) * 2 * Math.PI, born = Mesh.hash(i, 2, 5) * over;
            if (t < born) continue;
            double out = (1 - Math.exp(-(t - born) * .55)) * (near + far * Mesh.hash(i, 3, 5));
            float s = (float) ((.3 + .75 * Mesh.hash(i, 4, 5)) * Math.min(1, (t - born) * 1.4) * fade);
            puff(m, c[0] + Math.cos(a) * out, c[1] - .3 + s * .2 + .25 * (t - born) * Mesh.hash(i, 6, 5), c[2] + Math.sin(a) * out, s, i);
        }
    }

    private static void puff(Mesh m, double x, double y, double z, float s, int i) {
        if (s < .06) return;
        m.box((float) x - s / 2, (float) y, (float) z - s / 2, s, s * .85f, s, Mesh.mix(0xE4E2DE, 0xFBFAF8, Mesh.hash(i, 9, 5)), Mesh.PLAIN);
    }
}
