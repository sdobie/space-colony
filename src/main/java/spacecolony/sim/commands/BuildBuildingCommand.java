package spacecolony.sim.commands;

import spacecolony.sim.BuildingType;

/** Start a building with its corner on tile (x, z), or wherever suits it best when {@code x} is negative. */
public record BuildBuildingCommand(String siteId, BuildingType type, int x, int z, int turn) implements Command {
    /** Leaves the spot to the colony ({@link spacecolony.sim.Placement#bestSpot}). */
    public BuildBuildingCommand(String siteId, BuildingType type) { this(siteId, type, -1, -1, 0); }

    public boolean hasSpot() { return x >= 0; }
}
