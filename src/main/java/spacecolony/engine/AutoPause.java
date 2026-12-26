package spacecolony.engine;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import spacecolony.sim.Event;

/**
 * Which event kinds stop the clock, and why it last stopped (Plan 12 §4.3). Lives outside the
 * sim: pausing never changes the world, so replays and saves don't depend on it.
 */
public final class AutoPause {
    private final EnumSet<AutoPauseGroup> groups = EnumSet.noneOf(AutoPauseGroup.class);
    private String reason;

    public Set<AutoPauseGroup> groups() { return groups.clone(); }

    public void setGroups(Set<AutoPauseGroup> g) {
        groups.clear();
        groups.addAll(g);
    }

    /** The message of the event that last paused the game, or null once the player picks a speed. */
    public String reason() { return reason; }

    void clearReason() { reason = null; }

    /** The first of {@code fresh} (oldest first) whose kind is in a chosen group, or null. */
    public Event trigger(List<Event> fresh) {
        for (Event e : fresh)
            for (AutoPauseGroup g : groups)
                if (g.covers(e.kind())) return e;
        return null;
    }

    void pausedBy(Event e) { reason = e.message(); }
}
