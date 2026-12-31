package spacecolony.playtest;

import java.awt.image.BufferedImage;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.util.*;
import javax.swing.SwingUtilities;
import spacecolony.engine.Engine;
import spacecolony.save.SaveFile;
import spacecolony.save.SaveSlots;
import spacecolony.sim.*;
import spacecolony.sim.commands.*;
import spacecolony.sim.phases.CommandPhase;
import spacecolony.sim.phases.TransitPhase;
import spacecolony.ui.SpaceColonyFrame;
import spacecolony.world.WorldGenerator;

/**
 * Continuous play-tester: runs the real Space Colony frame, makes one move per interval
 * (a command plus one tick, or just a tick) and validates every move.
 *
 * <p>Args (all optional): seed intervalSeconds runDir [maxMoves]; defaults are a random seed,
 * 60 seconds and build/continuous-playtest. Writes MOVE lines to stdout and VIOLATION lines to
 * runDir/violations.log. Starts a fresh seed after 30 moves with no population left. Each seed
 * plays one {@link Style}, picked from the seed (or forced with -Dpt.style=NAME), so the same
 * seed replays the same game while different seeds exercise different parts of the game. Run it
 * with {@code ./gradlew continuousPlayTest} (add {@code --args="SEED 0.02 DIR 1500"} for a
 * fast shake-out).
 *
 * <p>Every style also chases the game's goals ({@link GoalCatalog}): it works on the open goals in its
 * own preference order ({@link #goalOrder}), the first with something to do now getting the move, aiming colonizers at the bodies an expansion goal
 * names, adding habitats for the population goals and ships for the fleet goal. Each goal reached is
 * logged as a GOAL line, and the goals reached so far go on STATUS and on the line that ends a seed.
 */
public class ContinuousPlayTester {

    /**
     * The most buildings the script puts up in a colony. The game stops at the land (Plan 15), but a
     * script with room for 16 plants farms until the hub runs out of WATER; ten keeps its games
     * comparable with those from before. -Dpt.slots=16 plays the crowded game.
     */
    static final int SLOTS = Integer.getInteger("pt.slots", 10);

    /** How the script plays a seed. */
    enum Style {
        /** Keep every colony fed, powered and growing; one colonizer at a time. */
        BALANCED,
        /** Ships before colony needs: two colonizers, three haulers, up to eight colonies. */
        EXPANDER,
        /** No colonizers; extra farms and power plants, and upgrades whenever it can. */
        INDUSTRIALIST,
        /** Research labs before anything else, up to three at the hub. */
        SCIENTIST,
        /** Never repairs or builds farms or habitats, so colonies run down and collapse. */
        NEGLECTFUL,
        /** Four moves in ten are random: any building anywhere, demolitions, cancels, research switches. */
        CHAOTIC
    }

    static final double EPS = 1e-6;
    static Engine engine;
    static SpaceColonyFrame frame;
    static Path runDir;
    static long seed;
    static Random rng;
    static Style style;
    static int move = 0;
    static int deadMoves = 0;
    /** Game days after which a surviving colony gives way to a new seed (and style). */
    static final int SEED_DAYS = Integer.getInteger("pt.seedDays", 720);
    static int shipSeq = 0;
    static int siteSeq = 0;
    static final List<String> uncaught = Collections.synchronizedList(new ArrayList<>());
    static final Set<String> reported = new HashSet<>();

    public static void main(String[] args) throws Exception {
        seed = args.length > 0 ? Long.parseLong(args[0]) : new Random().nextLong() & 0xffffffffL;
        double interval = args.length > 1 ? Double.parseDouble(args[1]) : 60.0;
        runDir = Path.of(args.length > 2 ? args[2] : "build/continuous-playtest");
        long maxMoves = args.length > 3 ? Long.parseLong(args[3]) : Long.MAX_VALUE;
        Files.createDirectories(runDir);
        Path saves = runDir.resolve("saves");
        Files.createDirectories(saves);
        System.setProperty(SaveSlots.DIR_PROPERTY, saves.toString());
        Files.writeString(runDir.resolve("violations.log"), "", StandardOpenOption.CREATE, StandardOpenOption.APPEND);

        Thread.setDefaultUncaughtExceptionHandler((t, e) -> uncaught.add(t.getName() + ": " + stack(e)));
        rng = new Random(seed ^ 0x5eedL);
        style = pickStyle(seed);
        SwingUtilities.invokeAndWait(() -> {
            engine = new Engine(WorldGenerator.generate(seed));
            frame = new SpaceColonyFrame(engine);
            frame.setSize(1400, 900);
            frame.setVisible(true);
        });
        log("START seed=" + seed + " style=" + style + " interval=" + interval + "s main=" + System.getProperty("pt.rev", "?"));

        while (move < maxMoves) {
            long t0 = System.nanoTime();
            move++;
            try {
                SwingUtilities.invokeAndWait(ContinuousPlayTester::doMove);
            } catch (Exception e) {
                violation("move threw: " + stack(e.getCause() != null ? e.getCause() : e));
            }
            drainUncaught();
            long sleep = (long) (interval * 1000) - (System.nanoTime() - t0) / 1_000_000;
            if (sleep > 0) Thread.sleep(sleep);
        }
        log("DONE moves=" + move);
        System.exit(0);
    }

    // ---------------------------------------------------------------- one move

    record Plan(Command cmd, String desc, Site costSite, Map<Resource, Double> expectDelta) {}

    static void doMove() {
        World w = engine.world();
        long before = w.tick;
        String json0 = SaveFile.toJson(w);
        Set<String> goalsBefore = new HashSet<>(w.goals.achieved);
        boolean aidUsedBefore = w.aidUsed;
        long aidDueBefore = w.aidArrivesTick;
        Plan plan = choose(w);
        int eventsBefore = w.recentEvents.size();
        List<Event> evBefore = new ArrayList<>(w.recentEvents);

        if (plan != null) engine.enqueue(plan.cmd);
        engine.tick();

        List<Event> fresh = newEvents(evBefore, w.recentEvents);
        String desc = plan == null ? "tick" : plan.desc;
        log("MOVE " + move + " tick " + before + "->" + w.tick + " " + desc);
        for (Event e : fresh)
            if (e.kind() == EventKind.GOAL_ACHIEVED)
                log("GOAL seed=" + seed + " style=" + style + " tick=" + w.tick + " " + e.message()
                    + " (" + w.goals.achieved.size() + "/" + GoalCatalog.all().size() + ")");
        for (Event e : fresh)
            if (e.kind() == EventKind.COLONY_STUCK || e.kind() == EventKind.AID_ARRIVED)
                log((e.kind() == EventKind.AID_ARRIVED ? "AID" : "STUCK") + " seed=" + seed + " style=" + style
                    + " tick=" + w.tick + " " + e.message());
        checkGoals(w, goalsBefore, fresh);
        checkAid(w, aidUsedBefore, aidDueBefore, fresh);

        if (w.tick != before + 1) violation("tick advanced " + before + "->" + w.tick);
        if (plan != null) {
            for (Event e : fresh)
                if (e.kind() == EventKind.COMMAND_REJECTED)
                    violation("command the harness judged valid was rejected: " + desc + " -> " + e.message());
        }
        checkInvariants(w);
        String json1 = SaveFile.toJson(w);
        checkSaveRoundTrip(json1);
        checkShadow(json0, plan, json1);
        checkPaint();
        if (move % 50 == 0) {
            Goal next = currentGoal(w);
            StringBuilder sb = new StringBuilder("STATUS move=" + move + " tick=" + w.tick + " ships=" + w.ships.size()
                + " goals=" + goalSummary(w) + " chasing=" + (next == null ? "-" : next.id()));
            for (Site s : allSites(w))
                sb.append(String.format(" | %s pop=%d/%d F=%.0f W=%.0f I=%.0f M=%.0f C=%.0f O=%.0f H2=%.0f SYN=%.0f b=%d", s.id, s.population, s.populationCap,
                    stock(s, Resource.FOOD), stock(s, Resource.WATER), stock(s, Resource.ICE), stock(s, Resource.METAL),
                    stock(s, Resource.COMPONENTS), stock(s, Resource.ORE), stock(s, Resource.HYDROGEN),
                    stock(s, Resource.SYNFUEL), s.buildings.size()));
            log(sb.toString());
        }
        checkCollapse(w);
    }

