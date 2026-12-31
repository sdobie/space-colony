package spacecolony.ui.colony;

import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import spacecolony.sim.Building;
import spacecolony.sim.BuildingType;
import spacecolony.sim.EventKind;
import spacecolony.sim.Placement;
import spacecolony.sim.Resource;
import spacecolony.sim.Simulator;
import spacecolony.sim.Site;
import spacecolony.sim.World;
import spacecolony.sim.commands.BuildBuildingCommand;
import spacecolony.voxel.Mesh;
import spacecolony.sim.Worlds;
import static org.junit.jupiter.api.Assertions.*;

class ColonySceneTest {
    private World w;
    private Site hub;
    private final ColonyScene scene = new ColonyScene();

    @BeforeEach void setUp() {
        w = Worlds.established(4);
        w.randomEventsEnabled = false;
        hub = w.findSite("site-earth-hub");
        look();
    }

    /** Shows the scene the colony as it is, and lets it settle. */
    private void look() {
        scene.show(ColonySnapshot.of(w, hub, List.of()));
        scene.advance(0);
    }

    private int stillFaces() { return scene.still().stream().mapToInt(Mesh::faces).sum(); }

    @Test void standsStillUntilSomethingChanges() {
        assertFalse(scene.advance(1));
        look();
        assertFalse(scene.advance(1));
    }

    @Test void aNewBuildingRisesDayByDay_andLosesItsScaffoldWhenDone() {
        Simulator sim = new Simulator();
        sim.enqueue(new BuildBuildingCommand(hub.id, BuildingType.RESEARCH_LAB));
        sim.advance(w);
        look();
        Building lab = hub.buildings.get(5);
        int start = scene.layers(lab.id), full = BuildingModels.of(BuildingType.RESEARCH_LAB, 1).top();
        assertTrue(start < full / 3, "starts near the ground: " + start);
        sim.advance(w);
        sim.advance(w);
        look();
        boolean redrawn = false;
        for (int i = 0; i < 100; i++) redrawn |= scene.advance(.05);
        assertTrue(redrawn);
        int half = scene.layers(lab.id);
        assertTrue(half > start && half < full, start + " " + half + " " + full);
        int crane = scene.moving(0).faces();
        while (lab.level == 0) sim.advance(w);
        look();
        for (int i = 0; i < 200; i++) scene.advance(.05);
        assertEquals(full, scene.layers(lab.id));
        assertTrue(scene.moving(0).faces() < crane, "the crane has gone");
    }

    @Test void damageShows_andRepairClearsIt() {
        int before = stillFaces();
        Building farm = hub.buildings.get(1);
        farm.damage(EventKind.METEOR_STRIKE, 1);
        scene.show(ColonySnapshot.of(w, hub, List.of()));
        assertTrue(scene.advance(0));
        assertNotEquals(before, stillFaces());
        farm.repair();
        look();
        assertEquals(before, stillFaces());
    }

    @Test void anUpgradeAddsScaffold_thenTheNextLevel() {
        int before = stillFaces();
        Building home = hub.buildings.get(0);
        home.daysLeft = 3;
        look();
        int building = stillFaces();
        assertTrue(building > before);
        home.daysLeft = 0;
        home.level = 2;
        look();
        assertEquals(BuildingModels.of(BuildingType.HABITAT, 2).top(), scene.layers(home.id));
    }

    @Test void demolishingClearsTheLand() {
        int before = stillFaces();
        Building mine = hub.buildings.remove(2);
        scene.show(ColonySnapshot.of(w, hub, List.of()));
        assertTrue(scene.advance(0));
        assertTrue(stillFaces() < before);
        assertNull(Placement.whyNot(w, hub, mine.type, mine.x, mine.z, mine.turn));
    }

    @Test void pathsReachEveryDoor_andGoRoundBuildings() {
        for (BuildingType t : BuildingType.values()) Placement.place(w, hub, t);
        look();
        for (Building b : hub.buildings) {
            int[] d = ColonyScene.door(b.type, b.x, b.z, b.turn);
            assertTrue(scene.isPath(d[0], d[1]), b.type + "'s door");
            assertFalse(scene.isPath(b.x, b.z));
        }
    }

    @Test void idleMinesStopTurning() {
        Building mine = hub.buildings.get(2);
        int working = scene.moving(0).faces();
        mine.offlineDays = 1;
        look();
        assertTrue(scene.moving(0).faces() < working);
    }

    @Test void theSnapshotSharesNothingThatChanges() {
        Placement.Spot spot = Placement.bestSpot(w, hub, BuildingType.FARM);
        ColonySnapshot s = ColonySnapshot.of(w, hub, List.of(new BuildBuildingCommand(hub.id, BuildingType.FARM, spot.x(), spot.z(), spot.turn()),
            new BuildBuildingCommand("elsewhere", BuildingType.FARM, 16, 30, 0)));
        Building farm = hub.buildings.get(1);
        int x = farm.x;
        farm.x = 0;
        farm.level = 4;
        hub.population = 7;
        hub.buildings.clear();
        hub.stockpile.put(Resource.METAL, 0.0);
        assertEquals(5, s.buildings().size());
        assertEquals(x, s.find(farm.id).x());
        assertEquals(1, s.find(farm.id).level());
        assertEquals(100, s.population());
        assertEquals(1, s.planned().size());
        assertThrows(UnsupportedOperationException.class, () -> s.buildings().clear());
        assertEquals("A farm is in the way", s.whyNot(BuildingType.HABITAT, spot.x(), spot.z(), 0), "ordered buildings count as standing");
    }

    @Test void buildingsWithNoPositionAreLeftOut() {
        hub.addBuilding(new Building(BuildingType.FARM, 1));
        assertEquals(5, ColonySnapshot.of(w, hub, List.of()).buildings().size());
    }

    @Test void theFirstRocketStandsOnThePad_andFliesOnce() {
        Building port = hub.buildings.get(4);
        w.chapter = spacecolony.sim.Road.Chapter.REACHING;
        assertEquals(1.0, ColonySnapshot.of(w, hub, List.of()).find(port.id).rocket());
        look();
        int waiting = scene.moving(0).faces();
        assertNull(scene.firstFlight());
        w.chapter = spacecolony.sim.Road.Chapter.OPEN;
        w.goals.bump(spacecolony.sim.GoalState.LAUNCHES);
        look();
        assertNotNull(scene.firstFlight());
        for (int i = 0; i < 50; i++) scene.advance(.1);
        assertTrue(scene.moving(0).faces() > waiting, "flame and smoke");
        double high = scene.flightHeight();
        assertTrue(high > 1);
        for (int i = 0; i < 120; i++) scene.advance(.1);
        assertNull(scene.firstFlight());
        look();
        assertNull(scene.firstFlight(), "once");
    }
}
