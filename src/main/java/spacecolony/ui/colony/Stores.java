package spacecolony.ui.colony;

import java.util.Map;
import spacecolony.sim.Resource;
import spacecolony.voxel.Mesh;

/** The goods at a depot (Plan 17): eight bays in front of it and containers under its roof, filled as the stock is. */
final class Stores {
    private static final int BAYS = 8;
    /** What each bay holds, from left to right. */
    private static final Resource[][] HOLDS = {
        {Resource.ORE}, {Resource.METAL}, {Resource.SILICATE}, {Resource.ICE},
        {Resource.WATER}, {Resource.FOOD}, {Resource.BIOMASS}, {Resource.HYDROGEN, Resource.SYNFUEL}};
    private static final int[] CONTAINERS = { 0x3C9C94, 0xE8842C, 0x2F4F7A, 0xF4F2EC, 0xE8842C, 0x3C9C94 };
    /** A stock this big fills its bay. */
    private static final double FULL = 1000;

    private final int[] shown = new int[BAYS + 1];
    private Mesh mesh;

    /** How full a bay looks: 10 shows, 100 is a third, 1,000 is full. */
    static double fill(double amount) { return amount <= 0 ? 0 : Math.min(1, Math.sqrt(amount / FULL)); }

    /** Pieces in bay {@code i}, or containers for the last, for tests. */
    int pieces(int i) { return shown[i]; }

    /** Takes in the stock; the piles are only built again when one looks different. */
    void show(Map<Resource, Double> stock, float x, float y, float z, float roofX, float roofZ) {
        boolean same = mesh != null;
        for (int i = 0; i <= BAYS; i++) {
            double n = 0;
            if (i == BAYS) n = stock.getOrDefault(Resource.COMPONENTS, 0.0);
            else for (Resource r : HOLDS[i]) n += stock.getOrDefault(r, 0.0);
            int pieces = n < 1 ? 0 : (int) Math.ceil(fill(n) * (i == BAYS ? 6 : 32));
            same &= pieces == shown[i];
            shown[i] = pieces;
        }
        if (same) return;
        mesh = new Mesh();
        for (int i = 0; i < BAYS; i++) pile(i, x + i * .5f + .05f, y, z + .06f);
        for (int i = 0; i < shown[BAYS]; i++)
            mesh.add(BuildingModels.container(CONTAINERS[i]).mesh(), roofX + (1 + i / 2 * 5) / 8f, y + (1 + i % 2 * 4) / 8f, roofZ + 1 / 8f);
    }

    Mesh mesh() { return mesh; }

    /** Painted lines and a low kerb between the bays. */
    static void bays(Mesh m, float x, float y, float z) {
        for (int i = 0; i <= BAYS; i++) m.box(x + i * .5f - .02f, y, z, .04f, .05f, .72f, i % BAYS == 0 ? 0xE8842C : 0xF4F2EC, Mesh.PLAIN);
        m.box(x, y, z - .02f, BAYS * .5f, .05f, .04f, 0xF4F2EC, Mesh.PLAIN);
    }

    /** One bay, .4 wide and .65 deep. */
    private void pile(int bay, float x, float y, float z) {
        int n = shown[bay];
        if (n == 0) return;
        switch (HOLDS[bay][0]) {
            case ORE -> heap(n, x, y, z, 0xB8683A, 0x8C5A3C, bay);
            case SILICATE -> heap(n, x, y, z, 0xE2D4B0, 0xCDBB90, bay);
            case METAL -> stack(n, x, y, z, 1, 3, .38f, .17f, .09f, 0xB9C4CE, 0x9AA7B4, bay);
            case ICE -> stack(n, x, y, z, 2, 3, .18f, .18f, .17f, 0xBFE4F4, 0xA6D3EA, bay);
            case WATER -> stack(n, x, y, z, 2, 3, .16f, .16f, .20f, 0x3F8FC0, 0x357DAB, bay);
            case FOOD -> stack(n, x, y, z, 2, 3, .18f, .18f, .15f, 0xC58A4E, 0x7FB046, bay);
            case BIOMASS -> stack(n, x, y, z, 1, 3, .36f, .19f, .13f, 0x86A544, 0x73913A, bay);
            default -> stack(n, x, y, z, 2, 3, .16f, .17f, .22f, 0xE8842C, 0xF4F2EC, bay);
        }
    }

    /** Boxes in layers of {@code across} by {@code deep}; {@code n} of 32, whatever a layer holds. */
    private void stack(int n, float x, float y, float z, int across, int deep, float w, float d, float h, int a, int b, int seed) {
        int count = across == 1 ? (n + 1) / 2 : n;
        for (int i = 0; i < count; i++) {
            int layer = i / (across * deep), row = i % (across * deep) / across, col = i % across;
            float in = across == 1 ? .02f : 0, nudge = (float) (Mesh.hash(i, seed, 6) - .5) * .015f;
            mesh.box(x + in + col * .2f + nudge, y + layer * h, z + row * .21f + nudge, w, h * .94f, d, Mesh.hash(i, seed, 4) > .45 ? a : b, Mesh.PLAIN);
        }
    }

    /** Loose stuff: little columns, highest in the middle, that rise as more is tipped on. */
    private void heap(int n, float x, float y, float z, int a, int b, int seed) {
        double high = .08 + .62 * n / 32;
        for (int i = 0; i < 4; i++) for (int k = 0; k < 6; k++) {
            double u = Math.abs(i - 1.5) / 2.4, v = Math.abs(k - 2.5) / 3.4, h = high * (1 - u * u - v) * (.85 + .3 * Mesh.hash(i, k, seed));
            if (h < .03) continue;
            mesh.box(x + i * .1f, y, z + k * .106f, .1f, (float) h, .106f, Mesh.mix(a, b, Mesh.hash(i, seed, k)), Mesh.PLAIN);
        }
    }
}