    // ---------------------------------------------------------------- strategy

    static Plan choose(World w) {
        List<Site> sites = allSites(w);
        if (sites.isEmpty()) return null;
        Site hub = w.findSite("site-earth-hub");
        if (hub == null) hub = sites.get(0);

        // 0. Repair broken buildings at populated sites.
        for (Site s : sites) {
            if (s.population <= 0 || style == Style.NEGLECTFUL) continue;
            for (Building b : s.buildings) {
                if (b.level > 0 && !b.enabled && Construction.whyNotRepair(s, b) == null)
                    return costed(new RepairBuildingCommand(s.id, b.id), "repair " + b.type + " #" + b.id + " at " + s.id,
                        s, Construction.repairCost(b.type).resources(), -1);
            }
        }
        if (style == Style.CHAOTIC && rng.nextDouble() < 0.4) {
            Plan p = chaos(w, sites);
            if (p != null) return p;
        }
        // Plan 16: until the first launch there is one job, the road to space.
        if (!Road.spaceOpen(w)) return opening(w, hub);
        if (style == Style.SCIENTIST && count(hub, BuildingType.RESEARCH_LAB) < 3
                && underway(hub, BuildingType.RESEARCH_LAB) == 0) {
            Plan p = build(w, hub, BuildingType.RESEARCH_LAB, "scientist wants labs");
            if (p != null) return p;
        }
        // 1. Hub refinery first: METAL only comes from refining.
        if (count(hub, BuildingType.REFINERY) == 0) {
            Plan p = build(w, hub, BuildingType.REFINERY, "METAL needs a refinery");
            if (p != null) return p;
        }
        if (style == Style.EXPANDER) {
            Plan p = ships(w, hub, sites);
            if (p != null) return p;
        }
        // 2. Keep each colony fed, watered and powered.
        for (Site s : sites) {
            Plan p = needs(w, s, s == hub);
            if (p != null) return p;
        }
        // 2b. Plan 12: once there is a second colony, get a hauler onto a supply route to it.
        Plan rp = routes(w, hub, sites);
        if (rp != null) return rp;
        // 3. Work toward the style's next open goal.
        Plan gp = pursueGoal(w, hub, sites);
        if (gp != null) return gp;
        // 4. Research.
        if (w.tech.activeId == null) {
            for (Tech t : sortedTechs()) {
                if (!w.tech.researched.contains(t.id()) && TechAvailability.prereqsMet(w.tech, t))
                    return plain(new QueueResearchCommand(t.id()), "research " + t.id());
            }
        }
        // 5. Ships.
        Plan sp = ships(w, hub, sites);
        if (sp != null) return sp;
        // 6. Occasional exploration of the rest of the command set.
        if (rng.nextDouble() < (style == Style.INDUSTRIALIST ? 0.4 : 0.06)) {
            Plan p = explore(w, sites);
            if (p != null) return p;
        }
        return null;
    }

    /** Buildings the script puts up before the first launch. */
    static final int OPENING_SLOTS = 40;
    /** What the script researches first: each opens a building the road needs. */
    static final List<String> ROAD_TECHS = List.of("metalworking", "manufacturing", "fuel-chemistry", "rocketry", "orbital-launch");

    /** A move along the road to space (Plan 16), much as a player following its card would make it. */
    static Plan opening(World w, Site s) {
        if (w.chapter == Road.Chapter.REACHING && Road.whyNotLaunch(w) == null)
            return new Plan(new LaunchCommand(), "launch the first rocket", null, null);
        if (w.tech.activeId == null) {
            for (String id : ROAD_TECHS)
                if (!w.tech.researched.contains(id) && TechAvailability.prereqsMet(w.tech, TechCatalog.get(id)))
                    return plain(new QueueResearchCommand(id), "research " + id);
            for (Tech t : sortedTechs())
                if (!w.tech.researched.contains(t.id()) && TechAvailability.prereqsMet(w.tech, t))
                    return plain(new QueueResearchCommand(t.id()), "research " + t.id());
        }
        boolean neglect = style == Style.NEGLECTFUL, chapterOne = w.chapter == Road.Chapter.FOOTHOLD;
        // 1. Stay alive: water, food and power, looking a few buildings ahead.
        Plan p = keepUp(w, s, BuildingType.WATER_PUMP, Resource.WATER, 1.5);
        if (p == null) p = keepUp(w, s, BuildingType.FARM, Resource.FOOD, 1.5);
        if (p == null) p = power(w, s);
        if (p != null) return p;
        boolean toThePad = w.chapter == Road.Chapter.REACHING && Road.portLevel(s) < Construction.SPACEPORT_READY;
        if (!neglect && !toThePad && s.population >= s.populationCap * .85 && underway(s, BuildingType.HABITAT) == 0) {
            p = grow(w, s, BuildingType.HABITAT, 3, "room for more people");
            if (p != null) return p;
        }
        // 2. What the card asks for, in its order.
        for (BuildingType t : List.of(BuildingType.HABITAT, BuildingType.MINE, BuildingType.FURNACE, BuildingType.RESEARCH_LAB,
                BuildingType.REFINERY, BuildingType.FACTORY)) {
            if (chapterOne && t != BuildingType.HABITAT && count(s, BuildingType.HABITAT) == 0) break;
            if (count(s, t) > 0 || t == BuildingType.FURNACE && count(s, BuildingType.REFINERY) > 0) continue;
            p = opened(w, s, t, "the road needs a " + t);
            if (p != null) return p;
            // Save up for it, unless only a factory can make the COMPONENTS it needs.
            if (Unlocks.open(w, t) && stock(s, Resource.COMPONENTS) >= Construction.buildCost(t).resources().getOrDefault(Resource.COMPONENTS, 0.0)) return null;
        }
        int crews = s.population - Workforce.jobsAt(s);
        // More metal pays for everything after it.
        if (crews >= 12 && underway(s, BuildingType.MINE) + underway(s, BuildingType.REFINERY) == 0) {
            boolean oreSpare = stock(s, Resource.ORE) > 15;
            p = oreSpare ? count(s, BuildingType.REFINERY) == 0 ? null : grow(w, s, BuildingType.REFINERY, 2, "ore to spare")
                : count(s, BuildingType.MINE) + count(s, BuildingType.REFINERY) < 5 && !toThePad ? grow(w, s, BuildingType.MINE, 3, "more ore") : null;
            if (p != null) return p;
        }
        if (style == Style.SCIENTIST && count(s, BuildingType.RESEARCH_LAB) < 2 && crews >= 10) {
            p = opened(w, s, BuildingType.RESEARCH_LAB, "scientist wants labs");
            if (p != null) return p;
        }
        if (stock(s, Resource.METAL) > 60 && stock(s, Resource.COMPONENTS) < 40 && crews >= 14 && underway(s, BuildingType.FACTORY) == 0
                && levels(s, BuildingType.FACTORY) < 3) {
            p = grow(w, s, BuildingType.FACTORY, 2, "COMPONENTS hold everything up");
            if (p != null) return p;
        }
        // 3. Fuel and the spaceport.
        if (w.tech.researched.contains("fuel-chemistry") && Fuels.valueOf(s.stockpile) < Road.LAUNCH_FUEL
                && count(s, BuildingType.FUEL_PLANT) + count(s, BuildingType.ELECTROLYZER) == 0) {
            p = opened(w, s, stock(s, Resource.BIOMASS) > 60 ? BuildingType.FUEL_PLANT : BuildingType.ELECTROLYZER, "fuel for the launch");
            if (p != null) return p;
        }
        if (w.chapter == Road.Chapter.REACHING) {
            Building port = s.buildings.stream().filter(b -> b.type == BuildingType.SPACEPORT).findFirst().orElse(null);
            if (port == null) {
                p = opened(w, s, BuildingType.SPACEPORT, "the pad");
                if (p != null) return p;
            } else if (port.level < Construction.SPACEPORT_READY && !port.isUnderConstruction()) {
                if (Construction.whyNotUpgrade(w, s, port) == null)
                    return costed(new UpgradeBuildingCommand(s.id, port.id), "spaceport stage " + (port.level + 1), s,
                        Construction.upgradeCost(port.type, port.level + 1).resources(), -1);
            }
            if (toThePad) return null; // everything goes into the spaceport
        }
        // 4. More of what is slowest, while there are hands for it.
        if (crews >= 12 && stock(s, Resource.METAL) > 60) {
            if (count(s, BuildingType.MINE) < 2) return opened(w, s, BuildingType.MINE, "more ore");
            if (count(s, BuildingType.RESEARCH_LAB) < 2) return opened(w, s, BuildingType.RESEARCH_LAB, "faster research");
        }
        return null;
    }

