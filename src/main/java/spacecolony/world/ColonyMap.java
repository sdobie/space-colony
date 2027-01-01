package spacecolony.world;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * The land one colony stands on: {@value #SIZE} × {@value #SIZE} tiles of terraced ground with a
 * level clearing in the middle and ore in the hills behind it (Plan 15 §4). Earth also has a
 * river, and every other world its own {@link Terrain} (Plan 18). It depends only on the game seed, the colony's id and the body, so it is never saved.
 * Immutable: any thread may read one.
 */
public final class ColonyMap {
    public static final int SIZE = 56;
    /** Height of one terrace step, in tiles. */
    public static final float STEP = .5f;
    /** Height, in steps, of the clearing. */
    public static final int PLAIN = 5;
    /** The river's surface, in tiles. */
    public static final float WATER_Y = 2.12f;
    /** The square kept for the depot, where every path leads: its corner and its side. */
    public static final int SQUARE = 26, SQUARE_SIZE = 4;
    /** The clearing: always level, dry and free of ore. */
    static final int CLEAR_X0 = 14, CLEAR_X1 = 46, CLEAR_Z0 = 16, CLEAR_Z1 = 37;

    private record Key(long seed, String siteId, String bodyId) {}

    private static final Map<Key, ColonyMap> RECENT = new LinkedHashMap<>(16, .75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<Key, ColonyMap> e) { return size() > 32; }
    };

    private final int[][] height = new int[SIZE][SIZE];
    private final boolean[][] water = new boolean[SIZE][SIZE], ore = new boolean[SIZE][SIZE],
        lava = new boolean[SIZE][SIZE], gone = new boolean[SIZE][SIZE];
    private final long seed;
    private final Terrain terrain;

    /** The land of colony {@code siteId}; recently used maps are kept. */
    public static ColonyMap of(long worldSeed, String siteId, String bodyId) {
        synchronized (RECENT) {
            return RECENT.computeIfAbsent(new Key(worldSeed, siteId, bodyId),
                k -> new ColonyMap(worldSeed * 1000003L + Objects.hash(siteId, bodyId), Terrain.of(bodyId)));
        }
    }

    private ColonyMap(long seed, Terrain terrain) {
        this.seed = seed;
        this.terrain = terrain;
        double[][] pits = pits();
        SimplexNoise noise = new SimplexNoise(seed);
        for (int x = 0; x < SIZE; x++) for (int z = 0; z < SIZE; z++) {
            double n = noise.fractal(x * .055, z * .055, 0, 4, .5, 2);
            double back = Math.max(0, (20 - z) / 20.0) + Math.max(0, (13 - x) / 13.0) * .9;
            double v = Math.pow(back, 1.25) * 11 + n * 3.4 - 1.2;
            // Broad terraces with real cliffs
            if (v > 2) v = 2 + 3 * Math.round((v - 2) / 3) + Math.max(-.4, Math.min(.6, n));
            int h = PLAIN + (int) Math.max(0, Math.round(v));
            if (terrain == Terrain.RIVER) {
                double river = 42 + 4.2 * Math.sin(x / 8.0) + n, d = Math.abs(z - river);
                if (d < 2.7 && z > CLEAR_Z1) { h = 2; water[x][z] = true; }
                else if (d < 5 || z > river) h = Math.min(h, PLAIN + (z > river + 5 ? (int) Math.max(0, Math.round(n * 4)) : 0));
            } else h = shape(noise, x, z, h, n, back, pits);
            boolean clearing = x >= CLEAR_X0 && x <= CLEAR_X1 && z >= CLEAR_Z0 && z <= CLEAR_Z1;
            if (clearing) lava[x][z] = gone[x][z] = false;
            height[x][z] = clearing ? PLAIN : gone[x][z] ? -1 : h;
            ore[x][z] = !clearing && !lava[x][z] && !gone[x][z] && h > PLAIN && (terrain != Terrain.DECK || x % 4 < 2 && z % 4 < 2) && noise.fractal(x * .16, z * .16, 7, 2, .5, 2) > (terrain == Terrain.DECK ? -.2 : .22);
        }
        // Wherever the noise left the clearing's back edge without ore, an outcrop makes up for it.
        for (int x = 18; x <= 42; x += 8) if (!oreWithin(x, CLEAR_Z0 - 2, 2, 2, 1)) {
            for (int i = x; i < x + 2; i++) {
                ore[i][CLEAR_Z0 - 2] = true;
                lava[i][CLEAR_Z0 - 2] = gone[i][CLEAR_Z0 - 2] = false;
                height[i][CLEAR_Z0 - 2] = Math.max(PLAIN + 1, height[i][CLEAR_Z0 - 2]);
            }
        }
    }

    /** The middle and radius of each crater: none within reach of the clearing. */
    private double[][] pits() {
        if (terrain != Terrain.CRATERS && terrain != Terrain.ROCK && terrain != Terrain.CANYON) return new double[0][];
        java.util.Random r = new java.util.Random(seed * 31 + 5);
        java.util.List<double[]> out = new java.util.ArrayList<>();
        for (int tries = 0; tries < 60 && out.size() < (terrain == Terrain.CANYON ? 3 : 9); tries++) {
            double x = r.nextDouble() * SIZE, z = r.nextDouble() * SIZE, size = 2.6 + r.nextDouble() * 3.6;
            double dx = Math.max(0, Math.max(CLEAR_X0 - x, x - CLEAR_X1)), dz = Math.max(0, Math.max(CLEAR_Z0 - 3 - z, z - CLEAR_Z1));
            if (Math.hypot(dx, dz) < size) continue;
            if (out.stream().anyMatch(p -> Math.hypot(p[0] - x, p[1] - z) < p[2] + size)) continue;
            out.add(new double[] {x, z, size});
        }
        return out.toArray(double[][]::new);
    }

    /** What makes each world but Earth different: takes the height of the plain hills and returns its own. */
    private int shape(SimplexNoise noise, int x, int z, int h, double n, double back, double[][] pits) {
        for (double[] p : pits) {
            double d = Math.hypot(x - p[0], z - p[1]) / p[2];
            if (d < .72) h = Math.max(1, h - (d < .4 ? 3 : 2));
            else if (d < 1) h++;
        }
        double line = 43.5 + 3.6 * Math.sin(x / 7.0) + n, off = Math.abs(z - line);
        boolean front = z > CLEAR_Z1;
        switch (terrain) {
            case CANYON -> {
                if (front && off < 2.8) return 1;
                if (front && off < 4) return 3;
                // Mesas: flat tops, sheer sides
                if (z > line && noise.fractal(x * .11, z * .11, 3, 2, .5, 2) > .18) return PLAIN + 4;
                return h;
            }
            case LAVA -> {
                if (front && off < 1.9) { lava[x][z] = true; return 3; }
                if (front && off < 3.2) return 4;
                return z > line ? PLAIN + (n > .3 ? 1 : 0) : h;
            }
            case ROCK -> {
                gone[x][z] = Math.pow(Math.abs(x - 30) / 26.0, 3) + Math.pow(Math.abs(z - 24) / 24.5, 3) + n * .4 > 1;
                return h;
            }
            case VOLCANO -> {
                double d = Math.hypot(x - 9, z - 8);
                if (d < 2.6) { lava[x][z] = true; return PLAIN + 13; }
                if (d < 11.5) return Math.max(h, PLAIN + (int) Math.round((11.5 - d) * 1.75));
                double lake = noise.fractal(x * .1, z * .1, 11, 2, .5, 2);
                if (front && z > CLEAR_Z1 + 3 && lake > .12) { lava[x][z] = true; return 4; }
                return h;
            }
            case ICE -> {
                double split = Math.abs(noise.fractal(x * .05, z * .05, 13, 2, .5, 2));
                if (split < .045 && (front || back > .35)) return Math.max(1, h - 4);
                if (front && z > CLEAR_Z1 + 2) return PLAIN + (noise.fractal(x * .13, z * .13, 4, 2, .5, 2) > .25 ? 2 : 0);
                return h;
            }
            case DECK -> {
                double dx = Math.abs(x - 29.5), dz = Math.abs(z - 24);
                gone[x][z] = dx > 24 || dz > 22 || dx + dz > 37;
                // Raised decks in rectangles at the back and the left
                int bx = x / 7, bz = z / 5;
                double up = Math.max((17 - bz * 5) / 9.0, (12 - bx * 7) / 8.0);
                return PLAIN + 2 * (int) Math.clamp(Math.round(up + noise.eval(bx * 1.7, bz * 2.3, 3) * .8), 0, 3);
            }
            default -> { return h; }
        }
    }

    public static boolean inside(int x, int z) { return x >= 0 && z >= 0 && x < SIZE && z < SIZE; }

    /** Height in steps, or -1 off the map. */
    public int height(int x, int z) { return inside(x, z) ? height[x][z] : -1; }
    /** Height in tiles. */
    public float y(int x, int z) { return height(x, z) * STEP; }
    public boolean water(int x, int z) { return inside(x, z) && water[x][z]; }
    public boolean ore(int x, int z) { return inside(x, z) && ore[x][z]; }
    /** Molten rock, which nothing can stand on or cross. */
    public boolean lava(int x, int z) { return inside(x, z) && lava[x][z]; }
    /** Past the edge of a floating world. */
    public boolean gone(int x, int z) { return inside(x, z) && gone[x][z]; }
    /** Dry ground that holds a person's weight. */
    public boolean firm(int x, int z) { return inside(x, z) && !water[x][z] && !lava[x][z] && !gone[x][z]; }
    public Terrain terrain() { return terrain; }
    /** Soil, grass, trees and a river: Earth only. */
    public boolean living() { return terrain == Terrain.RIVER; }
    /** What a mine digs for here. */
    public String seam() { return terrain == Terrain.DECK ? "gas vent" : "ore"; }
    /** For scattering things on this land the same way each time. */
    public long seed() { return seed; }

    /** Whether ore lies within {@code reach} tiles of a {@code w} × {@code d} plot, diagonals included. */
    public boolean oreWithin(int x, int z, int w, int d, int reach) {
        for (int i = x - reach; i < x + w + reach; i++) for (int k = z - reach; k < z + d + reach; k++)
            if (ore(i, k)) return true;
        return false;
    }

    /** Ore tiles within {@code reach} tiles of a plot. */
    public int oreCount(int x, int z, int w, int d, int reach) {
        int n = 0;
        for (int i = x - reach; i < x + w + reach; i++) for (int k = z - reach; k < z + d + reach; k++) if (ore(i, k)) n++;
        return n;
    }

    /** Whether open water lies within {@code reach} tiles of a plot. */
    public boolean waterWithin(int x, int z, int w, int d, int reach) {
        if (!living()) return false;
        for (int i = x - reach; i < x + w + reach; i++) for (int k = z - reach; k < z + d + reach; k++)
            if (water(i, k)) return true;
        return false;
    }

    /** Whether there is any open water here at all. */
    public boolean hasWater() { return living(); }

    public static boolean inSquare(int x, int z) {
        return x >= SQUARE && z >= SQUARE && x < SQUARE + SQUARE_SIZE && z < SQUARE + SQUARE_SIZE;
    }
}
