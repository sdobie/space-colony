package spacecolony.sim;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import spacecolony.sim.economy.DayReport;

/**
 * The road to space (Plan 16 §6.2): three chapters that take Earth Hub from a depot by a river to
 * its first launch, which opens the solar system. {@code RoadPhase} moves the player along; the
 * card on screen asks {@link #steps} what is left.
 */
public final class Road {
    private Road() {}

    public static final String HUB = "site-earth-hub";
    /** People chapter 1 and chapter 2 ask for. */
    public static final int FOOTHOLD_PEOPLE = 60, STANDING_PEOPLE = 200;
    /** Days in a row chapter 2 asks for. */
    public static final int STEADY_DAYS = 30;
    /** Fuel value the first launch burns. */
    public static final double LAUNCH_FUEL = 60;
    /** A store this full counts as steady, whatever the day's net. */
    private static final double FULL_ENOUGH = .9;

    public enum Chapter {
        FOOTHOLD("Foothold", "Feed and water a small town."),
        STANDING("Standing on its own", "Make what you need yourself."),
        REACHING("Reaching up", "Build a spaceport and launch."),
        /** The first rocket has flown: ships, routes and colonies are open. */
        OPEN("Space is open", "");
        private final String title, aim;
        Chapter(String title, String aim) { this.title = title; this.aim = aim; }
        public String title() { return title; }
        public String aim() { return aim; }
    }

    /** One line of the card. */
    public record Step(String text, boolean done) {}

    /** Whether ships can be built and sent. */
    public static boolean spaceOpen(World w) { return w.chapter == Chapter.OPEN; }

    /** Why ships can't be used yet, or null. */
    public static String whyNotShips(World w) {
        return spaceOpen(w) ? null : "Space opens with your first launch from Earth Hub";
    }

    /** What Earth sends when {@code c} is finished. */
    public static Map<Resource, Double> reward(Chapter c) {
        Map<Resource, Double> m = new EnumMap<>(Resource.class);
        switch (c) {
            case FOOTHOLD -> { m.put(Resource.METAL, 60.0); m.put(Resource.COMPONENTS, 30.0); }
            case STANDING -> { m.put(Resource.METAL, 100.0); m.put(Resource.COMPONENTS, 40.0); }
            case REACHING -> { m.put(Resource.METAL, 100.0); m.put(Resource.COMPONENTS, 40.0); m.put(Resource.HYDROGEN, 200.0); }
            case OPEN -> { }
        }
        return m;
    }

    /** The current chapter's steps, in the order a player would take them. */
    public static List<Step> steps(World w) {
        List<Step> out = new ArrayList<>();
        Site hub = w.findSite(HUB);
        if (hub == null) return out;
        switch (w.chapter) {
            case FOOTHOLD -> {
                out.add(built(hub, BuildingType.WATER_PUMP, "Place a water pump on the river"));
                out.add(built(hub, BuildingType.FARM, "Place a farm"));
                out.add(built(hub, BuildingType.POWER_PLANT, "Place a power plant"));
                out.add(built(hub, BuildingType.HABITAT, "Place a habitat"));
                out.add(new Step("Reach " + FOOTHOLD_PEOPLE + " people (" + hub.population + ")", hub.population >= FOOTHOLD_PEOPLE));
                out.add(new Step("Hold food and water steady", fed(hub)));
            }
            case STANDING -> {
                out.add(built(hub, BuildingType.MINE, "Dig a mine"));
                out.add(new Step("Smelt metal", working(hub, BuildingType.FURNACE) || working(hub, BuildingType.REFINERY)));
                out.add(built(hub, BuildingType.RESEARCH_LAB, "Build a research lab"));
                out.add(new Step("Make components in a factory", working(hub, BuildingType.FACTORY)));
                out.add(new Step("Reach " + STANDING_PEOPLE + " people (" + hub.population + ")", hub.population >= STANDING_PEOPLE));
                out.add(new Step("Food, water and power steady for " + STEADY_DAYS + " days (" + w.steadyDays + ")",
                    w.steadyDays >= STEADY_DAYS));
            }
            case REACHING -> {
                out.add(researched(w, "rocketry"));
                out.add(new Step("Spaceport stage 1: the pad", portLevel(hub) >= 1));
                out.add(researched(w, "orbital-launch"));
                out.add(new Step("Stage 2: gantry and tower", portLevel(hub) >= 2));
                out.add(new Step("Stage 3: fuel and hangar", portLevel(hub) >= Construction.SPACEPORT_READY));
                double fuel = Fuels.valueOf(hub.stockpile);
                out.add(new Step(String.format("Fuel for launch (%.0f of %.0f)", Math.min(fuel, LAUNCH_FUEL), LAUNCH_FUEL),
                    fuel + 1e-9 >= LAUNCH_FUEL));
                out.add(new Step("Launch!", false));
            }
            case OPEN -> { }
        }
        return out;
    }

    /** Whether everything {@code w}'s chapter asks for is there today. The last chapter ends with the launch itself. */
    public static boolean chapterDone(World w) {
        if (w.chapter == Chapter.REACHING || w.chapter == Chapter.OPEN) return false;
        return steps(w).stream().allMatch(Step::done);
    }

    /** FOOD and WATER held steady yesterday. */
    public static boolean fed(Site s) {
        return s.lastDay != null && steady(s, Resource.FOOD) && steady(s, Resource.WATER);
    }

    /** As {@link #fed}, with enough power and enough people. */
    public static boolean standing(Site s) {
        DayReport d = s.lastDay;
        return fed(s) && d.powerFactor > 1 - 1e-9 && s.population >= STANDING_PEOPLE;
    }

    private static boolean steady(Site s, Resource r) {
        double have = s.stockpile.getOrDefault(r, 0.0);
        return have > 1e-6 && (s.lastDay.net(r) >= -.005 || have >= FULL_ENOUGH * s.stockpileCap.getOrDefault(r, 1000.0));
    }

    /** The highest spaceport level standing at {@code s}, 0 for none. */
    public static int portLevel(Site s) {
        int best = 0;
        for (Building b : s.buildings) if (b.type == BuildingType.SPACEPORT) best = Math.max(best, b.level);
        return best;
    }

    /** Why the first rocket can't go now, or null. */
    public static String whyNotLaunch(World w) {
        Site hub = w.findSite(HUB);
        if (hub == null) return "There is no Earth Hub to launch from";
        if (spaceOpen(w)) return "The first rocket has already flown";
        if (w.chapter != Chapter.REACHING) return "Finish chapter 2, " + Chapter.STANDING.title() + ", first";
        boolean ready = false;
        for (Building b : hub.buildings)
            ready |= b.type == BuildingType.SPACEPORT && b.level >= Construction.SPACEPORT_READY && b.isOperational();
        if (!ready) return portLevel(hub) >= Construction.SPACEPORT_READY ? "The spaceport is damaged: repair it first"
            : "The spaceport needs all three stages";
        double fuel = Fuels.valueOf(hub.stockpile);
        return fuel + 1e-9 >= LAUNCH_FUEL ? null
            : String.format("Needs fuel worth %.0f (have %.0f): make synfuel or hydrogen", LAUNCH_FUEL, Math.floor(fuel));
    }

    private static Step built(Site s, BuildingType t, String text) { return new Step(text, working(s, t)); }

    private static boolean working(Site s, BuildingType t) {
        return s.buildings.stream().anyMatch(b -> b.type == t && b.level > 0);
    }

    private static Step researched(World w, String tech) {
        return new Step("Research " + TechCatalog.get(tech).name(), w.tech.researched.contains(tech));
    }
}