    /** Another {@code t}, or a deeper one, when {@code r} falls and won't last long or people are about to outgrow it. */
    static Plan keepUp(World w, Site s, BuildingType t, Resource r, double each) {
        if (underway(s, t) > 0) return null;
        int have = count(s, t);
        double net = s.lastDay == null ? 0 : s.lastDay.net(r), stock = stock(s, r);
        boolean want = have == 0 || w.chapter == Road.Chapter.STANDING && net < 0 || net < 0 && stock < 60 - 40 * net || net < .1 && stock < 25;
        if (style == Style.NEGLECTFUL && have > 0) return null;
        // A brownout or missing hands is not solved by one more of these.
        if (want && have > 0 && s.lastDay != null && (s.lastDay.powerFactor < 1 || s.population < Workforce.jobsAt(s))) return null;
        return want ? grow(w, s, t, 3, r + " falling") : null;
    }

    static Plan power(World w, Site s) {
        double made = 0, used = 0;
        for (Building b : s.buildings) {
            int level = b.isUnderConstruction() ? b.level + 1 : b.level;
            if (b.type == BuildingType.POWER_PLANT) made += level * BuildingCatalog.POWER_PLANT_OUTPUT;
            else used += BuildingCatalog.powerDraw(b.type, level);
        }
        if (made >= used + 2 || s.buildings.isEmpty()) return null;
        return grow(w, s, BuildingType.POWER_PLANT, 2, "power for the next building");
    }

    /** One more {@code t} up to {@code most}, then deeper ones. */
    static Plan grow(World w, Site s, BuildingType t, int most, String why) {
        return count(s, t) < most ? opened(w, s, t, why) : upgradeLowest(w, s, t, why);
    }

    static int levels(Site s, BuildingType t) { return s.buildings.stream().filter(b -> b.type == t).mapToInt(b -> b.level).sum(); }

    static Plan opened(World w, Site s, BuildingType t, String why) { return build(w, s, t, why, OPENING_SLOTS); }

    static Plan needs(World w, Site s, boolean isHub) {
        double food = stock(s, Resource.FOOD), water = stock(s, Resource.WATER), metal = stock(s, Resource.METAL);
        var day = s.lastDay;
        double foodNet = day == null ? 0 : day.net(Resource.FOOD);
        double waterNet = day == null ? 0 : day.net(Resource.WATER);
        double metalNet = day == null ? 0 : day.net(Resource.METAL);
        boolean powerShort = day != null && day.powerUsed > day.powerMade + EPS;
        int free = SLOTS - s.buildings.size();
        if (powerShort && underway(s, BuildingType.POWER_PLANT) == 0 && count(s, BuildingType.POWER_PLANT) < (style == Style.INDUSTRIALIST ? 4 : 2)) {
            Plan p = build(w, s, BuildingType.POWER_PLANT, "power short");
            if (p != null) return p;
        }
        if (isHub && w.tick > 60 && (style == Style.BALANCED || style == Style.EXPANDER || style == Style.INDUSTRIALIST)) {
            Plan p = makeFuel(w, s, free);
            if (p != null) return p;
        }
        if (count(s, BuildingType.MINE) == 0) {
            Plan p = build(w, s, BuildingType.MINE, "no mine");
            if (p != null) return p;
        }
        // Ships cost COMPONENTS since Plan 10, and only a factory makes more: get one before the
        // hub runs out of the 5 it costs, once METAL can spare its 30 (it eats METAL too).
        if (isHub && count(s, BuildingType.FACTORY) == 0 && style != Style.NEGLECTFUL
                && stock(s, Resource.COMPONENTS) < 30 && metal >= 45) {
            Plan p = build(w, s, BuildingType.FACTORY, "COMPONENTS only come from a factory");
            if (p != null) return p;
        }
        if (count(s, BuildingType.REFINERY) == 0 && (waterNet < 0 || isHub)) {
            Plan p = build(w, s, BuildingType.REFINERY, "no refinery");
            if (p != null) return p;
        }
        // Can't afford a refinery, or the only ones are broken and can't be repaired: a furnace
        // makes metal slowly without costing any.
        boolean noRefinery = count(s, BuildingType.REFINERY) == 0
                && Construction.whyNotBuild(w, s, BuildingType.REFINERY) != null;
        boolean refineriesStuck = count(s, BuildingType.REFINERY) > 0 && s.buildings.stream()
                .filter(b -> b.type == BuildingType.REFINERY)
                .allMatch(b -> b.level > 0 && !b.enabled && Construction.whyNotRepair(s, b) != null);
        if ((noRefinery || refineriesStuck) && count(s, BuildingType.FURNACE) == 0) {
            Plan p = build(w, s, BuildingType.FURNACE, noRefinery ? "no METAL for a refinery" : "refinery broken, no METAL to repair it");
            if (p != null) return p;
        }
        boolean neglect = style == Style.NEGLECTFUL;
        if (!neglect && foodNet < 0 && food < 200 && underway(s, BuildingType.FARM) == 0
                && count(s, BuildingType.FARM) < (style == Style.INDUSTRIALIST ? 4 : 3)) {
            Plan p = build(w, s, BuildingType.FARM, "FOOD falling");
            if (p != null) return p;
        }
        if (waterNet < 0 && water < 200 && stock(s, Resource.ICE) < 50 && underway(s, BuildingType.MINE) == 0 && count(s, BuildingType.MINE) < 3) {
            Plan p = build(w, s, BuildingType.MINE, "WATER falling, little ICE");
            if (p != null) return p;
        }
        if (isHub && free > 2) {
            for (BuildingType t : List.of(BuildingType.RESEARCH_LAB, BuildingType.SPACEPORT, BuildingType.FACTORY)) {
                if (count(s, t) == 0 && metal > 60) {
                    Plan p = build(w, s, t, "hub needs a " + t);
                    if (p != null) return p;
                }
            }
        }
        if (!neglect && free > 1 && s.population >= s.populationCap * 0.9 && underway(s, BuildingType.HABITAT) == 0 && food > 100 && water > 100) {
            Plan p = build(w, s, BuildingType.HABITAT, "near pop cap");
            if (p != null) return p;
        }
        if (metalNet <= 0 && metal < 50 && count(s, BuildingType.MINE) < 2 && underway(s, BuildingType.MINE) == 0) {
            Plan p = build(w, s, BuildingType.MINE, "METAL low");
            if (p != null) return p;
        }
        // Plan 12: an electrolysis plant splits spare ICE into HYDROGEN when hydrogen runs low.
        if (!neglect && style != Style.CHAOTIC && stock(s, Resource.HYDROGEN) < 60 && stock(s, Resource.ICE) > 150
                && count(s, BuildingType.ELECTROLYZER) == 0 && underway(s, BuildingType.ELECTROLYZER) == 0) {
            Plan p = build(w, s, BuildingType.ELECTROLYZER, "HYDROGEN low, ICE spare");
            if (p != null) return p;
        }
        // Plan 10: the industrialist and expander styles brew synfuel once they have two farms.
        if ((style == Style.INDUSTRIALIST || style == Style.EXPANDER) && count(s, BuildingType.FARM) >= 2
                && count(s, BuildingType.FUEL_PLANT) == 0 && underway(s, BuildingType.FUEL_PLANT) == 0) {
            Plan p = build(w, s, BuildingType.FUEL_PLANT, "make synfuel");
            if (p != null) return p;
        }
        return null;
    }

