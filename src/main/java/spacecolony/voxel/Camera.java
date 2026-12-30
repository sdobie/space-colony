package spacecolony.voxel;

/**
 * Where the view looks from: a point on the ground, a heading ({@code yaw}) and slope
 * ({@code pitch}) in radians, and a distance in tiles. Immutable, so a drawing thread can hold one
 * while the player moves on.
 */
public record Camera(double x, double y, double z, double yaw, double pitch, double dist) {
    static final double FOV = Math.toRadians(32);
    public static final double MIN_DIST = 9, MAX_DIST = 95, MIN_PITCH = .3, MAX_PITCH = 1.45;

    /** Slides over the ground by a drag of this many screen pixels, staying on a {@code size} map. */
    public Camera panned(double dx, double dy, int size) {
        double k = dist / 900, c = Math.cos(yaw), s = Math.sin(yaw), edge = Math.min(4, size / 2.0);
        return new Camera(clamp(x + (dx * c + dy * s) * k, edge, size - edge), y,
            clamp(z + (-dx * s + dy * c) * k, edge, size - edge), yaw, pitch, dist);
    }

    public Camera turned(double dYaw, double dPitch) {
        return new Camera(x, y, z, yaw + dYaw, clamp(pitch + dPitch, MIN_PITCH, MAX_PITCH), dist);
    }

    public Camera zoomed(double factor) {
        return new Camera(x, y, z, yaw, pitch, clamp(dist * factor, MIN_DIST, MAX_DIST));
    }

    private static double clamp(double v, double lo, double hi) { return Math.max(lo, Math.min(hi, v)); }
}
