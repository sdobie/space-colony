package spacecolony.sim.phases;

import spacecolony.sim.Body;
import spacecolony.sim.Event;
import spacecolony.sim.EventKind;
import spacecolony.sim.EventSeverity;
import spacecolony.sim.GoalState;
import spacecolony.sim.Site;
import spacecolony.sim.Tech;
import spacecolony.sim.TechCatalog;
import spacecolony.sim.Workforce;
import spacecolony.sim.World;

public final class ResearchPhase {
    private ResearchPhase() {}

    public static void run(World w) {
        if (w.tech.activeId == null) return;
        Tech t = TechCatalog.get(w.tech.activeId);
        if (t == null) { w.tech.activeId = null; return; }
        w.tech.accumulatedPoints += pointsPerTick(w);
        if (w.tech.accumulatedPoints >= t.researchCost()) {
            w.tech.researched.add(t.id());
            w.goals.bump(GoalState.TECHS);
            w.tech.activeId = null;
            w.tech.accumulatedPoints = 0.0;
            w.emit(new Event(w.tick, EventSeverity.INFO, EventKind.RESEARCH_COMPLETED,
                "Researched " + t.name(), null, null, null));
        }
    }

    /** Research points all labs and their crews produce per tick. The tech modal shows the same number. */
    public static double pointsPerTick(World w) {
        double points = 0;
        for (Body b : w.bodies) for (Site s : b.sites) points += Workforce.researchPerDay(w.tech, s.population, s.buildings);
        return points;
    }
}