    /**
     * Plan 13: with fuel running low, brew the hub's spare BIOMASS into synfuel. A full hub makes
     * room by deepening one mine and demolishing its smallest.
     */
    static Plan makeFuel(World w, Site s, int free) {
        double fuel = 0;
        for (Resource r : Fuels.ALL) fuel += stock(s, r) * Fuels.value(r);
        if (fuel >= 300) return null;
        for (Building b : s.buildings)
            if (b.type == BuildingType.FUEL_PLANT && b.level < 3 && stock(s, Resource.BIOMASS) > 200
                    && Construction.whyNotUpgrade(w, s, b) == null)
                return costed(new UpgradeBuildingCommand(s.id, b.id), "upgrade the fuel plant to L" + (b.level + 1), s,
                    Construction.upgradeCost(b.type, b.level + 1).resources(), -1);
        if (count(s, BuildingType.FUEL_PLANT) > 0 || underway(s, BuildingType.FUEL_PLANT) > 0) return null;
        if (free > 0) return build(w, s, BuildingType.FUEL_PLANT, "fuel low");
        if (fuel >= 200 || stock(s, Resource.BIOMASS) <= 150 || stock(s, Resource.METAL) <= 25
                || count(s, BuildingType.MINE) < 3) return null;
        Building small = s.buildings.stream().filter(b -> b.type == BuildingType.MINE && !b.isUnderConstruction())
            .min(java.util.Comparator.comparingInt(b -> b.level)).orElse(null);
        if (small == null) return null;
        int levels = s.buildings.stream().filter(b -> b.type == BuildingType.MINE && b.enabled).mapToInt(b -> b.level).sum();
        if (levels - small.level < 5) {
            for (Building b : s.buildings)
                if (b.type == BuildingType.MINE && b != small && Construction.whyNotUpgrade(w, s, b) == null)
                    return costed(new UpgradeBuildingCommand(s.id, b.id), "deepen a mine to make room for a fuel plant", s,
                        Construction.upgradeCost(b.type, b.level + 1).resources(), -1);
            return null;
        }
        if (Construction.whyNotDemolish(w, s, small) != null) return null;
        return costed(new DemolishBuildingCommand(s.id, small.id), "demolish a mine to make room for a fuel plant", s,
            Construction.demolishRefund(small), +1);
    }

    static Plan ships(World w, Site hub, List<Site> sites) {
        boolean yard = hub.buildings.stream().anyMatch(ShipYards::canBuild);
        long explorers = w.ships.stream().filter(s -> s.shipClass == ShipClass.EXPLORER).count();
        long haulers = w.ships.stream().filter(s -> s.shipClass == ShipClass.HAULER).count();
        long colonizers = w.ships.stream().filter(s -> s.shipClass == ShipClass.COLONIZER).count();
        if (yard) {
            if (explorers == 0) return newShip(w, hub, ShipClass.EXPLORER);
            boolean expand = style == Style.EXPANDER;
            int maxColonizers = expand ? 2 : style == Style.INDUSTRIALIST ? 0 : 1;
            if (colonizers < maxColonizers && sites.size() < (expand ? 8 : 5)
                    && stock(hub, Resource.HYDROGEN) > (expand ? 30 : 60)) return newShip(w, hub, ShipClass.COLONIZER);
            if (haulers < (expand ? 3 : 2) && sites.size() > 1) return newShip(w, hub, ShipClass.HAULER);
        }
        for (Ship s : w.ships) {
            if (s.state != ShipState.IDLE) continue;
            if (s.route != null) continue; // route ships wait for fuel and leave by themselves (Plan 13)
            Plan p = switch (s.shipClass) {
                case COLONIZER -> colonizer(w, s, hub);
                case EXPLORER -> explorer(w, s, sites);
                case HAULER, TANKER -> hauler(w, s, sites, hub);
            };
            if (p != null) return p;
        }
        return null;
    }

    static Plan colonizer(World w, Ship s, Site hub) {
        if (s.orbitingBodyId != null) {
            Body b = w.findBody(s.orbitingBodyId);
            String id = "pt-site-" + (++siteSeq) + "-" + seed % 1000;
            return plain(new BuildSiteCommand(id, b.name + " " + siteSeq, b.id, rng.nextDouble() * 120 - 60,
                rng.nextDouble() * 360 - 180, s.id), "found " + id + " on " + b.id + " with " + s.id);
        }
        Site at = w.findSite(s.currentSiteId);
        if (at == null) return null;
        Map<Resource, Double> m = new EnumMap<>(Resource.class);
        put(m, at, Resource.METAL, 40);
        put(m, at, Resource.WATER, 20);
        put(m, at, Resource.FOOD, 30);
        // An open expansion goal names the bodies to aim for: the nearest one the tank reaches.
        Goal g = expansionGoal(w);
        Body goalTarget = g == null ? null : nearest(w, at.bodyId, b -> isColonizable(b) && goalWants(g, b));
        if (goalTarget != null && CommandPhase.fuelShortfall(w, s, goalTarget.id, m) == null)
            return plain(DispatchShipCommand.toBody(s.id, goalTarget.id, m),
                "send colonizer " + s.id + " to " + goalTarget.id + " for goal " + g.id() + " with " + m);
        Body target = nearest(w, at.bodyId, ContinuousPlayTester::isColonizable);
        if (target == null) return null;
        if (CommandPhase.fuelShortfall(w, s, target.id, m) != null) return null;
        return plain(DispatchShipCommand.toBody(s.id, target.id, m), "send colonizer " + s.id + " to " + target.id + " with " + m);
    }

    static boolean isColonizable(Body b) { return b.sites.isEmpty() && b.type != BodyType.GAS_GIANT; }

    /** The body matching {@code want} closest to {@code fromBody} right now, or null. */
    static Body nearest(World w, String fromBody, java.util.function.Predicate<Body> want) {
        double[] here = OrbitalGeometry.bodyPosition(w, fromBody, w.tick);
        Body target = null;
        double best = Double.MAX_VALUE;
        for (Body b : w.bodies) {
            if (!want.test(b)) continue;
            double[] p = OrbitalGeometry.bodyPosition(w, b.id, w.tick);
            double d = Math.hypot(p[0] - here[0], p[1] - here[1]);
            if (d < best) { best = d; target = b; }
        }
        return target;
    }

    static Plan explorer(World w, Ship s, List<Site> sites) {
        String fromBody = s.orbitingBodyId != null ? s.orbitingBodyId : bodyOf(w, s.currentSiteId);
        if (fromBody == null) return null;
        double[] here = OrbitalGeometry.bodyPosition(w, fromBody, w.tick);
        Body target = null;
        double best = Double.MAX_VALUE;
        for (Body b : w.bodies) {
            if (w.isSurveyed(b.id) || b.id.equals(fromBody)) continue;
            double[] p = OrbitalGeometry.bodyPosition(w, b.id, w.tick);
            double d = Math.hypot(p[0] - here[0], p[1] - here[1]);
            if (d < best) { best = d; target = b; }
        }
        Map<Resource, Double> none = Map.of();
        if (target != null && CommandPhase.fuelShortfall(w, s, target.id, none) == null) {
            // From orbit keep enough in the tank to reach some colony afterwards.
            if (s.orbitingBodyId == null || s.fuelValue() > s.shipClass.tankCap() * 0.6)
                return plain(DispatchShipCommand.toBody(s.id, target.id, none), "send explorer " + s.id + " to survey " + target.id);
        }
        if (s.orbitingBodyId != null) {
            for (Site site : sites) {
                if (CommandPhase.fuelShortfall(w, s, site.bodyId, none) == null)
                    return plain(new DispatchShipCommand(s.id, site.id, none), "send explorer " + s.id + " home to " + site.id);
            }
        }
        return null;
    }

    static Plan routes(World w, Site hub, List<Site> sites) {
        if (style != Style.BALANCED && style != Style.EXPANDER && style != Style.INDUSTRIALIST) return null;
        if (sites.size() < 2) return null;
        boolean anyRoute = false, anyHauler = false;
        for (Ship s : w.ships) {
            if (s.shipClass != ShipClass.HAULER && s.shipClass != ShipClass.TANKER) continue;
            anyHauler = true;
            if (s.route != null) { anyRoute = true; continue; }
            if (s.state == ShipState.IDLE) {
                Plan p = route(w, s, sites, hub);
                if (p != null) return p;
            }
        }
        if (!anyHauler && !anyRoute) return newShip(w, hub, ShipClass.HAULER);
        return null;
    }

