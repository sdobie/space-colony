package spacecolony.ui.colony;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import spacecolony.sim.BuildingType;
import spacecolony.sim.Workforce;
import spacecolony.ui.colony.ColonySnapshot.Standing;
import spacecolony.voxel.Mesh;
import spacecolony.world.ColonyMap;

/**
 * The people of a colony, or a tenth of them (Plan 17): from home to a building that has work, now
 * and then on to the depot with what it made, and home again. Unhappy people are fewer and slower.
 */
final class Townsfolk {
    private static final int N = ColonyMap.SIZE, MOST = 60;
    private static final double SPEED = .65;
    private static final int[] SHIRTS = { 0xE8842C, 0x3C9C94, 0xD8483C, 0x3F6FB5, 0xEFE6D0, 0xE3B93A };
    private static final int[][] STEPS = {{0, 1}, {1, 0}, {0, -1}, {-1, 0}};

    enum Place { HOME, WORK, DEPOT }

    /** Someone walking along {@code route}, tiles as x * N + z, or indoors for {@code wait} more seconds. */
    private static final class Person {
        int[] route;
        int leg;
        double f, wait;
        Place to = Place.HOME;
        int load;
        Standing job;
        /** The tile they are at, or are making for. */
        int[] at;
    }

    private final List<Person> people = new ArrayList<>();
    private final List<int[]> homes = new ArrayList<>(), tiles = new ArrayList<>();
    private final List<Standing> jobs = new ArrayList<>();
    private final Random random = new Random(1);
    private boolean[][] path = new boolean[N][N], bays = new boolean[N][N];
    private int[] depot;
    private double pace = 1;

    void clear() { people.clear(); }

    int count() { return people.size(); }
    /** How many are out of doors. */
    int walking() { return (int) people.stream().filter(p -> p.route != null).count(); }

    static int wanted(int population, double morale) {
        return population <= 0 ? 0 : (int) Math.round(Math.min(MOST, 3 + population / 8.0) * (.45 + .55 * Math.clamp(morale, 0, 1)));
    }

    /** {@code path}: where they may walk; they step over {@code bays} only for want of another way. {@code depot}: where loads go. */
    void show(ColonySnapshot s, boolean[][] path, boolean[][] bays, int[] depot) {
        this.path = path;
        this.bays = bays;
        this.depot = depot;
        pace = SPEED * (.5 + .5 * Math.clamp(s.town().morale(), 0, 1.2));
        homes.clear();
        jobs.clear();
        tiles.clear();
        for (int x = 0; x < N; x++) for (int z = 0; z < N; z++) if (path[x][z] && !bays[x][z]) tiles.add(new int[] {x, z});
        for (Standing b : s.buildings()) {
            int[] d = ColonyScene.door(b.type(), b.x(), b.z(), b.turn());
            if (b.level() < 1 || !on(d)) continue;
            if (b.type() == BuildingType.HABITAT) homes.add(d);
            else if (b.working() && Workforce.jobs(b.type(), b.level()) > 0) jobs.add(b);
        }
        int want = wanted(s.population(), s.town().morale());
        while (people.size() > want) people.removeLast();
        while (people.size() < want) people.add(midway());
        for (Person p : people) if (p.route != null) for (int t : p.route) if (!path[t / N][t % N]) { p.route = null; p.wait = 1; break; }
    }

    private boolean on(int[] t) { return ColonyMap.inside(t[0], t[1]) && path[t[0]][t[1]]; }

    /** Someone already on their way when we first look. */
    private Person midway() {
        Person p = new Person();
        set(p, Place.HOME, anywhere());
        if (p.route != null && p.route.length > 1) p.leg = random.nextInt(p.route.length - 1);
        return p;
    }

    private int[] anywhere() { return tiles.isEmpty() ? depot : tiles.get(random.nextInt(tiles.size())); }

    void advance(double dt, double night) {
        for (Person p : people) {
            if (p.route == null) {
                if ((p.wait -= dt) <= 0) next(p, night);
                continue;
            }
            p.f += dt * pace;
            while (p.f >= 1 && p.route != null) {
                p.f -= 1;
                if (++p.leg >= p.route.length - 1) arrive(p);
            }
        }
    }

    private void arrive(Person p) {
        p.route = null;
        p.f = 0;
        p.wait = switch (p.to) { case HOME -> 1 + random.nextDouble() * 5; case WORK -> 2 + random.nextDouble() * 7; case DEPOT -> .6; };
        if (p.to == Place.DEPOT) p.load = 0;
    }

    private void next(Person p, double night) {
        int[] here = p.at == null ? anywhere() : p.at;
        switch (p.to) {
            case HOME -> {
                if (night > .4 && random.nextDouble() < .93) { p.wait = 3 + random.nextDouble() * 4; return; } // asleep
                p.job = jobs.isEmpty() ? null : jobs.get(random.nextInt(jobs.size()));
                set(p, Place.WORK, here);
            }
            case WORK -> {
                p.load = p.job == null || random.nextDouble() > .5 ? 0 : load(p.job.type());
                set(p, p.load == 0 ? Place.HOME : Place.DEPOT, here);
            }
            case DEPOT -> set(p, Place.HOME, here);
        }
    }

