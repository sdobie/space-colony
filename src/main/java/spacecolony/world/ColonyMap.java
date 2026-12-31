package spacecolony.world;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * The land one colony stands on: {@value #SIZE} × {@value #SIZE} tiles of terraced ground with a
 * level clearing in the middle and ore in the hills behind it (Plan 15 §4). Earth also has a
 * river. It depends only on the game seed, the colony's id and the body, so it is never saved.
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
    private final boolean[][] water = new boolean[SIZE][SIZE], ore = new boolean[SIZE][SIZE];
    private final long seed;
    private final boolean living;

    /** The land of colony {@code siteId}; recently used maps are kept. */
    public static ColonyMap of(long worldSeed, String siteId, String bodyId) {
        synchronized (RECENT) {
            return RECENT.computeIfAbsent(new Key(worldSeed, siteId, bodyId),
                k -> new ColonyMap(worldSeed * 1000003L + Objects.hash(siteId, bodyId), "earth".equals(bodyId)));
        }
    }

    private ColonyMap(long seed, boolean living) {
        this.seed = seed;
        this.living = living;
        SimplexNoise noise = new SimplexNoise(seed);
        for (int x = 0; x < SIZE; x++) for (int z = 0; z < SIZE; z++) {
            double n = noise.fractal(x * .055, z * .055, 0, 4, .5, 2);
            double back = Math.max(0, (20 - z) / 20.0) + Math.max(0, (13 - x) / 13.0) * .9;
            double v = Math.pow(back, 1.25) * 11 + n * 3.4 - 1.2;
            // Broad terraces with real cliffs
            if (v > 2) v = 2 + 3 * Math.round((v - 2) / 3) + Math.max(-.4, Math.min(.6, n));
            int h = PLAIN + (int) Math.max(0, Math.round(v));
            if (living) {
                double river = 42 + 4.2 * Math.sin(x / 8.0) + n, d = Math.abs(z - river);
                if (d < 2.7 && z > CLEAR_Z1) { h = 2; water[x][z] = true; }
                else if (d < 5 || z > river) h = Math.min(h, PLAIN + (z > river + 5 ? (int) Math.max(0, Math.round(n * 4)) : 0));
            }
            boolean clearing = x >= CLEAR_X0 && x <= CLEAR_X1 && z >= CLEAR_Z0 && z <= CLEAR_Z1;
            height[x][z] = clearing ? PLAIN : h;
            ore[x][z] = !clearing && h > PLAIN && noise.fractal(x * .16, z * .16, 7, 2, .5, 2) > .22;
        }
        // Wherever the noise left the clearing's back edge without ore, an outcrop makes up for it.
        for (int x = 18; x <= 42; x += 8) if (!oreWithin(x, CLEAR_Z0 - 2, 2, 2, 1)) {
            for (int i = x; i < x + 2; i++) {
                ore[i][CLEAR_Z0 - 2] = true;
                height[i][CLEAR_Z0 - 2] = Math.max(PLAIN + 1, height[i][CLEAR_Z0 - 2]);
            }
        }
    }

    public static boolean inside(int x, int z) { return x >= 0 && z >= 0 && x < SIZE && z < SIZE; }

    /** Height in steps, or -1 off the map. */
    public int height(int x, int z) { return inside(x, z) ? height[x][z] : -1; }
    /** Height in tiles. */
    public float y(int x, int z) { return height(x, z) * STEP; }
    public boolean water(int x, int z) { return inside(x, z) && water[x][z]; }
    public boolean ore(int x, int z) { return inside(x, z) && ore[x][z]; }
    /** Soil, grass, trees and a river: Earth only, for now. */
    public boolean living() { return living; }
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
        if (!living) return false;
        for (int i = x - reach; i < x + w + reach; i++) for (int k = z - reach; k < z + d + reach; k++)
            if (water(i, k)) return true;
        return false;
    }

    /** Whether there is any open water here at all. */
    public boolean hasWater() { return living; }

    public static boolean inSquare(int x, int z) {
        return x >= SQUARE && z >= SQUARE && x < SQUARE + SQUARE_SIZE && z < SQUARE + SQUARE_SIZE;
    }
}