    /**
     * Plan 12: the balanced, expander and industrialist styles put a hauler at the hub on a supply
     * route to the thirstiest colony (whichever useful stock the hub has most of out, nothing
     * back), one route per colony.
     */
    static Plan route(World w, Ship s, List<Site> sites, Site hub) {
        if (style != Style.BALANCED && style != Style.EXPANDER && style != Style.INDUSTRIALIST) return null;
        if (!hub.id.equals(s.currentSiteId)) return null;
        Set<String> served = new HashSet<>();
        for (Ship o : w.ships) if (o.route != null) served.add(o.route.awaySiteId());
        Site best = null;
        for (Site d : sites)
            if (d != hub && !served.contains(d.id)
                    && (best == null || stock(d, Resource.WATER) < stock(best, Resource.WATER))) best = d;
        if (best == null) return null;
        Resource r = null;
        for (Resource c : List.of(Resource.WATER, Resource.FOOD, Resource.ICE, Resource.METAL, Resource.COMPONENTS, Resource.ORE)) {
            if (c == Resource.ICE && count(best, BuildingType.REFINERY) == 0) continue;
            if (c == Resource.ORE && count(best, BuildingType.REFINERY) + count(best, BuildingType.FURNACE) == 0) continue;
            if (r == null || stock(hub, c) > stock(hub, r)) r = c;
        }
        double amount = Math.floor(Math.min(s.shipClass.cargoCap() / 2, stock(hub, r) - 80));
        if (amount < 10) return null;
        Map<Resource, Double> out = new EnumMap<>(Resource.class);
        out.put(r, amount);
        Route.LeaveRule leave = rng.nextBoolean() ? Route.LeaveRule.WHEN_FULL : Route.LeaveRule.AFTER_5_DAYS;
        if (CommandPhase.whyNotRoute(w, s, best.id, out, Map.of()) != null) return null;
        return plain(new SetRouteCommand(s.id, best.id, out, Map.of(), leave),
                     "route " + s.id + ": " + out + " " + hub.id + " -> " + best.id + " (" + leave + ")");
    }

    static Plan hauler(World w, Ship s, List<Site> sites, Site hub) {
        Site at = w.findSite(s.currentSiteId);
        if (at == null || sites.size() < 2) return null;
        Plan routePlan = route(w, s, sites, hub);
        if (routePlan != null) return routePlan;
        for (Resource r : List.of(Resource.ICE, Resource.WATER, Resource.FOOD, Resource.METAL, Resource.HYDROGEN)) {
            double have = stock(at, r);
            if (have < 150) continue;
            for (Site d : sites) {
                if (d == at || stock(d, r) > 60) continue;
                if (r == Resource.ICE && count(d, BuildingType.REFINERY) == 0) continue;
                Map<Resource, Double> m = new EnumMap<>(Resource.class);
                m.put(r, Math.floor(Math.min(s.shipClass.cargoCap(), have - 100)));
                if (CommandPhase.fuelShortfall(w, s, d.bodyId, m) != null) continue;
                return plain(new DispatchShipCommand(s.id, d.id, m), "haul " + m + " " + at.id + " -> " + d.id + " with " + s.id);
            }
        }
        if (at != hub && rng.nextDouble() < 0.2 && CommandPhase.fuelShortfall(w, s, hub.bodyId, Map.of()) == null)
            return plain(new DispatchShipCommand(s.id, hub.id, Map.of()), "send hauler " + s.id + " back to " + hub.id);
        return null;
    }

    static Plan explore(World w, List<Site> sites) {
        Site s = sites.get(rng.nextInt(sites.size()));
        if (s.buildings.isEmpty()) return null;
        Building b = s.buildings.get(rng.nextInt(s.buildings.size()));
        int pick = style == Style.INDUSTRIALIST ? 0 : rng.nextInt(10);
        if (pick < 5 && Construction.whyNotUpgrade(w, s, b) == null)
            return costed(new UpgradeBuildingCommand(s.id, b.id), "explore: upgrade " + b.type + " #" + b.id + " at " + s.id + " to L" + (b.level + 1),
                s, Construction.upgradeCost(b.type, b.level + 1).resources(), -1);
        if (pick < 8 && b.isUnderConstruction() && Construction.whyNotCancel(b) == null)
            return costed(new CancelConstructionCommand(s.id, b.id), "explore: cancel " + b.type + " #" + b.id + " at " + s.id,
                s, Construction.cancelRefund(b), +1);
        if (pick == 8 && b.type == BuildingType.HABITAT && count(s, BuildingType.HABITAT) > 2
                && s.population < s.populationCap * 0.5 && Construction.whyNotDemolish(w, s, b) == null)
            return costed(new DemolishBuildingCommand(s.id, b.id), "explore: demolish spare HABITAT #" + b.id + " at " + s.id,
                s, Construction.demolishRefund(b), +1);
        if (pick == 9) {
            List<Tech> avail = new ArrayList<>();
            for (Tech t : sortedTechs())
                if (!w.tech.researched.contains(t.id()) && TechAvailability.prereqsMet(w.tech, t) && !t.id().equals(w.tech.activeId)) avail.add(t);
            if (!avail.isEmpty()) {
                Tech t = avail.get(rng.nextInt(avail.size()));
                return plain(new QueueResearchCommand(t.id()), "explore: switch research to " + t.id());
            }
        }
        return null;
    }

    /** A random command: any building at any colony, or demolishing any building, else an explore move. */
    static Plan chaos(World w, List<Site> sites) {
        Site s = sites.get(rng.nextInt(sites.size()));
        int pick = rng.nextInt(3);
        if (pick == 0) {
            BuildingType t = BuildingType.values()[rng.nextInt(BuildingType.values().length)];
            Plan p = build(w, s, t, "chaos");
            if (p != null) return p;
        }
        if (pick == 1 && !s.buildings.isEmpty()) {
            Building b = s.buildings.get(rng.nextInt(s.buildings.size()));
            if (Construction.whyNotDemolish(w, s, b) == null)
                return costed(new DemolishBuildingCommand(s.id, b.id), "chaos: demolish " + b.type + " #" + b.id + " at " + s.id,
                    s, Construction.demolishRefund(b), +1);
        }
        return explore(w, sites);
    }

    // ---------------------------------------------------------------- goals

    /** The goals a style chases, most wanted first; goals left out are never chased on purpose. */
    static List<String> goalOrder() {
        return switch (style) {
            // Catalog order: Mars, then grow it, then out to the belt and Jovian.
            case BALANCED -> List.of("first-mars-colony", "self-sufficient-mars", "pop-1000", "belt-presence",
                "fleet-10", "five-bodies", "jovian-presence", "pop-10000");
            case EXPANDER -> List.of("first-mars-colony", "belt-presence", "five-bodies", "jovian-presence",
                "fleet-10", "self-sufficient-mars", "pop-1000", "pop-10000");
            // Builds no colonizers, so only the goals a single colony can reach.
            case INDUSTRIALIST -> List.of("pop-1000", "fleet-10", "pop-10000");
            // The goals that pay research first.
            case SCIENTIST -> List.of("pop-1000", "belt-presence", "jovian-presence", "five-bodies",
                "pop-10000", "first-mars-colony", "self-sufficient-mars", "fleet-10");
            // Never builds farms or habitats: only goals ships alone can reach.
            case NEGLECTFUL -> List.of("first-mars-colony", "belt-presence", "fleet-10");
            case CHAOTIC -> GoalCatalog.all().stream().map(Goal::id).toList();
        };
    }

    /** The first goal in the style's order that isn't achieved yet, or null when all are. */
    static Goal currentGoal(World w) {
        for (String id : goalOrder())
            if (!w.goals.achieved.contains(id)) return GoalCatalog.get(id);
        return null;
    }

    /** Whether founding a site on {@code b} counts toward expansion goal {@code g}. */
    static boolean goalWants(Goal g, Body b) {
        if (g == null) return false;
        return switch (g.id()) {
            case "first-mars-colony" -> b.id.equals("mars");
            case "belt-presence" -> b.type == BodyType.ASTEROID;
            case "jovian-presence" -> b.id.equals("jovian") || "jovian".equals(b.orbit.parentBodyId());
            case "five-bodies" -> true;
            default -> false;
        };
    }

