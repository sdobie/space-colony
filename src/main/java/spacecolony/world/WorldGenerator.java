package spacecolony.world;

import spacecolony.sim.*;

public final class WorldGenerator {
    private WorldGenerator() {}

    /** The least ORE yield the first colony stands on, if Earth has it. */
    private static final double START_ORE = .3;
    /** Who starts at Earth Hub, and how many the depot houses. */
    public static final int START_PEOPLE = 40, START_HOMES = 50;

    public static World generate(long seed) {
        World w = new World(seed);
        for (SystemLayout.BodySpec spec : SystemLayout.BODIES) {
            long surfaceSeed = mix(seed, spec.id().hashCode());
            ResourceYieldMap yields = new ResourceYieldMap(surfaceSeed, spec.type());
            Orbit orbit = new Orbit(spec.semiMajorAxis(), spec.period(),
                                    spec.phaseOffset(), spec.parentId());
            Body b = new Body(spec.id(), spec.name(), spec.type(), orbit,
                              spec.mass(), spec.radius(), surfaceSeed, yields);
            w.bodies.add(b);
        }
        // Plant the starting site.
        Body earth = w.findBody(SystemLayout.STARTING_SITE_BODY);
        Site start = new Site("site-earth-hub", "Earth Hub",
                              earth.id, SystemLayout.STARTING_SITE_LAT, startLon(earth), START_HOMES);
        start.population = START_PEOPLE;
        // A depot by the river and nothing else: the player places every building (Plan 16 §6.1).
        w.chapter = Road.Chapter.FOOTHOLD;
        start.stockpile.put(Resource.FOOD, 30.0);
        start.stockpile.put(Resource.WATER, 15.0);
        start.stockpile.put(Resource.METAL, 100.0);
        start.stockpile.put(Resource.COMPONENTS, 50.0);
        start.stockpile.put(Resource.BIOMASS, 100.0);
        earth.sites.add(start);
        w.surveyedBodies.add(earth.id);
        return w;
    }

    /**
     * Where round Earth the first colony stands: the usual longitude, or the nearest one along its
     * latitude with ore and soil enough to build a spaceport from (Plan 16).
     */
    static double startLon(Body earth) {
        double best = SystemLayout.STARTING_SITE_LON, bestOre = -1;
        for (int i = 0; i < 24; i++) {
            double lon = SystemLayout.STARTING_SITE_LON + (i % 2 == 0 ? 1 : -1) * ((i + 1) / 2) * Math.PI / 12;
            if (lon < -Math.PI) lon += 2 * Math.PI;
            double ore = earth.resourceYields.sample(Resource.ORE, SystemLayout.STARTING_SITE_LAT, lon);
            if (earth.resourceYields.sample(Resource.BIOMASS, SystemLayout.STARTING_SITE_LAT, lon) < .12) continue;
            if (ore >= START_ORE) return lon;
            if (ore > bestOre) { bestOre = ore; best = lon; }
        }
        return best;
    }

    private static long mix(long a, long b) {
        long h = a * 1000003L + b;
        h ^= (h >>> 33);
        h *= 0xff51afd7ed558ccdL;
        h ^= (h >>> 33);
        return h;
    }
}
