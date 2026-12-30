package spacecolony.ui.colony;

import java.util.ArrayList;
import java.util.List;
import spacecolony.sim.BuildCost;
import spacecolony.sim.Building;
import spacecolony.sim.BuildingType;
import spacecolony.sim.Construction;
import spacecolony.sim.Placement;
import spacecolony.sim.Site;
import spacecolony.sim.World;
import spacecolony.sim.commands.BuildBuildingCommand;
import spacecolony.sim.commands.Command;
import spacecolony.sim.economy.BuildingOutcome;
import spacecolony.world.ColonyMap;

/**
 * What the colony view draws, copied from the {@link World} on the UI thread. Immutable, and
 * shares nothing that changes, so the drawing thread can use it while the game ticks on.
 */
public record ColonySnapshot(String siteId, String bodyId, ColonyMap land, List<Standing> buildings,
                             List<Planned> planned, int population) {

    /** One building: {@code progress} runs 0 to 1 while a new one or an upgrade goes up. */
    public record Standing(int id, BuildingType type, int level, int x, int z, int turn,
                           boolean underConstruction, double progress, boolean damaged, boolean working) {}

    /** Ordered but not begun: orders take effect on the next day, so one placed while paused waits here. */
    public record Planned(BuildingType type, int x, int z, int turn) {}

    public ColonySnapshot {
        buildings = List.copyOf(buildings);
        planned = List.copyOf(planned);
    }

    /** {@code queued}: the engine's orders not yet carried out. */
    public static ColonySnapshot of(World w, Site s, List<Command> queued) {
        List<Standing> standing = new ArrayList<>();
        for (int i = 0; i < s.buildings.size(); i++) {
            Building b = s.buildings.get(i);
            if (!b.isPlaced()) continue;
            BuildingOutcome o = s.lastDay == null ? null : s.lastDay.outcome(i);
            standing.add(new Standing(b.id, b.type, b.level, b.x, b.z, b.turn, b.isUnderConstruction(), progress(b),
                !b.enabled, b.isOperational() && (o == null || o.limit() == null || o.efficiency() > .01)));
        }
        List<Planned> planned = new ArrayList<>();
        for (Command c : queued)
            if (c instanceof BuildBuildingCommand bb && bb.siteId().equals(s.id) && bb.hasSpot())
                planned.add(new Planned(bb.type(), bb.x(), bb.z(), bb.turn()));
        return new ColonySnapshot(s.id, s.bodyId, Placement.land(w, s), standing, planned, s.population);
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