    static String goalSummary(World w) {
        return w.goals.achieved.size() + "/" + GoalCatalog.all().size()
            + (w.goals.achieved.isEmpty() ? "" : GoalCatalog.all().stream().map(Goal::id)
                .filter(w.goals.achieved::contains).toList().toString().replace(" ", ""));
    }

    /** The open goals in the style's order. */
    static List<Goal> openGoals(World w) {
        List<Goal> out = new ArrayList<>();
        for (String id : goalOrder()) if (!w.goals.achieved.contains(id)) out.add(GoalCatalog.get(id));
        return out;
    }

    /** The first open expansion goal that still has a body left to settle for it, or null. */
    static Goal expansionGoal(World w) {
        for (Goal g : openGoals(w))
            if (w.bodies.stream().anyMatch(b -> isColonizable(b) && goalWants(g, b))) return g;
        return null;
    }

    /**
     * A move toward the open goals, most wanted first: the first goal with something useful to do
     * now gets the move, so a goal that is stuck (no slots, no fuel) doesn't stall the next one.
     */
    static Plan pursueGoal(World w, Site hub, List<Site> sites) {
        // Chaotic play gets distracted half the time.
        if (style == Style.CHAOTIC && rng.nextBoolean()) return null;
        for (Goal g : openGoals(w)) {
            Plan p = pursue(w, hub, sites, g);
            if (p != null) return p;
        }
        return null;
    }

    static Plan pursue(World w, Site hub, List<Site> sites, Goal g) {
        String why = "goal " + g.id();
        switch (g.id()) {
            case "first-mars-colony", "belt-presence", "jovian-presence", "five-bodies" -> {
                // Colonizers already aim at the goal's bodies; make sure there is one to send.
                if (style == Style.INDUSTRIALIST || expansionGoal(w) != g) return null;
                boolean anyColonizer = w.ships.stream().anyMatch(s -> s.shipClass == ShipClass.COLONIZER);
                if (!anyColonizer && hasYard(hub) && stock(hub, Resource.HYDROGEN) > 30) {
                    Plan p = newShip(w, hub, ShipClass.COLONIZER);
                    if (p != null) return withWhy(p, why);
                }
                // Get the colonizer built in the first place: a spaceport at the hub.
                if (count(hub, BuildingType.SPACEPORT) == 0) {
                    Plan p = build(w, hub, BuildingType.SPACEPORT, why + " needs a colonizer");
                    if (p != null) return p;
                }
            }
            case "self-sufficient-mars" -> {
                for (Site s : sites) {
                    if (!s.bodyId.equals("mars") || s.population <= 0) continue;
                    if (s.productionRateCache.getOrDefault(Resource.FOOD, 0.0) > 0.0) continue;
                    if (underway(s, BuildingType.FARM) > 0 || count(s, BuildingType.FARM) >= 4) continue;
                    Plan p = build(w, s, BuildingType.FARM, why);
                    if (p != null) return p;
                }
            }
            case "pop-1000", "pop-10000" -> {
                if (style == Style.NEGLECTFUL) return null;
                // Room to grow, then the food to grow on, wherever the colony is nearly full.
                for (Site s : sites) {
                    if (s.population <= 0) continue;
                    int free = SLOTS - s.buildings.size();
                    if (free > 1 && s.population >= s.populationCap * 0.8 && underway(s, BuildingType.HABITAT) == 0
                            && stock(s, Resource.FOOD) > 60 && stock(s, Resource.WATER) > 60) {
                        Plan p = build(w, s, BuildingType.HABITAT, why);
                        if (p != null) return p;
                    }
                    double foodNet = s.lastDay == null ? 0 : s.lastDay.net(Resource.FOOD);
                    if (free > 1 && foodNet <= 0 && underway(s, BuildingType.FARM) == 0 && count(s, BuildingType.FARM) < 5) {
                        Plan p = build(w, s, BuildingType.FARM, why + " needs FOOD");
                        if (p != null) return p;
                    }
                    // Out of slots: grow the buildings already there, housing first, then the farms.
                    if (free <= 1 && s.population >= s.populationCap * 0.8) {
                        Plan p = upgradeLowest(w, s, BuildingType.HABITAT, why);
                        if (p == null && foodNet <= 0) p = upgradeLowest(w, s, BuildingType.FARM, why + " needs FOOD");
                        if (p != null) return p;
                    }
                }
            }
            case "fleet-10" -> {
                long fleet = w.ships.size(); // ships being built count: they will finish
                if (fleet >= 10 || !hasYard(hub)) return null;
                // Don't spend the hub's METAL on hulls while a more wanted expansion goal still
                // waits for its colonizer.
                Goal exp = expansionGoal(w);
                boolean colonizerWanted = exp != null && style != Style.INDUSTRIALIST
                    && goalOrder().indexOf(exp.id()) < goalOrder().indexOf(g.id())
                    && w.ships.stream().noneMatch(s -> s.shipClass == ShipClass.COLONIZER);
                if (colonizerWanted || stock(hub, Resource.METAL) < 100) return null;
                // Haulers: no tank of their own, so the fleet doesn't drain the hub's HYDROGEN.
                Plan p = newShip(w, hub, ShipClass.HAULER);
                if (p != null) return withWhy(p, why);
            }
            default -> { }
        }
        return null;
    }

    /** Upgrades the lowest-level working {@code t} at {@code s}, or null when none can be. */
    static Plan upgradeLowest(World w, Site s, BuildingType t, String why) {
        Building best = null;
        for (Building b : s.buildings)
            if (b.type == t && Construction.whyNotUpgrade(w, s, b) == null && (best == null || b.level < best.level)) best = b;
        if (best == null) return null;
        return costed(new UpgradeBuildingCommand(s.id, best.id), "upgrade " + t + " #" + best.id + " at " + s.id
            + " to L" + (best.level + 1) + " (" + why + ")", s, Construction.upgradeCost(t, best.level + 1).resources(), -1);
    }

    static boolean hasYard(Site hub) {
        return hub.buildings.stream().anyMatch(ShipYards::canBuild);
    }

    static Plan withWhy(Plan p, String why) { return new Plan(p.cmd(), p.desc() + " (" + why + ")", p.costSite(), p.expectDelta()); }

    /**
     * GoalPhase runs last in a tick, so once the move is done every goal whose test holds must be
     * achieved, and each goal newly achieved must have said so with exactly one event.
     */
    static void checkGoals(World w, Set<String> before, List<Event> fresh) {
        for (Goal g : GoalCatalog.all()) {
            boolean holds = g.predicate().test(w), got = w.goals.achieved.contains(g.id());
            if (holds && !got) violation("goal " + g.id() + " holds at t" + w.tick + " but is not achieved");
            if (before.contains(g.id()) && !got) violation("goal " + g.id() + " was un-achieved at t" + w.tick);
            if (got && !before.contains(g.id())) {
                long n = fresh.stream().filter(e -> e.kind() == EventKind.GOAL_ACHIEVED
                    && e.message().equals("Goal achieved: " + g.name())).count();
                if (n != 1) violation("goal " + g.id() + " achieved at t" + w.tick + " with " + n + " GOAL_ACHIEVED events");
            }
        }
    }

    /** Plan 14: aid is ordered once per game and lands exactly on the day it is due, with one event. */
    static void checkAid(World w, boolean usedBefore, long dueBefore, List<Event> fresh) {
        long landed = fresh.stream().filter(e -> e.kind() == EventKind.AID_ARRIVED).count();
        boolean due = dueBefore != World.NO_AID && dueBefore <= w.tick;
        if (landed != (due ? 1 : 0)) violation("aid due at t" + dueBefore + " landed " + landed + " times at t" + w.tick);
        if (usedBefore && !w.aidUsed) violation("aid became available again at t" + w.tick);
        if (usedBefore && w.aidArrivesTick != World.NO_AID && w.aidArrivesTick != dueBefore)
            violation("a second emergency shipment was ordered at t" + w.tick);
    }

