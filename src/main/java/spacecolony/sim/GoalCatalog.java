package spacecolony.sim;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Predicate;
import java.util.function.ToDoubleFunction;

public final class GoalCatalog {
    private static final Map<String, Goal> BY_ID = new LinkedHashMap<>();
    static {
        // Getting started (Plan 12 §6.1): a chain of quick goals, in the order a new player meets them.
        tally("first-building", "Break Ground", "Finish building something new.", 500, 20, GoalState.BUILDINGS);
        tally("first-research", "First Light", "Research a tech.", 500, 20, GoalState.TECHS);
        tally("first-upgrade", "Moving Up", "Finish a building upgrade.", 500, 30, GoalState.UPGRADES);
        state("water-positive", "Water Works",
            "End a day with a colony's WATER steady or rising, with people there and a working pump or refinery.", 750, 40,
            GoalCatalog::waterPositive);
        add(new Goal("pop-250", "Growing", "Total population across all sites >= 250.",
            GoalCategory.GETTING_STARTED, 750, 40, w -> totalPop(w) >= 250, w -> totalPop(w) / 250.0));
        state("first-fuel", "Fuel Up", "Make HYDROGEN or SYNFUEL at any colony.", 1000, 50, GoalCatalog::makesFuel);
        tally("first-launch", "Liftoff", "Launch the first rocket from Earth Hub.", 2000, 60, GoalState.LAUNCHES);
        tally("first-ship", "Shipwrights", "Build a ship.", 500, 30, GoalState.SHIPS_BUILT);
        state("first-survey", "Eyes Out", "Survey a body other than Earth with an explorer.", 750, 40,
            w -> w.surveyedBodies.stream().anyMatch(id -> !id.equals(spacecolony.world.SystemLayout.STARTING_SITE_BODY)));
        add(new Goal("second-colony", "Second Home", "Have two colonies.", GoalCategory.GETTING_STARTED, 1000, 60,
            w -> colonies(w) >= 2, w -> colonies(w) / 2.0));
        tally("first-delivery", "Special Delivery", "Unload cargo at a colony other than the one it came from.",
            750, 50, GoalState.DELIVERIES);
        tally("first-route", "Supply Line", "A ship on a supply route completes a round trip.", 1000, 60,
            GoalState.ROUTE_TRIPS);
        add(new Goal("pop-500", "Settled In", "Total population across all sites >= 500.",
            GoalCategory.GETTING_STARTED, 1000, 60, w -> totalPop(w) >= 500, w -> totalPop(w) / 500.0));

        Predicate<World> marsColony = w -> w.bodies.stream().filter(b -> b.id.equals("mars"))
            .flatMap(b -> b.sites.stream()).findAny().isPresent();
        add(new Goal("first-mars-colony", "Settle Mars",
            "Establish a site on Mars-analog.", GoalCategory.EXPANSION, 5000, 0,
            marsColony, binary(marsColony)));

        Predicate<World> selfSufficientMars = w -> w.bodies.stream().filter(b -> b.id.equals("mars")).flatMap(b -> b.sites.stream())
            .anyMatch(s -> s.productionRateCache.getOrDefault(Resource.FOOD, 0.0) > 0.0 && s.population > 0);
        add(new Goal("self-sufficient-mars", "Self-Sufficient Mars",
            "A Mars site with FOOD production rate >= consumption.", GoalCategory.EXPANSION, 8000, 0,
            selfSufficientMars, binary(selfSufficientMars)));

        Predicate<World> belt = w -> w.bodies.stream().filter(b -> b.type == BodyType.ASTEROID)
            .flatMap(b -> b.sites.stream()).findAny().isPresent();
        add(new Goal("belt-presence", "Reach the Belt",
            "Establish a site on any belt asteroid.", GoalCategory.EXPANSION, 6000, 200,
            belt, binary(belt)));

        Predicate<World> jovian = w -> w.bodies.stream()
            .filter(b -> b.id.equals("jovian") || (b.orbit.parentBodyId() != null && b.orbit.parentBodyId().equals("jovian")))
            .flatMap(b -> b.sites.stream()).findAny().isPresent();
        add(new Goal("jovian-presence", "Reach Jovian", "Site on Jovian-analog or its moons.",
            GoalCategory.EXPANSION, 10000, 500, jovian, binary(jovian)));

        add(new Goal("pop-1000", "Population: 1,000",
            "Total population across all sites >= 1,000.", GoalCategory.POPULATION, 0, 1000,
            w -> totalPop(w) >= 1000, w -> totalPop(w) / 1000.0));

        add(new Goal("pop-10000", "Population: 10,000",
            "Total population across all sites >= 10,000.", GoalCategory.POPULATION, 0, 5000,
            w -> totalPop(w) >= 10000, w -> totalPop(w) / 10000.0));

        add(new Goal("fleet-10", "Fleet of 10", "Own at least 10 ships.", GoalCategory.FLEET, 3000, 0,
            w -> builtShips(w) >= 10, w -> builtShips(w) / 10.0));

        add(new Goal("five-bodies", "Five-Body Network",
            "Have sites on 5 distinct bodies.", GoalCategory.EXPANSION, 12000, 1000,
            w -> settledBodies(w) >= 5, w -> settledBodies(w) / 5.0));
    }

