package spacecolony.sim;

import java.util.ArrayList;
import java.util.List;

/** Which research each building waits for (Plan 16 §6.3), and what else holds the spaceport back. */
public final class Unlocks {
    private Unlocks() {}

    /** The tech that lets a colony build a {@code t} or raise one to {@code level}, or null when none is needed. */
    public static String techFor(BuildingType t, int level) {
        return switch (t) {
            case REFINERY -> "metalworking";
            case FACTORY -> "manufacturing";
            case FUEL_PLANT, ELECTROLYZER -> "fuel-chemistry";
            case SPACEPORT -> level <= 1 ? "rocketry" : "orbital-launch";
            default -> null;
        };
    }

    /** Whether the player may order a {@code t} at all, money and land aside. */
    public static boolean open(World w, BuildingType t) { return whyNot(w, t, 1) == null; }

    /** Why level {@code level} of a {@code t} can't be ordered yet, or null. */
    public static String whyNot(World w, BuildingType t, int level) {
        if (t == BuildingType.LANDING_PAD) return "Landing pads come with new colonies";
        String tech = techFor(t, level);
        if (tech != null && !w.tech.researched.contains(tech)) return "Research " + TechCatalog.get(tech).name() + " first";
        if (t == BuildingType.SPACEPORT && w.chapter.ordinal() < Road.Chapter.REACHING.ordinal())
            return "Finish chapter 2, " + Road.Chapter.STANDING.title() + ", first";
        return null;
    }

    /** What researching {@code techId} lets the player build, in words. */
    public static List<String> openedBy(String techId) {
        List<String> out = new ArrayList<>();
        for (BuildingType t : BuildingType.values())
            if (techId.equals(techFor(t, 1)))
                out.add(t == BuildingType.SPACEPORT ? "Spaceport, stage 1" : BuildingCatalog.displayName(t));
        if (techId.equals(techFor(BuildingType.SPACEPORT, 2))) out.add("Spaceport, stages 2 and 3");
        return out;
    }
}
