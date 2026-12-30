package spacecolony.sim;

/** The 9 per-tick phases of {@link Simulator#advance}, in execution order. */
public enum SimPhase { COMMANDS, TICK, ARRIVALS, PRODUCTION, DEPARTURES, EVENTS, RESCUE, RESEARCH, GOALS }