    private static void tally(String id, String name, String desc, long credits, long research, String key) {
        Predicate<World> p = w -> w.goals.tally(key) >= 1;
        add(new Goal(id, name, desc, GoalCategory.GETTING_STARTED, credits, research, p, binary(p)));
    }

    private static void state(String id, String name, String desc, long credits, long research, Predicate<World> p) {
        add(new Goal(id, name, desc, GoalCategory.GETTING_STARTED, credits, research, p, binary(p)));
    }

    static boolean waterPositive(World w) {
        return w.bodies.stream().flatMap(b -> b.sites.stream()).anyMatch(s ->
            s.population > 0 && s.lastDay != null && s.lastDay.net(Resource.WATER) >= 0
                && s.buildings.stream().anyMatch(b -> (b.type == BuildingType.REFINERY || b.type == BuildingType.WATER_PUMP) && b.isOperational()));
    }

    static boolean makesFuel(World w) {
        return w.bodies.stream().flatMap(b -> b.sites.stream()).anyMatch(s ->
            s.productionRateCache.getOrDefault(Resource.HYDROGEN, 0.0) > 1e-9
                || s.productionRateCache.getOrDefault(Resource.SYNFUEL, 0.0) > 1e-9);
    }

    /** Number of colonies (sites) anywhere. */
    public static long colonies(World w) {
        return w.bodies.stream().mapToLong(b -> b.sites.size()).sum();
    }

    /** The next {@code n} goals not yet achieved, in catalog order (the getting-started chain first). */
    public static java.util.List<Goal> nextGoals(World w, int n) {
        return BY_ID.values().stream().filter(g -> !w.goals.achieved.contains(g.id())).limit(n).toList();
    }

    /** Total population across every site. Shared by the pop goals and the goals modal. */
    public static int totalPop(World w) {
        return w.bodies.stream().flatMap(b -> b.sites.stream()).mapToInt(s -> s.population).sum();
    }

    /** Number of bodies with at least one site. */
    public static long settledBodies(World w) {
        return w.bodies.stream().filter(b -> !b.sites.isEmpty()).count();
    }

    private static ToDoubleFunction<World> binary(Predicate<World> p) {
        return w -> p.test(w) ? 1.0 : 0.0;
    }

    private static void add(Goal g) { BY_ID.put(g.id(), g); }
    public static Goal get(String id) { return BY_ID.get(id); }
    public static java.util.Collection<Goal> all() { return BY_ID.values(); }
    private GoalCatalog() {}

    /** Ships that are finished; one under construction doesn't count yet (Plan 10). */
    static long builtShips(World w) {
        return w.ships.stream().filter(s -> s.state != ShipState.BUILDING).count();
    }
}