    private void set(Person p, Place to, int[] from) {
        int[] goal = switch (to) {
            case HOME -> homes.isEmpty() ? anywhere() : homes.get(random.nextInt(homes.size()));
            case WORK -> p.job == null ? anywhere() : ColonyScene.door(p.job.type(), p.job.x(), p.job.z(), p.job.turn());
            case DEPOT -> depot;
        };
        if (!on(from)) from = anywhere();
        p.to = to;
        p.leg = 0;
        p.f = 0;
        p.route = route(from, goal);
        p.at = goal;
        if (p.route == null || p.route.length < 2) { p.route = null; p.wait = 1 + random.nextDouble() * 2; }
    }

    /** The shortest way along the paths, or null. */
    int[] route(int[] a, int[] b) {
        int[] r = route(a, b, false);
        return r != null ? r : route(a, b, true);
    }

    private int[] route(int[] a, int[] b, boolean overBays) {
        if (!on(a) || !on(b)) return null;
        int[] from = new int[N * N];
        int start = b[0] * N + b[1], goal = a[0] * N + a[1]; // backwards, so that it reads forwards
        ArrayDeque<Integer> q = new ArrayDeque<>();
        q.add(start);
        from[start] = -1;
        while (!q.isEmpty()) {
            int c = q.poll();
            if (c == goal) {
                List<Integer> out = new ArrayList<>();
                for (int t = c; ; t = from[t] - 1) { out.add(t); if (from[t] == -1) break; }
                return out.stream().mapToInt(i -> i).toArray();
            }
            for (int[] s : STEPS) {
                int x = c / N + s[0], z = c % N + s[1], t = x * N + z;
                if (!ColonyMap.inside(x, z) || !path[x][z] || from[t] != 0 || bays[x][z] && !overBays && t != goal) continue;
                from[t] = c + 1;
                q.add(t);
            }
        }
        return null;
    }

    /** The colour of what a building makes, or 0 when it is nothing a person could carry. */
    private static int load(BuildingType t) {
        return switch (t) {
            case MINE -> 0xB8683A;
            case FARM -> 0x7FB046;
            case REFINERY, FURNACE -> 0xB9C4CE;
            case FACTORY -> 0x3C9C94;
            case WATER_PUMP -> 0x3F8FC0;
            case FUEL_PLANT, ELECTROLYZER -> 0xE8842C;
            default -> 0;
        };
    }

    void draw(Mesh m, ColonyMap land, double time, double night) {
        for (int i = 0; i < people.size(); i++) if (people.get(i).route != null) person(m, land, people.get(i), i, time, night);
    }

    private void person(Mesh m, ColonyMap land, Person p, int i, double t, double night) {
        int a = p.route[p.leg], b = p.route[p.leg + 1];
        double f = p.f;
        float lane = .3f + (float) Mesh.hash(i, 3, 3) * .4f;
        float za = bays[a / N][a % N] ? .86f : lane, zb = bays[b / N][b % N] ? .86f : lane; // past the goods, not over them
        float x = (float) (a / N + (b / N - a / N) * f) + lane, z = (float) (a % N + za + (b % N + zb - a % N - za) * f);
        float y = (float) (land.y(a / N, a % N) * (1 - f) + land.y(b / N, b % N) * f) + .02f + (float) Math.abs(Math.sin(t * 7 + i)) * .03f;
        boolean suit = !land.living();
        int shirt = SHIRTS[i % SHIRTS.length];
        m.box(x - .07f, y, z - .06f, .14f, .14f, .12f, suit ? 0xC9CDD2 : 0x3B4252, Mesh.PLAIN);
        m.box(x - .09f, y + .14f, z - .075f, .18f, .19f, .15f, suit ? 0xEDEFF1 : shirt, Mesh.PLAIN);
        if (p.load != 0) m.box(x - .12f, y + .2f, z + .08f, .24f, .18f, .16f, p.load, Mesh.PLAIN);
        if (night > .4) m.box(x + .1f, y + .16f, z - .03f, .06f, .08f, .06f, 0xFFE3A6, Mesh.GLOW); // a lamp
        if (suit) {
            m.box(x - .09f, y + .33f, z - .09f, .18f, .18f, .18f, 0xE3A83C, Mesh.PLAIN);
            m.box(x - .07f, y + .17f, z - .15f, .14f, .17f, .08f, shirt, Mesh.PLAIN);
            return;
        }
        m.box(x - .07f, y + .33f, z - .07f, .14f, .14f, .14f, Mesh.mix(0xE8BE98, 0x7A4E30, Mesh.hash(i, 9, 2)), Mesh.PLAIN);
        m.box(x - .08f, y + .44f, z - .08f, .16f, .06f, .16f, i % 3 == 0 ? 0xF0C030 : 0x5A3B22, Mesh.PLAIN);
    }
}
