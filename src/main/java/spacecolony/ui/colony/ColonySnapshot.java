package spacecolony.ui.colony;

import java.util.ArrayList;
import java.util.List;
import spacecolony.sim.BuildCost;
import spacecolony.sim.Building;
import spacecolony.sim.BuildingType;
import spacecolony.sim.Construction;
import spacecolony.sim.GoalState;
import spacecolony.sim.Placement;
import spacecolony.sim.Road;
import spacecolony.sim.Ship;
import spacecolony.sim.ShipState;
import spacecolony.sim.ShipYards;
import spacecolony.sim.Site;
import spacecolony.sim.World;
import spacecolony.sim.commands.BuildBuildingCommand;
import spacecolony.sim.commands.Command;
import spacecolony.sim.economy.BuildingOutcome;
import spacecolony.world.ColonyMap;

/**
 * What the colony view draws, copied from the {@link World} on the UI thread. Immutable, and
 * shares nothing that changes, so the drawing thread can use it while the game ticks on.
 * {@code launches}: one key for each rocket that has left here and not yet arrived, and one for the first launch.
 */
public record ColonySnapshot(String siteId, String bodyId, ColonyMap land, List<Standing> buildings,
                             List<Planned> planned, int population, java.util.Set<String> launches) {

    static final String FIRST_LAUNCH = "first launch";

    /** One building: {@code progress} runs 0 to 1 while a new one or an upgrade goes up, {@code rocket}
     * how much of a rocket stands on a spaceport's pad. */
    public record Standing(int id, BuildingType type, int level, int x, int z, int turn,
                           boolean underConstruction, double progress, boolean damaged, boolean working, double rocket) {}

    /** Ordered but not begun: orders take effect on the next day, so one placed while paused waits here. */
    public record Planned(BuildingType type, int x, int z, int turn) {}

    public ColonySnapshot {
        buildings = List.copyOf(buildings);
        planned = List.copyOf(planned);
        launches = java.util.Set.copyOf(launches);
    }

    /** {@code queued}: the engine's orders not yet carried out. */
    public static ColonySnapshot of(World w, Site s, List<Command> queued) {
        List<Standing> standing = new ArrayList<>();
        for (int i = 0; i < s.buildings.size(); i++) {
            Building b = s.buildings.get(i);
            if (!b.isPlaced()) continue;
            BuildingOutcome o = s.lastDay == null ? null : s.lastDay.outcome(i);
            standing.add(new Standing(b.id, b.type, b.level, b.x, b.z, b.turn, b.isUnderConstruction(), progress(b),
                !b.enabled, b.isOperational() && (o == null || o.limit() == null || o.efficiency() > .01), rocket(w, s, b)));
        }
        List<Planned> planned = new ArrayList<>();
        for (Command c : queued)
            if (c instanceof BuildBuildingCommand bb && bb.siteId().equals(s.id) && bb.hasSpot())
                planned.add(new Planned(bb.type(), bb.x(), bb.z(), bb.turn()));
        return new ColonySnapshot(s.id, s.bodyId, Placement.land(w, s), standing, planned, s.population, launches(w, s));
    }

    /** Before the first launch the rocket waits on a finished pad; afterwards a pad shows the ship being built on it. */
    private static double rocket(World w, Site s, Building b) {
        if (b.type != BuildingType.SPACEPORT || b.level < Construction.SPACEPORT_READY) return 0;
        if (!Road.spaceOpen(w)) return 1;
        Ship ship = ShipYards.building(w, s, b);
        return ship == null ? 0 : Math.max(.05, ShipYards.progress(ship));
    }

    private static java.util.Set<String> launches(World w, Site s) {
        java.util.Set<String> out = new java.util.HashSet<>();
        if (s.id.equals(Road.HUB) && w.goals.tally(GoalState.LAUNCHES) > 0) out.add(FIRST_LAUNCH);
        for (Ship ship : w.ships)
            if (ship.state == ShipState.IN_TRANSIT && ship.transit != null && s.id.equals(ship.transit.originSiteId()))
                out.add(ship.id + "@" + ship.transit.departureTick());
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