    static Style pickStyle(long seed) {
        String forced = System.getProperty("pt.style");
        if (forced != null) return Style.valueOf(forced.toUpperCase(Locale.ROOT));
        return Style.values()[(int) Long.remainderUnsigned(seed, Style.values().length)];
    }

    static Plan newShip(World w, Site hub, ShipClass c) {
        // Ships cost METAL and COMPONENTS and wait for a free spaceport (Plan 10).
        if (spacecolony.sim.ShipYards.whyNotBuild(w, hub, c) != null) return null;
        String id = "pt-ship-" + (++shipSeq);
        while (w.findShip(id) != null) id = "pt-ship-" + (++shipSeq);
        return costed(new BuildShipCommand(id, c.name().charAt(0) + c.name().substring(1).toLowerCase() + " " + shipSeq, c, hub.id),
            "build " + c + " " + id + " at " + hub.id, hub, c.cost().resources(), -1);
    }

    static Plan build(World w, Site s, BuildingType t, String why) {
        return build(w, s, t, why, SLOTS);
    }

    static Plan build(World w, Site s, BuildingType t, String why, int slots) {
        if (s.buildings.size() >= slots) return null;
        if (Construction.whyNotBuild(w, s, t) != null) return null;
        var spot = Placement.bestSpot(w, s, t);
        if (spot == null) return null;
        return costed(new BuildBuildingCommand(s.id, t, spot.x(), spot.z(), spot.turn()),
            "build " + t + " at " + s.id + " " + spot.x() + "," + spot.z() + " (" + why + ")",
            s, Construction.buildCost(t).resources(), -1);
    }

    static Plan plain(Command c, String desc) { return new Plan(c, desc, null, null); }

    static Plan costed(Command c, String desc, Site s, Map<Resource, Double> amounts, int sign) {
        Map<Resource, Double> d = new EnumMap<>(Resource.class);
        amounts.forEach((r, v) -> d.put(r, sign * v));
        return new Plan(c, desc, s, d);
    }

    // ---------------------------------------------------------------- checks

    /** Every building stands on legal land, clear of the others (Plan 15). */
    static void checkLand(String at, World w, Site s) {
        for (Building b : s.buildings) {
            if (!b.isPlaced()) { violation(at + " building #" + b.id + " " + b.type + " has no place"); continue; }
            var others = s.buildings.stream().filter(o -> o != b).toList();
            String why = Placement.whyNot(Placement.land(w, s), others, b.type, b.x, b.z, b.turn);
            if (why != null) violation(at + " building #" + b.id + " " + b.type + " at " + b.x + "," + b.z + ": " + why);
        }
    }

    static final Map<String, Integer> lastPop = new HashMap<>();

    static void checkInvariants(World w) {
        if (!Double.isFinite(w.credits)) violation("credits not finite: " + w.credits);
        Set<String> siteIds = new HashSet<>();
        for (Body b : w.bodies) {
            for (Site s : b.sites) {
                String at = s.id + "@t" + w.tick;
                if (!siteIds.add(s.id)) violation("duplicate site id " + s.id);
                if (!s.bodyId.equals(b.id)) violation(at + " bodyId " + s.bodyId + " but listed under " + b.id);
                if (s.population < 0) violation(at + " population " + s.population);
                // Losing housing (a damaged or demolished habitat) can leave population over the cap; the game
                // only stops growth there, so the bug is population growing while already at or over the cap.
                Integer prevPop = lastPop.put(s.id, s.population);
                if (s.population > s.populationCap && prevPop != null && s.population > prevPop)
                    violation(at + " population grew " + prevPop + "->" + s.population + " over cap " + s.populationCap);
                double ceil = TechEffects.moraleCeiling(w.tech);
                if (!(s.morale >= -EPS && s.morale <= ceil + EPS)) violation(at + " morale " + s.morale + " outside 0.." + ceil);
                for (var e : s.stockpile.entrySet()) {
                    double v = e.getValue(), cap = s.stockpileCap.getOrDefault(e.getKey(), 1000.0);
                    if (!Double.isFinite(v) || v < -EPS) violation(at + " " + e.getKey() + " = " + v);
                    if (v > cap + 1e-3) violation(at + " " + e.getKey() + " " + v + " over cap " + cap);
                }
                checkPlantingReserve(at, s);
                checkLand(at, w, s);
                Set<Integer> ids = new HashSet<>();
                for (Building bl : s.buildings) {
                    if (!ids.add(bl.id)) violation(at + " duplicate building id " + bl.id);
                    if (bl.level < 0 || bl.level > Construction.MAX_LEVEL) violation(at + " building #" + bl.id + " level " + bl.level);
                    if (bl.daysLeft < 0) violation(at + " building #" + bl.id + " daysLeft " + bl.daysLeft);
                    if (bl.level == 0 && !bl.isUnderConstruction()) violation(at + " level-0 " + bl.type + " #" + bl.id + " not under construction");
                }
            }
        }
        Set<String> shipIds = new HashSet<>();
        for (Ship s : w.ships) {
            String at = s.id + "@t" + w.tick;
            if (!shipIds.add(s.id)) violation("duplicate ship id " + s.id);
            if (!Double.isFinite(s.fuelValue()) || s.fuelValue() < -EPS) violation(at + " fuel " + s.fuelValue());
            if (s.shipClass.tankCap() > 0 && s.fuelValue() > s.shipClass.tankCap() + EPS && s.state == ShipState.IN_TRANSIT)
                violation(at + " fuel " + s.fuelValue() + " over tank " + s.shipClass.tankCap());
            for (var e : s.cargo.entrySet())
                if (!Double.isFinite(e.getValue()) || e.getValue() < -EPS) violation(at + " cargo " + e.getKey() + " = " + e.getValue());
            if (s.cargoMass() > s.shipClass.cargoCap() + 1e-3) violation(at + " cargo " + s.cargoMass() + " over cap " + s.shipClass.cargoCap());
            switch (s.state) {
                case IN_TRANSIT -> {
                    if (s.transit == null) violation(at + " IN_TRANSIT with no transit");
                    else if (s.transit.arrivalTick() != Transit.PENDING_ARRIVAL_TICK && s.transit.arrivalTick() < w.tick)
                        violation(at + " still in transit past arrival tick " + s.transit.arrivalTick());
                }
                case IDLE, LOADING, UNLOADING -> {
                    boolean docked = s.currentSiteId != null && w.findSite(s.currentSiteId) != null;
                    boolean orbit = s.orbitingBodyId != null && w.findBody(s.orbitingBodyId) != null;
                    if (!docked && !orbit) violation(at + " " + s.state + " but neither docked nor in orbit (site=" + s.currentSiteId + ", orbit=" + s.orbitingBodyId + ")");
                    if (s.state == ShipState.LOADING && s.transit == null) violation(at + " LOADING with no transit");
                }
            }
            // Plan 13: a route ship leaves home with its way back covered, and waits only while loading.
            if (s.route != null && s.state == ShipState.IN_TRANSIT && s.routeLeg == Route.Leg.OUTBOUND
                    && s.transit != null && s.transit.departureTick() == w.tick) {
                double back = TransitPhase.estimateFuelBodies(w, s.shipClass, Route.mass(s.route.inbound()),
                    w.findSite(s.route.awaySiteId()).bodyId, w.findSite(s.route.homeSiteId()).bodyId, s.transit.arrivalTick());
                if (s.fuelValue() + 1e-6 < back) violation(at + " left home with " + s.fuelValue() + " fuel, needs " + back + " to return");
            }
            if (s.fuelWaitDays > 0 && (s.route == null || s.state != ShipState.LOADING))
                violation(at + " waiting for fuel while " + s.state + " (route " + s.route + ")");
            if (s.route != null) {
                Set<String> ends = Set.of(s.route.homeSiteId(), s.route.awaySiteId());
                if (s.state == ShipState.IN_TRANSIT) {
                    if (s.transit != null && !ends.contains(s.transit.destSiteId()))
                        violation(at + " on route " + ends + " but flying to " + s.transit.destSiteId());
                } else if (s.currentSiteId == null || !ends.contains(s.currentSiteId)) {
                    violation(at + " on route " + ends + " but at " + s.currentSiteId + " (orbit " + s.orbitingBodyId + ")");
                }
            }
        }
        if (w.tech.activeId != null && w.tech.researched.contains(w.tech.activeId))
            violation("active research " + w.tech.activeId + " already researched");
        if (w.tech.accumulatedPoints < -EPS || !Double.isFinite(w.tech.accumulatedPoints))
            violation("research points " + w.tech.accumulatedPoints);
        for (Body b : w.bodies)
            if (!b.sites.isEmpty() && !w.isSurveyed(b.id)) violation("settled body " + b.id + " not surveyed");
    }

