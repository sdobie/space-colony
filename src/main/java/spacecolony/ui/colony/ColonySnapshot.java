package spacecolony.ui.colony;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import spacecolony.sim.BuildCost;
import spacecolony.sim.Building;
import spacecolony.sim.BuildingType;
import spacecolony.sim.Construction;
import spacecolony.sim.Event;
import spacecolony.sim.EventKind;
import spacecolony.sim.EventSeverity;
import spacecolony.sim.GoalState;
import spacecolony.sim.Placement;
import spacecolony.sim.Resource;
import spacecolony.sim.Road;
import spacecolony.sim.Ship;
import spacecolony.sim.ShipClass;
import spacecolony.sim.ShipState;
import spacecolony.sim.ShipYards;
import spacecolony.sim.Site;
import spacecolony.sim.World;
import spacecolony.sim.commands.BuildBuildingCommand;
import spacecolony.sim.commands.Command;
import spacecolony.sim.economy.BuildingOutcome;
import spacecolony.sim.economy.FlowLine;
import spacecolony.world.ColonyMap;

/**
 * What the colony view draws, copied from the {@link World} on the UI thread. Immutable, and
 * shares nothing that changes, so the drawing thread can use it while the game ticks on.
 * {@code ships} are the ones here, {@code left} those that have gone and not yet arrived, with the
 * first launch among them. {@code day} is the game's tick.
 */
