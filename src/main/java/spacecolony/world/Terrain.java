package spacecolony.world;

/** The kinds of land a colony can stand on (Plan 18). */
public enum Terrain {
    /** Earth: grass, forest and a river. */
    RIVER,
    /** Mars: mesas and a dry canyon. */
    CANYON,
    /** Venus: cracked plains and a river of lava. */
    LAVA,
    /** Mercury: ground pitted by craters. */
    CRATERS,
    /** The belts: a rock adrift in space, with an edge to fall off. */
    ROCK,
    /** Io: a volcano and lakes of lava. */
    VOLCANO,
    /** Europa: sheets of ice, split by ravines. */
    ICE,
    /** Jovian: a platform that floats above the clouds. */
    DECK;

    public static Terrain of(String bodyId) {
        return switch (bodyId) {
            case "earth" -> RIVER;
            case "mars" -> CANYON;
            case "venus" -> LAVA;
            case "belt-a", "belt-b", "belt-c" -> ROCK;
            case "io" -> VOLCANO;
            case "europa" -> ICE;
            case "jovian" -> DECK;
            default -> CRATERS;
        };
    }

    /** Whether it ends before the map does, with nothing below. */
    public boolean floating() { return this == ROCK || this == DECK; }
}
