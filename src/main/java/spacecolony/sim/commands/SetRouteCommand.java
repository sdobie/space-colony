package spacecolony.sim.commands;

import java.util.Map;
import spacecolony.sim.Resource;
import spacecolony.sim.Route;

/**
 * Put a docked, idle hauler or tanker on a standing route between the colony it is at (home)
 * and {@code awaySiteId} (Plan 12 §5.3). It starts loading {@code outbound} at once.
 */
public record SetRouteCommand(String shipId, String awaySiteId,
                              Map<Resource, Double> outbound, Map<Resource, Double> inbound,
                              Route.LeaveRule leave) implements Command {}
