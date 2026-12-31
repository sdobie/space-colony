package spacecolony.sim;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Who works where (Plan 16 §6.5). Everyone in a colony works. Each building wants a number of
 * people for its level, and one that is short of them runs that much slower. Hands go to the
 * buildings set to {@link Priority#FIRST}, then the rest, in the order that keeps people alive.
 */
public final class Workforce {
    private Workforce() {}

    /** Which buildings get workers before others. */
    public enum Priority {
        FIRST("First"), NORMAL("Normal"), LAST("Last");
        private final String label;
        Priority(String label) { this.label = label; }
        public String label() { return label; }
        public Priority next() { return values()[(ordinal() + 1) % values().length]; }
    }

    /** One building's workers: how many it wants and has. */
    public record Crew(int wanted, int have) {
        public static final Crew NONE = new Crew(0, 0);
        /** Share of its people it has, 1 when it wants none. */
        public double share() { return wanted == 0 ? 1.0 : have / (double) wanted; }
    }

    /** People a level-{@code level} {@code t} wants. */
    public static int jobs(BuildingType t, int level) {
        return switch (t) {
            case HABITAT, LANDING_PAD -> 0;
            case POWER_PLANT -> 2 * level;
            case WATER_PUMP -> 4 * level;
            case FURNACE, FUEL_PLANT, ELECTROLYZER -> 8 * level;
            case FARM, RESEARCH_LAB -> 10 * level;
            case MINE, REFINERY -> 12 * level;
            case FACTORY -> 14 * level;
            // Nobody works on a launch site until it can launch.
            case SPACEPORT -> level < Construction.SPACEPORT_READY ? 0 : 20 + 10 * (level - Construction.SPACEPORT_READY);
        };
    }

    private static int urgency(BuildingType t) {
        return switch (t) {
            case WATER_PUMP -> 0;
            case FARM -> 1;
            case POWER_PLANT -> 2;
            case MINE -> 3;
            case REFINERY -> 4;
            case FURNACE -> 5;
            case FACTORY -> 6;
            case RESEARCH_LAB -> 7;
            case FUEL_PLANT -> 8;
            case ELECTROLYZER -> 9;
            case SPACEPORT -> 10;
            case HABITAT, LANDING_PAD -> 11;
        };
    }

    /** {@code people} shared out over {@code buildings}, one crew each, in list order. Idle and unfinished ones want nobody. */
    public static List<Crew> assign(int people, List<Building> buildings) {
        List<Crew> out = new ArrayList<>(buildings.size());
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < buildings.size(); i++) {
            out.add(Crew.NONE);
            if (buildings.get(i).isOperational()) order.add(i);
        }
        order.sort(Comparator.<Integer>comparingInt(i -> buildings.get(i).priority.ordinal())
            .thenComparingInt(i -> urgency(buildings.get(i).type))); // stable: older buildings first
        int left = Math.max(0, people);
        for (int i : order) {
            Building b = buildings.get(i);
            int want = jobs(b.type, b.level), have = Math.min(left, want);
            out.set(i, new Crew(want, have));
            left -= have;
        }
        return out;
    }

    /** The crew of {@code b} at {@code s} today. */
    public static Crew crewOf(Site s, Building b) {
        int i = s.buildings.indexOf(b);
        return i < 0 ? Crew.NONE : assign(s.population, s.buildings).get(i);
    }

    /** People every working building at {@code s} wants together. */
    public static int jobsAt(Site s) {
        int n = 0;
        for (Crew c : assign(0, s.buildings)) n += c.wanted();
        return n;
    }

    /** Research points these buildings make a day with {@code people} to run them. */
    public static double researchPerDay(TechState tech, int people, List<Building> buildings) {
        List<Crew> crews = assign(people, buildings);
        double points = 0;
        for (int i = 0; i < buildings.size(); i++) {
            Building b = buildings.get(i);
            if (b.enabled && b.type == BuildingType.RESEARCH_LAB)
                points += b.level * BuildingCatalog.LAB_POINTS * TechEffects.researchLabMultiplier(tech) * crews.get(i).share();
        }
        return points;
    }
}
