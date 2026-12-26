package spacecolony.sim.commands;

/** Restart a route that stopped itself (Plan 12 §5.4), from where the ship is. */
public record ResumeRouteCommand(String shipId) implements Command {}
