package spacecolony.ui.colony;

import java.util.function.IntUnaryOperator;
import spacecolony.voxel.Mesh;
import static spacecolony.ui.colony.BuildingModels.*;

/**
 * What a world's buildings are made of (Plan 18). The shapes are the same modern ones everywhere;
 * off Earth the timber, the planting and the white render give way to what is at hand, and
 * nothing lives outdoors.
 */
enum Style {
    EARTH(0, 0, 0, 0, 0, 0),
    /** Pale adobe and copper, roofs under red soil. */
    MARS(0xEFE2D2, 0xDCC8B2, 0xB4623A, 0x8E4A2C, 0xA85A38, 0xC7B7A6),
    /** Ceramic the colour of bone, brass, basalt roofs. */
    VENUS(0xE9DFC4, 0xCFC09A, 0xB98A34, 0x8D6726, 0x5A4C3A, 0xA89C80),
    /** White shells and yellow, roofs under rubble. */
    ROCK(0xE6E7E8, 0xCDCFD1, 0xD9A62E, 0xB58722, 0x6E6762, 0xA3A3A3),
    /** Dark glass-fibre and sulphur. */
    IO(0xD9DCDD, 0xB9BDBF, 0x3E4650, 0x2F353D, 0xB99A3C, 0xB3AC96),
    /** White and deep blue, roofs of packed snow. */
    EUROPA(0xF4F8FA, 0xDCE7EE, 0x2F6E9C, 0x25587E, 0xCFE0EA, 0xB5C6D1),
    /** Ivory and teal, with turquoise decks. */
    JOVIAN(0xF6EFE0, 0xE4D8C0, 0x2E8C8A, 0x236C6B, 0x5FA9A2, 0xC4C0B6);

    private final int wall, wallAlt, accent, accentAlt, roof, ground;

    Style(int wall, int wallAlt, int accent, int accentAlt, int roof, int ground) {
        this.wall = wall;
        this.wallAlt = wallAlt;
        this.accent = accent;
        this.accentAlt = accentAlt;
        this.roof = roof;
        this.ground = ground;
    }

    boolean living() { return this == EARTH; }

    /** {@code crops}: this is a farm, whose green is food under glass. */
    IntUnaryOperator recolour(boolean crops) {
        if (living()) return c -> c;
        return c -> {
            int rgb = c & 0xffffff, flags = c & ~0xffffff, to = switch (rgb) {
                case WHITE -> wall;
                case OFFWHITE -> wallAlt;
                case TIMBER -> accent;
                case DTIMBER -> accentAlt;
                case PAVING -> ground;
                case CONCRETE -> Mesh.mix(CONCRETE, ground, .5);
                case SEDUM, 0x749548, 0xC9B34E, 0x8FAE5A, 0x9FA58C -> crops ? rgb
                    : Mesh.shade(roof, rgb == SEDUM ? 1 : rgb == 0x749548 ? .9 : rgb == 0xC9B34E ? 1.12 : .96);
                case LEAF -> crops ? rgb : Mesh.shade(roof, 1.2);
                case POOL -> ground;
                default -> rgb;
            };
            return to | flags;
        };
    }
}
