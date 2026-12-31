package spacecolony.sim;

/** How many tiles a building covers, with its door on the {@code +z} side before turning. */
public record Footprint(int w, int d) {
    public static Footprint of(BuildingType t) {
        return switch (t) {
            case HABITAT, MINE, REFINERY, POWER_PLANT, RESEARCH_LAB, FUEL_PLANT, ELECTROLYZER -> new Footprint(3, 3);
            case FURNACE -> new Footprint(3, 2);
            case FARM -> new Footprint(4, 4);
            case FACTORY -> new Footprint(4, 3);
            case SPACEPORT -> new Footprint(8, 8);
            case WATER_PUMP -> new Footprint(2, 3);
            case LANDING_PAD -> new Footprint(4, 4);
        };
    }

    /** After {@code turn} quarter turns: an odd number swaps width and depth. */
    public Footprint turned(int turn) { return (turn & 1) == 0 ? this : new Footprint(d, w); }

    public static Footprint of(BuildingType t, int turn) { return of(t).turned(turn); }
}
