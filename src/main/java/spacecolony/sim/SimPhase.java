package spacecolony.sim;

/** The 10 per-tick phases of {@link Simulator#advance}, in execution order. */
public enum SimPhase { COMMANDS, TICK, ARRIVALS, PRODUCTION, DEPARTURES, EVENTS, RESCUE, RESEARCH, ROAD, GOALS }
