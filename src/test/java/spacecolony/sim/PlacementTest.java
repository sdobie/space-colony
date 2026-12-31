package spacecolony.sim;

import java.util.List;
import org.junit.jupiter.api.Test;
import spacecolony.sim.commands.BuildBuildingCommand;
import spacecolony.world.ColonyMap;
import static org.junit.jupiter.api.Assertions.*;

public class PlacementTest {
    private static final String HUB = "site-earth-hub";
    private final World w = new World(7);
    private final Site s = new Site(HUB, "Earth Hub", "earth", 0, 0, 200);
    private final ColonyMap land = Placement.land(w, s);

    private String why(BuildingType t, int x, int z, int turn) { return Placement.whyNot(w, s, t, x, z, turn); }

    private Building stand(BuildingType t, int x, int z, int turn) {
        Building b = new Building(t, 1);
        b.put(new Placement.Spot(x, z, turn));
        return s.addBuilding(b);
    }

    @Test void clearGroundIsFine_andTakenGroundSaysByWhat() {
        assertNull(why(BuildingType.HABITAT, 16, 20, 0));
        stand(BuildingType.FARM, 17, 21, 0);
        assertEquals("A farm is in the way", why(BuildingType.HABITAT, 16, 20, 0));
        assertEquals("A farm is in the way", why(BuildingType.HABITAT, 20, 24, 0));
        assertNull(why(BuildingType.HABITAT, 21, 21, 0), "touching is allowed");
        assertEquals("The depot is in the way", why(BuildingType.HABITAT, 25, 25, 0));
    }

    @Test void buildingsWithNoPositionTakeNoLand() {
        s.addBuilding(new Building(BuildingType.FARM, 1));
        assertNull(why(BuildingType.HABITAT, 16, 20, 0));
    }

    @Test void edgesWaterAndSlopes() {
        assertEquals("That's off the map", why(BuildingType.HABITAT, -1, 20, 0));
        assertEquals("That's off the map", why(BuildingType.HABITAT, ColonyMap.SIZE - 2, 20, 0));
        int[] wet = null, step = null;
        for (int x = 0; x < ColonyMap.SIZE - 3; x++) for (int z = 0; z < ColonyMap.SIZE - 3; z++) {
            if (land.water(x, z)) wet = new int[] {x, z};
            else if (!land.water(x + 1, z) && land.height(x, z) != land.height(x + 1, z) && z < 14) step = new int[] {x, z};
        }
        assertEquals("Too wet to build on", why(BuildingType.HABITAT, wet[0], wet[1], 0));
        assertEquals("The ground isn't level", why(BuildingType.HABITAT, step[0], step[1], 0));
    }

    @Test void minesNeedOreNearby() {
        assertEquals("A mine needs ore within 3 tiles", why(BuildingType.MINE, 30, 32, 0));
        Placement.Spot p = Placement.bestSpot(w, s, BuildingType.MINE);
        assertTrue(land.oreWithin(p.x(), p.z(), 3, 3, 3));
        assertNull(why(BuildingType.MINE, p.x(), p.z(), p.turn()));
    }

    @Test void turningSwapsWidthAndDepth() {
        assertEquals(new Footprint(4, 3), Footprint.of(BuildingType.FACTORY, 2));
        assertEquals(new Footprint(3, 4), Footprint.of(BuildingType.FACTORY, 1));
        stand(BuildingType.HABITAT, 20, 20, 0);
        assertEquals("A habitat is in the way", why(BuildingType.FACTORY, 17, 20, 0));
        assertNull(why(BuildingType.FACTORY, 17, 20, 1));
    }

    @Test void bestSpotIsLegalForAsLongAsThereIsRoom() {
        int n = 0;
        while (true) {
            Placement.Spot p = Placement.bestSpot(w, s, BuildingType.SPACEPORT);
            if (p == null) break;
            assertNull(why(BuildingType.SPACEPORT, p.x(), p.z(), p.turn()));
            stand(BuildingType.SPACEPORT, p.x(), p.z(), p.turn());
            n++;
        }
        assertTrue(n >= 8, "only " + n);
        for (int turn = 0; turn < 4; turn++) for (int x = 0; x < ColonyMap.SIZE; x++) for (int z = 0; z < ColonyMap.SIZE; z++)
            assertNotNull(why(BuildingType.SPACEPORT, x, z, turn));
    }

    @Test void newGamesStandOnLegalLand() {
        for (long seed = 0; seed < 30; seed++) {
            World g = Worlds.established(seed);
            assertLegal(g, g.findSite(HUB));
        }
    }

    /** Every building placed, and each one legal among the others. */
    public static void assertLegal(World w, Site s) {
        for (Building b : s.buildings) {
            assertTrue(b.isPlaced(), b.type + " has no place");
            List<Building> others = s.buildings.stream().filter(o -> o != b).toList();
            assertNull(Placement.whyNot(Placement.land(w, s), others, b.type, b.x, b.z, b.turn), b.type.name());
        }
    }

