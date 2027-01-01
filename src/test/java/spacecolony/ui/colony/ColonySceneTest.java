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

    private int facesWithNobodyAbout() {
        int people = hub.population;
        hub.population = 0;
        look();
        int faces = scene.moving(0).faces();
        hub.population = people;
        look();
        return faces;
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
        int crane = facesWithNobodyAbout();
        while (lab.level == 0) sim.advance(w);
        look();
        for (int i = 0; i < 200; i++) scene.advance(.05);
        assertEquals(full, scene.layers(lab.id));
        assertTrue(facesWithNobodyAbout() < crane, "the crane has gone");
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

    // ---- Plan 17: the living town ----

    private void settle(double seconds) { for (double t = 0; t < seconds; t += .1) scene.advance(.1); }

    @Test void goodsPileUpAndRunDown() {
        hub.stockpile.replaceAll((r, n) -> 0.0);
        look();
        for (int i = 0; i <= 8; i++) assertEquals(0, scene.stores().pieces(i));
        hub.stockpile.put(Resource.ORE, 10.0);
        hub.stockpile.put(Resource.COMPONENTS, 100.0);
        look();
        int few = scene.stores().pieces(0);
        assertTrue(few > 0, "ten of something shows");
        assertEquals(2, scene.stores().pieces(8), "containers");
        hub.stockpile.put(Resource.ORE, 400.0);
        look();
        int more = scene.stores().pieces(0);
        assertTrue(more > few);
        hub.stockpile.put(Resource.ORE, 5000.0);
        look();
        assertEquals(32, scene.stores().pieces(0), "a bay holds only so much");
        hub.stockpile.put(Resource.ORE, 100.0);
        look();
        assertTrue(scene.stores().pieces(0) < more);
    }

    private static final int N = spacecolony.world.ColonyMap.SIZE;

    @Test void unhappyPeopleAreFewer_andNobodyWalksWhereNobodyLives() {
        assertTrue(Townsfolk.wanted(100, .2) < Townsfolk.wanted(100, 1));
        assertTrue(Townsfolk.wanted(1, 0) > 0);
        assertEquals(0, Townsfolk.wanted(0, 1));
        assertEquals(Townsfolk.wanted(100, 1), scene.people().count());
        hub.population = 0;
        look();
        assertEquals(0, scene.people().count());
    }

    @Test void peopleWalkOnPathsOnly_pastTheGoodsWhenTheyCan() {
        Building home = hub.buildings.get(0), mine = hub.buildings.get(2);
        int[] a = ColonyScene.door(home.type, home.x, home.z, home.turn), b = ColonyScene.door(mine.type, mine.x, mine.z, mine.turn);
        int[] way = scene.people().route(a, b);
        assertEquals(a[0] * N + a[1], way[0]);
        assertEquals(b[0] * N + b[1], way[way.length - 1]);
        for (int i = 0; i < way.length; i++) {
            assertTrue(scene.isPath(way[i] / N, way[i] % N));
            if (i > 0) assertEquals(1, Math.abs(way[i] / N - way[i - 1] / N) + Math.abs(way[i] % N - way[i - 1] % N));
        }
    }

    @Test void peopleKeepWalking_andMostStayInAtNight() {
        settle(60);
        int day = 0, night = 0;
        for (int i = 0; i < 40; i++) { settle(1); day += scene.people().walking(); }
        scene.light(Daylight.ROUND * .78);
        settle(60);
        for (int i = 0; i < 40; i++) { settle(1); night += scene.people().walking(); }
        assertTrue(day > 40, "someone is always about: " + day);
        assertTrue(night < day * .7, night + " by night, " + day + " by day");
    }

    @Test void demolishingAroundWalkersIsSafe() {
        settle(20);
        while (!hub.buildings.isEmpty()) {
            hub.buildings.removeLast();
            look();
            settle(3);
            assertTrue(scene.moving(0).faces() > 0);
        }
    }

    @Test void nightFallsAndDayComesBack() {
        assertEquals(0, Daylight.night(0));
        assertEquals(1, Daylight.night(Daylight.ROUND * .8));
        assertEquals(0, Daylight.night(Daylight.ROUND * 1.2));
        double last = 0;
        for (double t = 0; t < 2 * Daylight.ROUND; t += .1) {
            double n = Daylight.night(t);
            assertTrue(Math.abs(n - last) < .03, "no jumps at " + t);
            last = n;
        }
    }

    @Test void aShortageOfPowerDarkensTheWindows() {
        assertEquals(1, scene.light(0).power(), 1e-6);
        hub.lastDay = new spacecolony.sim.economy.DayReport();
        hub.lastDay.powerFactor = .5;
        look();
        settle(8);
        assertTrue(scene.light(0).power() < .5);
        hub.lastDay.powerFactor = 0;
        look();
        settle(8);
        assertEquals(0, scene.light(0).power(), .01);
    }

    @Test void dustHangsInTheAirUntilItSettles() {
        hub.dustDays = 5;
        hub.dustFactor = .5;
        look();
        settle(8);
        assertTrue(scene.light(0).haze() > .5);
        hub.dustDays = 0;
        look();
        settle(8);
        assertEquals(0, scene.light(0).haze(), .01);
    }

    @Test void aFlareColoursTheSkyAndSparksThePanels() {
        int before = scene.light(0).skyTop();
        Building plant = hub.buildings.stream().filter(b -> b.type == BuildingType.POWER_PLANT).findFirst().orElseThrow();
        plant.offlineDays = 3;
        look();
        assertNotEquals(before, scene.light(0).skyTop());
        assertTrue(ColonySnapshot.of(w, hub, List.of()).find(plant.id).offline());
    }

    /** Strikes the farm the way the game does. */
    private Building strike() {
        Building farm = hub.buildings.get(1);
        farm.damage(EventKind.METEOR_STRIKE, w.tick);
        w.emit(new spacecolony.sim.Event(w.tick, spacecolony.sim.EventSeverity.WARNING, EventKind.METEOR_STRIKE, "Minor", hub.bodyId, hub.id, null));
        return farm;
    }

    @Test void aMeteorFallsEvenWhilePaused_andWrecksOnlyWhenItLands() {
        int before = stillFaces();
        strike();
        scene.show(ColonySnapshot.of(w, hub, List.of()));
        scene.advance(0, .1);
        assertTrue(scene.meteorFalling());
        assertEquals(before, stillFaces(), "still whole");
        assertEquals(0, scene.craters());
        for (int i = 0; i < 30; i++) scene.advance(0, .1);
        assertFalse(scene.meteorFalling());
        assertNotEquals(before, stillFaces());
        assertEquals(1, scene.craters());
        look();
        assertFalse(scene.meteorFalling(), "once");
        hub.buildings.get(1).repair();
        look();
        assertEquals(0, scene.craters(), "filled in with the repair");
        assertEquals(before, stillFaces());
    }

    @Test void anOldStrikeIsAlreadyOverWhenAColonyIsFirstSeen() {
        strike();
        w.tick += 10;
        ColonyScene other = new ColonyScene();
        other.show(ColonySnapshot.of(w, hub, List.of()));
        assertFalse(other.meteorFalling());
        assertEquals(1, other.craters());
    }

    @Test void shipsStandOnThePads_leaveAndLand() {
        w.chapter = spacecolony.sim.Road.Chapter.OPEN;
        Building port = hub.buildings.get(4);
        look();
        var ship = new spacecolony.sim.Ship("s", "Swift", spacecolony.sim.ShipClass.HAULER, hub.id);
        w.ships.add(ship);
        look();
        assertEquals(port.id, scene.flights().berth("s"));
        assertTrue(scene.flights().landing("s"));
        settle(Flights.DESCENT + Flights.SETTLE + 1);
        assertFalse(scene.flights().landing("s"));
        ship.state = spacecolony.sim.ShipState.IN_TRANSIT;
        ship.currentSiteId = null;
        ship.transit = new spacecolony.sim.Transit(hub.id, null, "mars", w.tick, w.tick + 30, java.util.Map.of());
        look();
        assertTrue(scene.flights().leaving("s"));
        assertNull(scene.firstFlight(), "the camera stays with the player");
        assertEquals(0, scene.flights().berth("s"));
        settle(Flights.SECONDS + 1);
        assertFalse(scene.flights().leaving("s"));
        look();
        assertFalse(scene.flights().leaving("s"), "once");
    }

    @Test void aShipBeingBuiltHasItsOwnPortsPad_andDoesNotLandWhenDone() {
        w.chapter = spacecolony.sim.Road.Chapter.OPEN;
        Building port = hub.buildings.get(4);
        var docked = new spacecolony.sim.Ship("old", "Old", spacecolony.sim.ShipClass.TANKER, hub.id);
        w.ships.add(docked);
        ColonyScene fresh = new ColonyScene();
        fresh.show(ColonySnapshot.of(w, hub, List.of()));
        assertEquals(port.id, fresh.flights().berth("old"));
        assertFalse(fresh.flights().landing("old"), "it was here already");
        var built = new spacecolony.sim.Ship("new", "New", spacecolony.sim.ShipClass.EXPLORER, hub.id);
        built.state = spacecolony.sim.ShipState.BUILDING;
        built.yardBuildingId = port.id;
        built.buildDaysLeft = 3;
        w.ships.add(built);
        fresh.show(ColonySnapshot.of(w, hub, List.of()));
        assertEquals(port.id, fresh.flights().berth("new"));
        assertEquals(0, fresh.flights().berth("old"), "in the hangar");
        built.state = spacecolony.sim.ShipState.IDLE;
        built.yardBuildingId = 0;
        built.buildDaysLeft = 0;
        fresh.show(ColonySnapshot.of(w, hub, List.of()));
        assertEquals(port.id, fresh.flights().berth("new"));
        assertFalse(fresh.flights().landing("new"));
    }

    @Test void fieldsGrowWhileTheFarmWorks_andGoBrownWithoutWater() {
        Building farm = hub.buildings.get(1);
        var seen = java.util.EnumSet.noneOf(BuildingModels.Field.class);
        for (int i = 0; i < 80; i++) { settle(1); seen.add(scene.field(farm.id)); }
        assertEquals(6, seen.size(), "sown, grown and cut: " + seen);
        hub.stockpile.put(Resource.WATER, 0.0);
        hub.buildings.removeIf(b -> b.type == BuildingType.WATER_PUMP || b.type == BuildingType.REFINERY);
        new Simulator().advance(w);
        hub.stockpile.put(Resource.WATER, 0.0);
        new Simulator().advance(w);
        look();
        assertTrue(ColonySnapshot.of(w, hub, List.of()).find(farm.id).dry(), String.valueOf(hub.lastDay.outcome(1)));
        assertEquals(BuildingModels.Field.DRY, scene.field(farm.id));
    }

    @Test void everyWorldDraws_withItsOwnBuildings() {
        var skies = new java.util.HashSet<Integer>();
        for (var spec : spacecolony.world.SystemLayout.BODIES) {
            Site s = new Site("c", "C", spec.id(), 0, 0, 100);
            s.population = 80;
            for (BuildingType t : BuildingType.values()) Placement.place(w, s, t);
            ColonyScene there = new ColonyScene();
            there.show(ColonySnapshot.of(w, s, List.of()));
            there.advance(0);
            skies.add(there.light(0).skyTop());
            assertTrue(there.still().stream().mapToInt(Mesh::faces).sum() > 20_000, spec.id());
            for (double t = 0; t < 80; t += 3.7) assertTrue(there.moving(t).faces() < 20_000, spec.id());
            for (Building b : s.buildings) {
                int[] d = ColonyScene.door(b.type, b.x, b.z, b.turn);
                assertTrue(there.isPath(d[0], d[1]), b.type + "'s door on " + spec.id());
            }
        }
        assertEquals(8, skies.size());
    }

    @Test void nothingGrowsOutdoorsAwayFromEarth() {
        for (Style s : Style.values()) {
            int roof = s.recolour(false).applyAsInt(BuildingModels.SEDUM);
            assertEquals(s == Style.EARTH, roof == BuildingModels.SEDUM, s.name());
            assertEquals(BuildingModels.LEAF, s.recolour(true).applyAsInt(BuildingModels.LEAF), "crops stay green");
            int lamp = BuildingModels.WHITE | spacecolony.voxel.VoxelModel.LAMP;
            assertEquals(spacecolony.voxel.VoxelModel.LAMP, s.recolour(false).applyAsInt(lamp) & ~0xffffff, "windows keep their light");
        }
    }

    @Test void starsShowByDayOnlyWithoutAir() {
        assertTrue(Daylight.at(0, Look.of("io"), 0, false, 1).stars() > 0);
        assertNotNull(Daylight.at(0, Look.of("io"), 0, false, 1).giant());
        assertEquals(0, Daylight.at(0, Look.of("earth"), 0, false, 1).stars());
        assertEquals(0, Daylight.at(0, Look.of("mars"), 0, false, 1).stars());
    }

    @Test void watchingChangesNothingInTheGame() {
        World alone = Worlds.established(9), watched = Worlds.established(9);
        Simulator a = new Simulator(), b = new Simulator();
        ColonyScene view = new ColonyScene();
        for (int i = 0; i < 200; i++) {
            a.advance(alone);
            b.advance(watched);
            view.show(ColonySnapshot.of(watched, watched.findSite("site-earth-hub"), List.of()));
            view.advance(1);
            view.light(i);
            view.moving(i);
        }
        assertEquals(spacecolony.save.SaveFile.toJson(alone), spacecolony.save.SaveFile.toJson(watched));
    }
}