public record ColonySnapshot(String siteId, String bodyId, ColonyMap land, List<Standing> buildings,
                             List<Planned> planned, int population, long day, Town town, List<Craft> ships,
                             Set<Departure> left, List<Strike> strikes) {

    /**
     * How the place is doing. {@code power}: the share of the electricity it needs that it has.
     * {@code dust}: how much light impact dust takes, 0 to 1. {@code flare}: plants are down after one.
     */
    public record Town(Map<Resource, Double> stock, double morale, double power, double dust, boolean flare) {
        public Town { stock = Map.copyOf(stock); }
    }

    /** A ship here: {@code built} runs 0 to 1 on the pad of the spaceport {@code yard}, which is 0 once it has flown. */
    public record Craft(String id, ShipClass type, double built, int yard) {}

    /** A ship on its way from here. The first launch has no ship and no type. */
    public record Departure(String ship, long day, ShipClass type) {
        static final Departure FIRST = new Departure("first launch", 0, null);
        boolean first() { return type == null; }
    }

    /** A meteor: the buildings it damaged, which may since have been repaired. */
    public record Strike(long day, List<Integer> hit, boolean great) {
        public Strike { hit = List.copyOf(hit); }
    }

    /** One building: {@code progress} runs 0 to 1 while a new one or an upgrade goes up, {@code rocket}
     * 1 while the first rocket waits
     * on its pad, {@code offline} is out after a solar flare, {@code dry} a farm short of water, {@code struck} hit by a meteor. */
    public record Standing(int id, BuildingType type, int level, int x, int z, int turn,
                           boolean underConstruction, double progress, boolean damaged, boolean working, double rocket,
                           boolean offline, boolean dry, boolean struck) {
        /** As it was before it was hit. */
        Standing unhurt() { return new Standing(id, type, level, x, z, turn, underConstruction, progress, false, working, rocket, offline, dry, false); }
    }

    /** Ordered but not begun: orders take effect on the next day, so one placed while paused waits here. */
    public record Planned(BuildingType type, int x, int z, int turn) {}

    public ColonySnapshot {
        buildings = List.copyOf(buildings);
        planned = List.copyOf(planned);
        ships = List.copyOf(ships);
        left = Set.copyOf(left);
        strikes = List.copyOf(strikes);
    }

    /** {@code queued}: the engine's orders not yet carried out. */
    public static ColonySnapshot of(World w, Site s, List<Command> queued) {
        List<Standing> standing = new ArrayList<>();
        for (int i = 0; i < s.buildings.size(); i++) {
            Building b = s.buildings.get(i);
            if (!b.isPlaced()) continue;
            BuildingOutcome o = s.lastDay == null ? null : s.lastDay.outcome(i);
            standing.add(new Standing(b.id, b.type, b.level, b.x, b.z, b.turn, b.isUnderConstruction(), progress(b),
                !b.enabled, b.isOperational() && (o == null || o.limit() == null || o.efficiency() > .01), rocket(w, b),
                b.enabled && b.offlineDays > 0, b.type == BuildingType.FARM && dry(s, i),
                b.damagedBy == EventKind.METEOR_STRIKE));
        }
        List<Planned> planned = new ArrayList<>();
        for (Command c : queued)
            if (c instanceof BuildBuildingCommand bb && bb.siteId().equals(s.id) && bb.hasSpot())
                planned.add(new Planned(bb.type(), bb.x(), bb.z(), bb.turn()));
        return new ColonySnapshot(s.id, s.bodyId, Placement.land(w, s), standing, planned, s.population, w.tick,
            town(s), ships(w, s), left(w, s), strikes(w, s));
    }

    private static Town town(Site s) {
        Map<Resource, Double> stock = new EnumMap<>(Resource.class);
        s.stockpile.forEach((r, n) -> { if (n != null && n > 0) stock.put(r, n); });
        double dust = s.dustDays <= 0 ? 0 : Math.clamp(1.6 * (1 - s.dustFactor), .3, .8);
        return new Town(stock, s.morale, s.lastDay == null ? 1 : s.lastDay.powerFactor, dust,
            s.buildings.stream().anyMatch(b -> b.enabled && b.offlineDays > 0));
    }

    /** The water has run out, and it went short yesterday. */
    private static boolean dry(Site s, int building) {
        if (s.lastDay == null || s.stockpile.getOrDefault(Resource.WATER, 0.0) >= 1) return false;
        for (FlowLine l : s.lastDay.linesOf(building))
            if (l.resource() == Resource.WATER && l.wanted() < 0 && l.amount() > .7 * l.wanted()) return true;
        return false;
    }

    /** Before the first launch its rocket waits on a finished pad. */
    private static double rocket(World w, Building b) {
        return b.type == BuildingType.SPACEPORT && b.level >= Construction.SPACEPORT_READY && !Road.spaceOpen(w) ? 1 : 0;
    }

    private static List<Craft> ships(World w, Site s) {
        List<Craft> out = new ArrayList<>();
        for (Ship ship : w.ships) if (s.id.equals(ship.currentSiteId) && ship.state != ShipState.IN_TRANSIT) {
            boolean building = ship.state == ShipState.BUILDING;
            out.add(new Craft(ship.id, ship.shipClass, building ? Math.max(.05, ShipYards.progress(ship)) : 1, building ? ship.yardBuildingId : 0));
        }
        return out;
    }

    private static Set<Departure> left(World w, Site s) {
        Set<Departure> out = new HashSet<>();
        if (s.id.equals(Road.HUB) && w.goals.tally(GoalState.LAUNCHES) > 0) out.add(Departure.FIRST);
        for (Ship ship : w.ships)
            if (ship.state == ShipState.IN_TRANSIT && ship.transit != null && s.id.equals(ship.transit.originSiteId()))
                out.add(new Departure(ship.id, ship.transit.departureTick(), ship.shipClass));
        return out;
    }

    private static List<Strike> strikes(World w, Site s) {
        List<Strike> out = new ArrayList<>();
        for (Event e : w.recentEvents) if (e.kind() == EventKind.METEOR_STRIKE && s.id.equals(e.siteId())) {
            List<Integer> hit = new ArrayList<>();
            for (Building b : s.buildings) if (b.damagedBy == EventKind.METEOR_STRIKE && b.damagedTick == e.tick() && b.isPlaced()) hit.add(b.id);
            out.add(new Strike(e.tick(), hit, e.severity() == EventSeverity.ERROR));
        }
        return out;
    }

    private static double progress(Building b) {
        if (!b.isUnderConstruction()) return 1;
        BuildCost step = b.level == 0 ? Construction.buildCost(b.type) : Construction.upgradeCost(b.type, b.level + 1);
        return step.days() <= 0 ? 1 : Math.max(0, Math.min(1, 1 - b.daysLeft / (double) step.days()));
    }

    /** {@link Placement}'s answer, counting what is ordered but not begun as already standing. */
    public String whyNot(BuildingType t, int x, int z, int turn) {
        List<Building> all = new ArrayList<>();
        for (Standing b : buildings) all.add(at(b.type(), b.x(), b.z(), b.turn()));
        for (Planned p : planned) all.add(at(p.type(), p.x(), p.z(), p.turn()));
        return Placement.whyNot(land, all, t, x, z, turn);
    }

    private static Building at(BuildingType t, int x, int z, int turn) {
        Building b = new Building(t, 1);
        b.put(new Placement.Spot(x, z, turn));
        return b;
    }

    public Standing find(int id) {
        for (Standing b : buildings) if (b.id() == id) return b;
        return null;
    }

    /** The building covering a tile, or null. */
    public Standing at(int x, int z) {
        for (Standing b : buildings) if (Placement.overlaps(at(b.type(), b.x(), b.z(), b.turn()), x, z, 1, 1)) return b;
        return null;
    }
}
