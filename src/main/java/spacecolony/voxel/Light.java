package spacecolony.voxel;

/**
 * How a frame is lit (Plan 17): the sun's and the sky's strength for red, green and blue, the sky's
 * colours, and haze. {@code haze} runs 0 (clear air) to 1. {@code lamps}, 0 to 1, is how far into
 * the evening it is: windows of {@link Mesh#EVENING} rooms light up with it. {@code power} is the
 * share of rooms that have electricity. {@code stars}, 0 to 1, is how clearly they show.
 */
public record Light(float sunR, float sunG, float sunB, float skyR, float skyG, float skyB,
                    int skyTop, int skyLow, int hazeColour, float haze, float lamps, float power, float stars) {

    /** Late morning under this sky. */
    public static Light day(int skyTop, int skyLow) {
        return new Light(.848f, .80f, .672f, .94f, 1f, 1.10f, skyTop, skyLow, skyLow, 0, 0, 1, 0);
    }
}