    @Test void placeAllKeepsWhatIsPlaced_andFitsAnOldFullColony() {
        for (long seed = 0; seed < 40; seed++) {
            World g = new World(seed);
            Site old = new Site("s", "S", seed % 2 == 0 ? "earth" : "belt-a", 0, 0, 100);
            for (int i = 0; i < 10; i++) old.addBuilding(new Building(seed % 3 == 0 ? BuildingType.MINE : BuildingType.values()[i], 1));
            Placement.placeAll(g, old);
            for (Building b : old.buildings) {
                assertTrue(b.isPlaced());
                Footprint f = Footprint.of(b.type, b.turn);
                for (Building o : old.buildings) assertTrue(o == b || !Placement.overlaps(o, b.x, b.z, f.w(), f.d()));
            }
            int x = old.buildings.get(3).x;
            Placement.placeAll(g, old);
            assertEquals(x, old.buildings.get(3).x);
        }
    }

    @Test void commandsAreHeldToTheSameRules() {
        World g = Worlds.established(3);
        Site hub = g.findSite(HUB);
        Simulator sim = new Simulator();
        Building farm = hub.buildings.get(1);
        sim.enqueue(new BuildBuildingCommand(HUB, BuildingType.HABITAT, farm.x, farm.z, 0));
        sim.advance(g);
        assertEquals(5, hub.buildings.size());
        assertTrue(g.recentEvents.stream().anyMatch(e -> e.message().contains("A farm is in the way")));
        assertEquals(100.0, hub.stockpile.get(Resource.METAL), 5.0, "nothing paid");

        Placement.Spot p = Placement.bestSpot(g, hub, BuildingType.RESEARCH_LAB);
        sim.enqueue(new BuildBuildingCommand(HUB, BuildingType.RESEARCH_LAB, p.x(), p.z(), p.turn()));
        sim.enqueue(new BuildBuildingCommand(HUB, BuildingType.FARM));
        sim.advance(g);
        assertEquals(7, hub.buildings.size());
        assertEquals(p.x(), hub.buildings.get(5).x);
        assertEquals(p.turn(), hub.buildings.get(5).turn);
        assertLegal(g, hub);
    }

    @Test void aPumpStandsWithItsFeetInTheRiver() {
        Placement.Spot p = Placement.bestSpot(w, s, BuildingType.WATER_PUMP);
        assertNull(why(BuildingType.WATER_PUMP, p.x(), p.z(), p.turn()));
        assertEquals("A pump needs its front in water", why(BuildingType.WATER_PUMP, 16, 20, 0));
        assertEquals("There's no open water here to pump", Placement.whyNot(ColonyMap.of(7, "m", "mars"),
            List.of(), BuildingType.WATER_PUMP, 16, 20, 0));
    }

    @Test void everyStartHasRoomForTheWholeRoadToSpace() {
        for (long seed = 0; seed < 200; seed++) {
            World a = spacecolony.world.WorldGenerator.generate(seed);
            Site hub = a.findSite(HUB);
            for (BuildingType t : new BuildingType[] {BuildingType.WATER_PUMP, BuildingType.WATER_PUMP, BuildingType.WATER_PUMP,
                BuildingType.FARM, BuildingType.FARM, BuildingType.FARM, BuildingType.FARM, BuildingType.FARM,
                BuildingType.POWER_PLANT, BuildingType.POWER_PLANT, BuildingType.POWER_PLANT, BuildingType.HABITAT, BuildingType.HABITAT,
                BuildingType.MINE, BuildingType.MINE, BuildingType.FURNACE, BuildingType.REFINERY, BuildingType.RESEARCH_LAB,
                BuildingType.FACTORY, BuildingType.FACTORY, BuildingType.FUEL_PLANT, BuildingType.SPACEPORT})
                assertNotNull(Placement.place(a, hub, t), t + " at seed " + seed);
            assertLegal(a, hub);
        }
    }

    @Test void goodGroundPays() {
        int[] near = null, far = null;
        for (int x = 0; x < ColonyMap.SIZE - 4; x++) for (int z = 0; z < ColonyMap.SIZE - 4; z++) {
            if (why(BuildingType.FARM, x, z, 0) != null) continue;
            if (Placement.groundFactor(land, BuildingType.FARM, x, z, 0) > 1) near = new int[] {x, z}; else far = new int[] {x, z};
        }
        assertEquals("By the water: +25% food", Placement.groundWords(land, BuildingType.FARM, near[0], near[1], 0));
        assertEquals("Farms near water grow more", Placement.groundWords(land, BuildingType.FARM, far[0], far[1], 0));
        Placement.Spot p = Placement.bestSpot(w, s, BuildingType.MINE);
        assertTrue(Placement.groundWords(land, BuildingType.MINE, p.x(), p.z(), p.turn()).contains("ore tiles in reach"));
        assertNull(Placement.groundWords(land, BuildingType.HABITAT, 16, 20, 0));
    }
}
