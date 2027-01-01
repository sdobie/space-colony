package spacecolony.save;

import org.junit.jupiter.api.Test;
import spacecolony.sim.Building;
import spacecolony.sim.BuildingType;
import spacecolony.sim.Placement;
import spacecolony.sim.Site;
import spacecolony.sim.World;
import spacecolony.sim.Worlds;
import spacecolony.world.ColonyMap;
import static org.junit.jupiter.api.Assertions.*;

/** Plan 18 gave other worlds new land under colonies already saved. */
class ChangedLandTest {
    private final World w = Worlds.established(4);

    private Site colony(String body) {
        Site s = new Site("far", "Far", body, 0, 0, 100);
        w.findBody(body).sites.add(s);
        for (BuildingType t : new BuildingType[] {BuildingType.HABITAT, BuildingType.MINE, BuildingType.FARM}) assertNotNull(Placement.place(w, s, t));
        return s;
    }

    @Test void aBuildingLeftInLavaOrSpaceIsMoved_andTheRestStay() throws Exception {
        for (String body : new String[] {"venus", "belt-b", "jovian", "io"}) {
            Site s = colony(body);
            ColonyMap land = Placement.land(w, s);
            Building lost = s.buildings.get(0), kept = s.buildings.get(2);
            search:
            for (int x = 0; x < ColonyMap.SIZE - 4; x++) for (int z = 0; z < ColonyMap.SIZE - 4; z++) if (!land.firm(x, z)) { lost.x = x; lost.z = z; break search; }
            assertFalse(Placement.holds(land, lost));
            Site back = SaveFile.fromJson(SaveFile.toJson(w)).findSite("far");
            Building moved = back.buildings.get(0);
            assertEquals(lost.id, moved.id);
            assertTrue(Placement.holds(land, moved), body);
            assertEquals(kept.x, back.buildings.get(2).x);
            assertEquals(kept.z, back.buildings.get(2).z);
            w.findBody(body).sites.remove(s);
        }
    }

    @Test void colonyOnGoodGroundLoadsUnchanged() throws Exception {
        for (String body : new String[] {"mars", "europa", "mercury"}) {
            Site s = colony(body);
            String json = SaveFile.toJson(w);
            assertEquals(json, SaveFile.toJson(SaveFile.fromJson(json)));
            w.findBody(body).sites.remove(s);
        }
    }
}
