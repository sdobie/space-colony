package spacecolony.world;

import org.junit.jupiter.api.Test;
import spacecolony.sim.BuildingType;
import spacecolony.sim.Placement;
import spacecolony.sim.Site;
import spacecolony.sim.World;
import static org.junit.jupiter.api.Assertions.*;

class ColonyMapTest {
    private static final String HUB = "site-earth-hub";

    private static final String[] BODIES = SystemLayout.BODIES.stream().map(SystemLayout.BodySpec::id).toArray(String[]::new);

    /** Saved games keep only where a building stands, so Earth's land must never change. */
    @Test void earthIsAsItWasBeforePlan18() {
        long h = 7;
        for (long s = 0; s < 50; s++) {
            ColonyMap m = ColonyMap.of(s, HUB, "earth");
            for (int x = 0; x < 56; x++) for (int z = 0; z < 56; z++) h = h * 31 + m.height(x, z) * 4 + (m.water(x, z) ? 2 : 0) + (m.ore(x, z) ? 1 : 0);
        }
        assertEquals(3347872658994512570L, h);
    }

    @Test void everyWorldHasItsOwnLand_andALevelClearing() {
        assertEquals(Terrain.values().length, java.util.Arrays.stream(BODIES).map(Terrain::of).distinct().count());
        for (long seed = 0; seed < 20; seed++) for (String body : BODIES) {
            ColonyMap m = ColonyMap.of(seed, "c", body);
            for (int x = ColonyMap.CLEAR_X0; x <= ColonyMap.CLEAR_X1; x++) for (int z = ColonyMap.CLEAR_Z0; z <= ColonyMap.CLEAR_Z1; z++)
                assertTrue(m.firm(x, z) && m.height(x, z) == ColonyMap.PLAIN && !m.ore(x, z), body + " " + x + "," + z);
            int lava = 0, gone = 0;
            for (int x = 0; x < ColonyMap.SIZE; x++) for (int z = 0; z < ColonyMap.SIZE; z++) {
                if (m.lava(x, z)) lava++;
                if (m.gone(x, z)) gone++;
                if (m.ore(x, z)) assertTrue(m.firm(x, z), "ore can be dug on " + body);
                if (m.firm(x, z)) assertTrue(m.height(x, z) >= 1, body);
            }
            assertEquals(m.terrain().floating(), gone > 0, body);
            assertEquals(m.terrain() == Terrain.LAVA || m.terrain() == Terrain.VOLCANO, lava > 0, body);
        }
    }

    @Test void nothingCanBeBuiltOnLavaOrPastTheEdge() {
        assertTrue(refusal("venus", true).contains("molten"));
        assertTrue(refusal("belt-a", false).contains("nothing there"));
        assertEquals("gas vent", ColonyMap.of(3, "c", "jovian").seam());
        assertEquals("A mine needs a gas vent within 3 tiles", Placement.whyNot(ColonyMap.of(3, "c", "jovian"), java.util.List.of(), BuildingType.MINE, 30, 30, 0));
    }

    /** What the player is told about a habitat all on lava, or all in space. */
    private static String refusal(String body, boolean lava) {
        for (long seed = 0; seed < 50; seed++) {
            ColonyMap m = ColonyMap.of(seed, "c", body);
            for (int x = 0; x < ColonyMap.SIZE - 3; x++) for (int z = 0; z < ColonyMap.SIZE - 3; z++) if (lava ? m.lava(x, z) : m.gone(x, z))
                return Placement.whyNot(m, java.util.List.of(), BuildingType.HABITAT, x, z, 0);
        }
        return "none found";
    }

    @Test void sameSeedSiteAndBody_sameLand_andOthersDiffer() {
        ColonyMap a = ColonyMap.of(5, HUB, "earth");
        // Push the first out of the cache so the second is generated afresh.
        for (int i = 0; i < 40; i++) ColonyMap.of(1000 + i, HUB, "earth");
        ColonyMap b = ColonyMap.of(5, HUB, "earth");
        assertNotSame(a, b);
        assertEquals(0, differences(a, b));
        assertTrue(differences(a, ColonyMap.of(6, HUB, "earth")) > 50);
        assertTrue(differences(a, ColonyMap.of(5, "other", "earth")) > 50);
    }

    private static int differences(ColonyMap a, ColonyMap b) {
        int n = 0;
        for (int x = 0; x < ColonyMap.SIZE; x++) for (int z = 0; z < ColonyMap.SIZE; z++)
            if (a.height(x, z) != b.height(x, z) || a.water(x, z) != b.water(x, z) || a.ore(x, z) != b.ore(x, z)) n++;
        return n;
    }

    @Test void everyMapHasRoomForOneOfEachBuilding_andForManyMines() {
        for (long seed = 0; seed < 300; seed++) {
            String body = BODIES[(int) (seed % BODIES.length)];
            World w = new World(seed);
            Site s = new Site("s" + seed, "S", body, 0, 0, 100);
            for (BuildingType t : BuildingType.values()) if (t != BuildingType.WATER_PUMP || s.bodyId.equals("earth")) assertNotNull(Placement.place(w, s, t), t + " on " + body + " at seed " + seed);
            for (int i = 0; i < 4; i++) assertNotNull(Placement.place(w, s, BuildingType.MINE), "mine " + i + " on " + body + " at seed " + seed);
        }
    }

    @Test void earthHasARiver_andOtherWorldsHaveNoWater() {
        for (long seed = 0; seed < 20; seed++) {
            assertTrue(ColonyMap.of(seed, HUB, "earth").living());
            assertTrue(wet(ColonyMap.of(seed, HUB, "earth")) > 150);
            for (String body : new String[] {"mars", "belt-a", "europa", "jovian"}) {
                assertFalse(ColonyMap.of(seed, "c", body).living());
                assertEquals(0, wet(ColonyMap.of(seed, "c", body)));
            }
        }
    }

    private static int wet(ColonyMap m) {
        int n = 0;
        for (int x = 0; x < ColonyMap.SIZE; x++) for (int z = 0; z < ColonyMap.SIZE; z++) if (m.water(x, z)) n++;
        return n;
    }
}
