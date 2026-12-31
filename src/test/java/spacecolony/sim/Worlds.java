package spacecolony.sim;

import spacecolony.world.WorldGenerator;

/** Ready-made worlds for tests. */
public final class Worlds {
    private Worlds() {}

    /**
     * A game with the road to space behind it: Earth Hub with 100 people, one of each basic
     * building, a finished spaceport, room for 200 and fuel, as every game began before Plan 16.
     */
    public static World established(long seed) {
        World w = WorldGenerator.generate(seed);
        w.chapter = Road.Chapter.OPEN;
        w.goals.achieved.add("first-launch");
        for (String id : java.util.List.of("metalworking", "manufacturing", "fuel-chemistry", "rocketry", "orbital-launch"))
            w.tech.researched.add(id);
        Body earth = w.findBody("earth");
        Site old = earth.sites.removeFirst();
        Site hub = new Site(old.id, old.name, old.bodyId, old.lat, old.lon, 200);
        hub.population = 100;
        for (BuildingType t : new BuildingType[] {BuildingType.HABITAT, BuildingType.FARM, BuildingType.MINE,
                BuildingType.POWER_PLANT, BuildingType.SPACEPORT})
            hub.addBuilding(new Building(t, t == BuildingType.SPACEPORT ? Construction.SPACEPORT_READY : 1));
        for (Building b : hub.buildings) if (b.type == BuildingType.MINE || b.type == BuildingType.FARM) onOrdinaryGround(w, hub, b);
        Placement.placeAll(w, hub);
        hub.stockpile.put(Resource.FOOD, 200.0);
        hub.stockpile.put(Resource.WATER, 200.0);
        hub.stockpile.put(Resource.METAL, 100.0);
        hub.stockpile.put(Resource.COMPONENTS, 50.0);
        hub.stockpile.put(Resource.HYDROGEN, 400.0);
        hub.stockpile.put(Resource.BIOMASS, 100.0);
        earth.sites.add(hub);
        return w;
    }

    /** Stands {@code b} where the land neither helps nor hurts it, so tests can count on the catalog's rates. */
    static void onOrdinaryGround(World w, Site s, Building b) {
        var land = Placement.land(w, s);
        for (int z = 10; z < 40; z++) for (int x = 0; x < 50; x++) for (int turn = 0; turn < 2; turn++) {
            if (Placement.whyNot(land, s.buildings, b.type, x, z, turn) != null) continue;
            if (Math.abs(Placement.groundFactor(land, b.type, x, z, turn) - 1) > 1e-9) continue;
            b.put(new Placement.Spot(x, z, turn));
            return;
        }
        throw new IllegalStateException("no ordinary ground for a " + b.type + " with seed " + w.seed);
    }
}
