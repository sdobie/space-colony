package spacecolony.sim.phases;

import java.util.EnumMap;
import java.util.Map;
import spacecolony.sim.BuildCost;
import spacecolony.sim.Event;
import spacecolony.sim.EventKind;
import spacecolony.sim.EventSeverity;
import spacecolony.sim.Resource;
import spacecolony.sim.Road;
import spacecolony.sim.Site;
import spacecolony.sim.World;

/** Counts steady days and turns the page when a chapter of the road to space is done (Plan 16 §6.2). */
public final class RoadPhase {
    private RoadPhase() {}

    public static void run(World w) {
        Site hub = w.findSite(Road.HUB);
        if (hub == null || Road.spaceOpen(w)) return;
        if (w.chapter == Road.Chapter.STANDING) w.steadyDays = Road.standing(hub) ? w.steadyDays + 1 : 0;
        if (Road.chapterDone(w)) finish(w, hub);
    }

    /** Ends the current chapter: Earth sends its supplies and the next one starts. */
    static void finish(World w, Site hub) {
        Road.Chapter done = w.chapter;
        Map<Resource, Double> landed = new EnumMap<>(Resource.class);
        Road.reward(done).forEach((r, v) -> {
            double in = hub.accept(r, v);
            if (in >= .5) landed.put(r, in);
        });
        w.chapter = Road.Chapter.values()[done.ordinal() + 1];
        String sent = landed.isEmpty() ? "" : " Earth sends " + BuildCost.describe(landed) + ".";
        w.emit(new Event(w.tick, EventSeverity.INFO, EventKind.CHAPTER_COMPLETED,
            (Road.spaceOpen(w) ? "Space is open: you can build ships and settle other worlds."
                : "Chapter " + (done.ordinal() + 1) + " done: " + done.title() + ". Next, " + w.chapter.title() + ".") + sent,
            hub.bodyId, hub.id, null));
    }
}
