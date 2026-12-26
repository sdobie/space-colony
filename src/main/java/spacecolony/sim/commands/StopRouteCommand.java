package spacecolony.sim.commands;

/**
 * Take a ship off its route (Plan 12 §5.3). A loading ship idles where it is with its load
 * handed back; one in transit or unloading finishes the leg it is on, then idles.
 */
public record StopRouteCommand(String shipId) implements Command {}
