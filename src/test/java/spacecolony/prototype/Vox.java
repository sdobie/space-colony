package spacecolony.prototype;

/** A small voxel model, {@link #PER_TILE} voxels to a map tile, turned into a {@link Mesh}. */
final class Vox {
    static final int PER_TILE = 8;
    static final int GLOW = 1 << 24;

    final int w, h, d;
    private final int[] v; // 0 empty, else 0x80000000 | flags | rgb

    Vox(int w, int h, int d) { this.w = w; this.h = h; this.d = d; v = new int[w * h * d]; }

    Vox box(int x, int y, int z, int bw, int bh, int bd, int rgb) {
        for (int i = x; i < x + bw; i++) for (int j = y; j < y + bh; j++) for (int k = z; k < z + bd; k++) set(i, j, k, rgb);
        return this;
    }

    Vox clear(int x, int y, int z, int bw, int bh, int bd) {
        for (int i = x; i < x + bw; i++) for (int j = y; j < y + bh; j++) for (int k = z; k < z + bd; k++)
            if (in(i, j, k)) v[idx(i, j, k)] = 0;
        return this;
    }

    /** Upright cylinder about (cx, cz) in voxel units. */
    Vox cyl(double cx, int y, double cz, double r, int ch, int rgb) {
        for (int i = 0; i < w; i++) for (int k = 0; k < d; k++) {
            double dx = i + .5 - cx, dz = k + .5 - cz;
            if (dx * dx + dz * dz <= r * r) for (int j = y; j < y + ch; j++) set(i, j, k, rgb);
        }
        return this;
    }

    /** Upper half of a ball. */
    Vox dome(double cx, int y, double cz, double r, int rgb) {
        for (int j = 0; j <= r; j++) {
            double rr = Math.sqrt(Math.max(0, r * r - j * j));
            cyl(cx, y + j, cz, rr, 1, rgb);
        }
        return this;
    }

    /** Gabled roof along x, over a (bw x bd) box, stepping in one voxel per layer. */
    Vox gable(int x, int y, int z, int bw, int bd, int rgb) {
        for (int j = 0; j * 2 < bd; j++) box(x, y + j, z + j, bw, 1, bd - 2 * j, j % 2 == 0 ? rgb : Mesh.shade(rgb, .93));
        return this;
    }

    void set(int x, int y, int z, int rgb) { if (in(x, y, z)) v[idx(x, y, z)] = 0x80000000 | rgb; }
    boolean solid(int x, int y, int z) { return in(x, y, z) && v[idx(x, y, z)] != 0; }
    private boolean in(int x, int y, int z) { return x >= 0 && y >= 0 && z >= 0 && x < w && y < h && z < d; }
    private int idx(int x, int y, int z) { return (y * d + z) * w + x; }

    /** Turned {@code q} quarter turns about the vertical axis. */
    Vox turned(int q) {
        Vox a = this;
        for (int i = 0; i < (q & 3); i++) {
            Vox b = new Vox(a.d, a.h, a.w);
            for (int x = 0; x < a.w; x++) for (int y = 0; y < a.h; y++) for (int z = 0; z < a.d; z++) {
                int c = a.v[a.idx(x, y, z)];
                if (c != 0) b.v[b.idx(a.d - 1 - z, y, x)] = c;
            }
            a = b;
        }
        return a;
    }

    /** The layers below {@code layers} only: how a half-built building looks. */
    Mesh mesh(int layers) {
        Mesh m = new Mesh();
        float s = 1f / PER_TILE;
        int top = Math.min(h, layers);
        for (int y = 0; y < top; y++) for (int z = 0; z < d; z++) for (int x = 0; x < w; x++) {
            int c = v[idx(x, y, z)];
            if (c == 0) continue;
            boolean glow = (c & GLOW) != 0;
            int rgb = glow ? c : Mesh.shade(c & 0xffffff, .95 + .1 * Mesh.hash(x, y, z));
            int mat = glow ? Mesh.GLOW : Mesh.PLAIN;
            float fx = x * s, fy = y * s, fz = z * s;
            if (!solid(x + 1, y, z)) m.face(Mesh.PX, fx + s, fy, fz, s, s, glow ? rgb : ao(rgb, x + 1, y, z, 0), mat);
            if (!solid(x - 1, y, z)) m.face(Mesh.NX, fx, fy, fz, s, s, glow ? rgb : ao(rgb, x - 1, y, z, 0), mat);
            if (y + 1 >= top || !solid(x, y + 1, z)) m.face(Mesh.PY, fx, fy + s, fz, s, s, glow ? rgb : ao(rgb, x, y + 1, z, 1), mat);
            if (!solid(x, y, z + 1)) m.face(Mesh.PZ, fx, fy, fz + s, s, s, glow ? rgb : ao(rgb, x, y, z + 1, 2), mat);
            if (!solid(x, y, z - 1)) m.face(Mesh.NZ, fx, fy, fz, s, s, glow ? rgb : ao(rgb, x, y, z - 1, 2), mat);
        }
        return m;
    }

    Mesh mesh() { return mesh(h); }

    /** Darkens a face by how many cells around the open one in front of it are filled. */
    private int ao(int rgb, int x, int y, int z, int axis) {
        int c = 0;
        for (int a = -1; a <= 1; a++) for (int b = -1; b <= 1; b++) {
            if (a == 0 && b == 0) continue;
            int xx = x + (axis == 0 ? 0 : a), yy = y + (axis == 0 ? a : axis == 1 ? 0 : b), zz = z + (axis == 0 ? b : axis == 1 ? b : 0);
            if (yy < 0 || solid(xx, yy, zz)) c++;
        }
        return Mesh.shade(rgb, 1 - .055 * c);
    }
}
