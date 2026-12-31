package spacecolony.sim.phases;

import java.util.EnumMap;
import java.util.Map;
import spacecolony.sim.Body;
import spacecolony.sim.BuildCost;
import spacecolony.sim.DeadEnd;
import spacecolony.sim.Event;
import spacecolony.sim.EventKind;
import spacecolony.sim.EventSeverity;
import spacecolony.sim.Resource;
import spacecolony.sim.Site;
import spacecolony.sim.World;

/**
 * Plan 14: lands Earth's emergency supplies, then counts the days each colony has been stuck
 * and says so once per spell. Runs after random events, so the day's shipments and damage count.
 */
public final class RescuePhase {
    private RescuePhase() {}

    public static void run(World w) {
        if (w.aidArrivesTick != World.NO_AID && w.tick >= w.aidArrivesTick) deliverAid(w);
        for (Body b : w.bodies) {
            for (Site s : b.sites) {
                s.stuckDays = DeadEnd.isStuck(w, s) ? s.stuckDays + 1 : 0;
                if (s.stuckDays == DeadEnd.DECLARE_DAYS) declare(w, b, s);
            }
        }
    }

    private static void declare(World w, Body b, Site s) {
        if (DeadEnd.AID_SITE_ID.equals(s.id) && !w.aidUsed) {
            w.aidUsed = true;
            w.aidArrivesTick = w.tick + DeadEnd.AID_DAYS;
        }
        w.emit(new Event(w.tick, EventSeverity.WARNING, EventKind.COLONY_STUCK, DeadEnd.message(w, s), b.id, s.id, null));
    }

    private static void deliverAid(World w) {
        w.aidArrivesTick = World.NO_AID;
        Site s = w.findSite(DeadEnd.AID_SITE_ID);
        if (s == null) return;
        Map<Resource, Double> landed = new EnumMap<>(Resource.class);
        DeadEnd.AID.forEach((r, v) -> {
            double in = s.accept(r, v);
            if (in >= 0.5) landed.put(r, in);
        });
        w.emit(new Event(w.tick, EventSeverity.INFO, EventKind.AID_ARRIVED, "Emergency supplies reached " + s.name + ": "
            + BuildCost.describe(landed) + ". There won't be another shipment.", s.bodyId, s.id, null));
    }
}