    /** Plan 13: a fuel plant that burned BIOMASS left the farms (as they stood that morning) their reserve. */
    static void checkPlantingReserve(String at, Site s) {
        if (s.lastDay == null) return;
        double burned = 0, shipped = 0, reserve = 0;
        for (var o : s.lastDay.buildings()) {
            if (o.type() == BuildingType.FARM) reserve += BuildingCatalog.FARM_RESERVE_DAYS * BuildingCatalog.FARM_BIOMASS * o.level();
            if (o.type() == BuildingType.FUEL_PLANT)
                for (var l : s.lastDay.linesOf(o.index())) if (l.resource() == Resource.BIOMASS) burned -= l.amount();
        }
        for (var l : s.lastDay.lines())
            if (l.resource() == Resource.BIOMASS && l.source() instanceof spacecolony.sim.economy.FlowSource.Shipping) shipped += l.amount();
        // A strike lands after the plant has run and can burn part of the reserve.
        for (Event e : engine.world().recentEvents)
            if (e.kind() == EventKind.METEOR_STRIKE && e.tick() >= engine.world().tick - 1 && s.id.equals(e.siteId())) return;
        double left = stock(s, Resource.BIOMASS) - Math.min(0, shipped);
        if (burned > EPS && left < reserve - 1e-6)
            violation(at + " fuel plant left " + left + " BIOMASS, farms need " + reserve);
    }

    static void checkSaveRoundTrip(String json) {
        try {
            String again = SaveFile.toJson(SaveFile.fromJson(json));
            if (!again.equals(json)) violation("save round trip changed the world: " + firstDiff(json, again));
        } catch (Exception e) {
            violation("save round trip threw: " + stack(e));
        }
    }

    /** Replays the move headlessly from the pre-move save; the UI must not change the outcome. */
    static void checkShadow(String json0, Plan plan, String json1) {
        try {
            World with = SaveFile.fromJson(json0);
            Simulator sim = new Simulator();
            if (plan != null) sim.enqueue(plan.cmd);
            sim.advance(with);
            String shadow = SaveFile.toJson(with);
            if (!shadow.equals(json1)) violation("headless replay differs from the live game: " + firstDiff(shadow, json1));
            if (plan != null && plan.costSite != null) {
                // Measure right after the command phase: once production runs, the building's own flows
                // (a demolished refinery's metal) and stock-limited consumers (a factory fed by a refund) blur it.
                World before = SaveFile.fromJson(json0), after = SaveFile.fromJson(json0);
                CommandPhase.drain(after, new ArrayDeque<>(List.of(plan.cmd)));
                Site a = after.findSite(plan.costSite.id), b = before.findSite(plan.costSite.id);
                for (var e : plan.expectDelta.entrySet()) {
                    Resource r = e.getKey();
                    double va = a.stockpile.getOrDefault(r, 0.0), vb = b.stockpile.getOrDefault(r, 0.0);
                    double cap = a.stockpileCap.getOrDefault(r, 1000.0);
                    if (va > cap - 1 || vb > cap - 1) continue; // clipped at the cap, can't compare
                    double got = va - vb;
                    if (Math.abs(got - e.getValue()) > 1e-6)
                        violation("conservation: " + plan.desc + " changed " + r + " by " + fmt(got) + ", expected " + fmt(e.getValue()));
                }
            }
        } catch (Exception e) {
            violation("headless replay threw: " + stack(e));
        }
    }

    static void checkPaint() {
        try {
            int wd = Math.max(1, frame.getRootPane().getWidth()), ht = Math.max(1, frame.getRootPane().getHeight());
            BufferedImage img = new BufferedImage(wd, ht, BufferedImage.TYPE_INT_ARGB);
            var g = img.createGraphics();
            frame.getRootPane().paint(g);
            g.dispose();
        } catch (Exception e) {
            violation("painting the frame threw: " + stack(e));
        }
    }

    static void checkCollapse(World w) {
        int pop = allSites(w).stream().mapToInt(s -> s.population).sum();
        deadMoves = pop == 0 ? deadMoves + 1 : 0;
        // A colony that settles down mostly ticks; move on so every style gets played.
        boolean settled = w.tick >= SEED_DAYS;
        if (deadMoves >= 30 || settled) {
            log((settled ? "SURVIVED" : "COLLAPSE") + " seed=" + seed + " style=" + style + " at tick " + w.tick
                + " goals=" + goalSummary(w) + "; starting a new seed");
            seed = new Random().nextLong() & 0xffffffffL;
            rng = new Random(seed ^ 0x5eedL);
            style = pickStyle(seed);
            deadMoves = 0;
            engine.reset(WorldGenerator.generate(seed));
            log("START seed=" + seed + " style=" + style + " (restart)");
        }
    }

    // ---------------------------------------------------------------- helpers

    static List<Event> newEvents(List<Event> before, Collection<Event> after) {
        List<Event> out = new ArrayList<>(after);
        // recentEvents is a bounded deque: drop the prefix we had already seen.
        int overlap = 0;
        for (int k = Math.min(before.size(), out.size()); k > 0; k--) {
            if (before.subList(before.size() - k, before.size()).equals(out.subList(0, k))) { overlap = k; break; }
        }
        return out.subList(overlap, out.size());
    }

    static List<Site> allSites(World w) {
        List<Site> out = new ArrayList<>();
        for (Body b : w.bodies) out.addAll(b.sites);
        return out;
    }

    static List<Tech> sortedTechs() {
        List<Tech> ts = new ArrayList<>(TechCatalog.all());
        ts.sort(Comparator.comparingInt(TechAvailability::tier).thenComparingLong(Tech::researchCost).thenComparing(Tech::id));
        return ts;
    }

    static int count(Site s, BuildingType t) { return (int) s.buildings.stream().filter(b -> b.type == t).count(); }
    static int underway(Site s, BuildingType t) { return (int) s.buildings.stream().filter(b -> b.type == t && b.isUnderConstruction()).count(); }
    static double stock(Site s, Resource r) { return s.stockpile.getOrDefault(r, 0.0); }
    static String bodyOf(World w, String siteId) { Site s = siteId == null ? null : w.findSite(siteId); return s == null ? null : s.bodyId; }

    static void put(Map<Resource, Double> m, Site s, Resource r, double want) {
        double v = Math.floor(Math.min(want, stock(s, r) * 0.3));
        if (v >= 1) m.put(r, v);
    }

    static String firstDiff(String a, String b) {
        int i = 0;
        while (i < a.length() && i < b.length() && a.charAt(i) == b.charAt(i)) i++;
        int from = Math.max(0, i - 80);
        return "at char " + i + ": ..." + a.substring(from, Math.min(a.length(), i + 80)) + " ||| ..." + b.substring(from, Math.min(b.length(), i + 80));
    }

    static String fmt(double d) { return String.format("%.4f", d); }

    static String stack(Throwable e) {
        StringWriter sw = new StringWriter();
        e.printStackTrace(new PrintWriter(sw));
        String s = sw.toString().replace('\n', ' ').replace('\t', ' ');
        return s.length() > 1500 ? s.substring(0, 1500) : s;
    }

    static void drainUncaught() {
        synchronized (uncaught) {
            for (String u : uncaught) violation("uncaught exception " + u);
            uncaught.clear();
        }
    }

    static void violation(String msg) {
        String line = Instant.now() + " VIOLATION seed=" + seed + " move=" + move + " " + msg;
        System.out.println(line);
        System.out.flush();
        try {
            Files.writeString(runDir.resolve("violations.log"), line + "\n", StandardOpenOption.APPEND);
        } catch (Exception ignored) {}
    }

    static void log(String msg) {
        System.out.println(Instant.now() + " " + msg);
        System.out.flush();
    }
}
