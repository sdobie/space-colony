package spacecolony.sim.commands;

import spacecolony.sim.Workforce;

/** Which turn a building gets when workers are shared out (Plan 16 §6.5). */
public record SetPriorityCommand(String siteId, int buildingId, Workforce.Priority priority) implements Command {}
