package spacecolony.save;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import spacecolony.sim.Body;
import spacecolony.sim.Building;
import spacecolony.sim.Event;
import spacecolony.sim.GoalState;
import spacecolony.sim.Placement;
import spacecolony.sim.Resource;
import spacecolony.sim.Road;
import spacecolony.sim.Route;
import spacecolony.sim.Workforce;
import spacecolony.sim.BuildingType;
import spacecolony.sim.EventKind;
import spacecolony.sim.EventSeverity;
import spacecolony.sim.Ship;
import spacecolony.sim.ShipClass;
import spacecolony.sim.ShipState;
import spacecolony.sim.Site;
import spacecolony.sim.Transit;
import spacecolony.sim.World;
import spacecolony.sim.phases.TransitPhase;
import spacecolony.world.WorldGenerator;

/** Save/load entry points. Schema version 11. */
public final class SaveFile {
    /**
     * v2 (Plan 6) adds randomEventsEnabled, ship orbitingBodyId and transit destBodyId.
     * v3 (Plan 8) adds building id and daysLeft.
     * v4 (Plan 9) adds surveyedBodies and transit originBodyId.
     * v5 (Plan 11) adds building offlineDays, damagedBy and damagedTick, and site dustDays and dustFactor.
     * v6 (Plan 10) renames FUEL to HYDROGEN, adds SYNFUEL, replaces ship fuel with a per-fuel tank,
     * and adds ship buildDaysLeft and yardBuildingId (state BUILDING).
     * v7 (Plan 12) adds ship supply routes (route, routeLeg, routeHalt, tripsCompleted,
     * loadingDays), site supplyWarned and goal tallies.
     * v8 (Plan 13) adds ship fuelWaitDays; a route halted for fuel in a v7 save starts loading again.
     * v9 (Plan 14) adds aidArrivesTick, aidUsed and site stuckDays.
     * v10 (Plan 15) adds building x, z and turn; older buildings are found a spot.
     * v11 (Plan 16) adds chapter, steadyDays and building priority. In older games space is already
     * open: shipyards become spaceports and the techs that unlock buildings are known.
     */
    public static final int SCHEMA_VERSION = 11;
    /** Oldest schema {@link #fromJson} still reads; v1 files load with the v2 defaults. */
    public static final int MIN_READABLE_VERSION = 1;
    private SaveFile() {}

    // ===== SAVE =====

    /** Serialise {@code w} to the current envelope (same text {@link #save} writes). */
    public static String toJson(World w) { return JsonWriter.write(buildEnvelope(w)); }

    public static void save(World w, Path file) throws IOException {
        writeJson(toJson(w), file);
    }

    /**
     * The atomic-write half of {@link #save}: writes {@code json} beside {@code file} and moves
     * it into place. Lets a caller snapshot on the EDT and write on a worker.
     */
    public static void writeJson(String json, Path file) throws IOException {
        Path parent = file.toAbsolutePath().getParent();
        if (parent != null) Files.createDirectories(parent);
        Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
        try {
            Files.writeString(tmp, json);
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            try { Files.deleteIfExists(tmp); } catch (IOException ignore) {}
            throw e;
        }
    }

    private static JsonValue buildEnvelope(World w) {
        Map<String, JsonValue> root = new LinkedHashMap<>();
        root.put("schemaVersion", num(SCHEMA_VERSION));
        root.put("seed",          num(w.seed));
        root.put("tick",          num(w.tick));
        root.put("credits",       num(w.credits));
        root.put("randomEventsEnabled", new JsonValue.JsonBool(w.randomEventsEnabled));
        root.put("aidArrivesTick", num(w.aidArrivesTick));
        root.put("aidUsed", new JsonValue.JsonBool(w.aidUsed));
        root.put("chapter", str(w.chapter.name()));
        root.put("steadyDays", num(w.steadyDays));
        root.put("surveyedBodies", buildSurveyed(w));
        root.put("bodies",        buildBodies(w));
        root.put("ships",         buildShips(w));
        root.put("tech",          buildTech(w));
        root.put("goals",         buildGoals(w));
        root.put("events",        buildEvents(w));
        return new JsonValue.JsonObject(root);
    }

    private static JsonValue buildSurveyed(World w) {
        List<JsonValue> out = new ArrayList<>();
        for (String id : new TreeSet<>(w.surveyedBodies)) out.add(str(id));
        return new JsonValue.JsonArray(out);
    }

    private static JsonValue buildBodies(World w) {
        List<JsonValue> out = new ArrayList<>();
        for (Body b : w.bodies) {
            if (b.sites.isEmpty()) continue;  // only persist bodies with player sites
            Map<String, JsonValue> body = new LinkedHashMap<>();
            body.put("id", str(b.id));
            List<JsonValue> sites = new ArrayList<>();
            for (Site s : b.sites) sites.add(buildSite(s));
            body.put("sites", new JsonValue.JsonArray(sites));
            out.add(new JsonValue.JsonObject(body));
        }
        return new JsonValue.JsonArray(out);
    }

    private static JsonValue buildSite(Site s) {
        Map<String, JsonValue> o = new LinkedHashMap<>();
        o.put("id", str(s.id));
        o.put("name", str(s.name));
        o.put("lat", num(Double.toString(s.lat)));
        o.put("lon", num(Double.toString(s.lon)));
        o.put("siteBase", num(s.siteBase));
        o.put("population", num(s.population));
        o.put("populationCap", num(s.populationCap));
        o.put("morale", num(Double.toString(s.morale)));
        o.put("stockpile",    resourceMap(s.stockpile));
        o.put("stockpileCap", resourceMap(s.stockpileCap));
        o.put("dustDays", num(s.dustDays));
        o.put("dustFactor", num(Double.toString(s.dustFactor)));
        List<JsonValue> warned = new ArrayList<>();
        for (Resource r : s.supplyWarned) warned.add(str(r.name()));
        o.put("supplyWarned", new JsonValue.JsonArray(warned));
        o.put("stuckDays", num(s.stuckDays));
        List<JsonValue> bldgs = new ArrayList<>();
        for (Building b : s.buildings) {
            Map<String, JsonValue> bo = new LinkedHashMap<>();
            bo.put("type", str(b.type.name()));
            bo.put("level", num(b.level));
            bo.put("enabled", new JsonValue.JsonBool(b.enabled));
            bo.put("id", num(b.id));
            bo.put("daysLeft", num(b.daysLeft));
            bo.put("offlineDays", num(b.offlineDays));
            bo.put("x", num(b.x));
            bo.put("z", num(b.z));
            bo.put("turn", num(b.turn));
            bo.put("priority", str(b.priority.name()));
            if (b.damagedBy != null) {
                bo.put("damagedBy", str(b.damagedBy.name()));
                bo.put("damagedTick", num(b.damagedTick));
            }
            bldgs.add(new JsonValue.JsonObject(bo));
        }
        o.put("buildings", new JsonValue.JsonArray(bldgs));
        return new JsonValue.JsonObject(o);
    }

    private static JsonValue buildShips(World w) {
        List<JsonValue> out = new ArrayList<>();
        for (Ship s : w.ships) {
            Map<String, JsonValue> o = new LinkedHashMap<>();
            o.put("id", str(s.id));
            o.put("name", str(s.name));
            o.put("class", str(s.shipClass.name()));
            o.put("state", str(s.state.name()));
            o.put("currentSiteId", optStr(s.currentSiteId));
            o.put("orbitingBodyId", optStr(s.orbitingBodyId));
            o.put("tank", resourceMap(s.tank));
            if (s.state == ShipState.BUILDING) {
                o.put("buildDaysLeft", num(s.buildDaysLeft));
                o.put("yardBuildingId", num(s.yardBuildingId));
            }
            o.put("cargo", resourceMap(s.cargo));
            if (s.route != null) {
                Map<String, JsonValue> r = new LinkedHashMap<>();
                r.put("homeSiteId", str(s.route.homeSiteId()));
                r.put("awaySiteId", str(s.route.awaySiteId()));
                r.put("outbound", resourceMap(s.route.outbound()));
                r.put("inbound", resourceMap(s.route.inbound()));
                r.put("leave", str(s.route.leave().name()));
                o.put("route", new JsonValue.JsonObject(r));
                o.put("routeLeg", str(s.routeLeg.name()));
                o.put("routeHalt", optStr(s.routeHalt));
                o.put("tripsCompleted", num(s.tripsCompleted));
                o.put("loadingDays", num(s.loadingDays));
                o.put("fuelWaitDays", num(s.fuelWaitDays));
            }
            if (s.transit != null) {
                Map<String, JsonValue> t = new LinkedHashMap<>();
                t.put("originSiteId", optStr(s.transit.originSiteId()));
                t.put("originBodyId", optStr(s.transit.originBodyId()));
                t.put("destSiteId",   optStr(s.transit.destSiteId()));
                t.put("destBodyId",   optStr(s.transit.destBodyId()));
                t.put("departureTick", num(s.transit.departureTick()));
                t.put("arrivalTick",   num(s.transit.arrivalTick()));
                t.put("cargoSnapshot", resourceMap(s.transit.cargoSnapshot()));
                o.put("transit", new JsonValue.JsonObject(t));
            } else {
                o.put("transit", new JsonValue.JsonNull());
            }
            out.add(new JsonValue.JsonObject(o));
        }
        return new JsonValue.JsonArray(out);
    }

    private static JsonValue buildTech(World w) {
        Map<String, JsonValue> o = new LinkedHashMap<>();
        List<JsonValue> rs = new ArrayList<>();
        // Sort for deterministic output.
        for (String id : new TreeSet<>(w.tech.researched)) rs.add(str(id));
        o.put("researched", new JsonValue.JsonArray(rs));
        o.put("activeId", w.tech.activeId == null ? new JsonValue.JsonNull() : str(w.tech.activeId));
        o.put("accumulatedPoints", num(Double.toString(w.tech.accumulatedPoints)));
        return new JsonValue.JsonObject(o);
    }

    private static JsonValue buildGoals(World w) {
        Map<String, JsonValue> o = new LinkedHashMap<>();
        List<JsonValue> as = new ArrayList<>();
        for (String id : new TreeSet<>(w.goals.achieved)) as.add(str(id));
        o.put("achieved", new JsonValue.JsonArray(as));
        Map<String, JsonValue> t = new LinkedHashMap<>();
        w.goals.tallies.forEach((k, v) -> t.put(k, num(v)));
        o.put("tallies", new JsonValue.JsonObject(t));
        return new JsonValue.JsonObject(o);
    }

    private static JsonValue buildEvents(World w) {
        List<JsonValue> out = new ArrayList<>();
        for (Event e : w.recentEvents) {
            Map<String, JsonValue> o = new LinkedHashMap<>();
            o.put("tick", num(e.tick()));
            o.put("severity", str(e.severity().name()));
            o.put("kind", str(e.kind().name()));
            o.put("message", str(e.message()));
            o.put("bodyId", e.bodyId() == null ? new JsonValue.JsonNull() : str(e.bodyId()));
            o.put("siteId", e.siteId() == null ? new JsonValue.JsonNull() : str(e.siteId()));
            o.put("shipId", e.shipId() == null ? new JsonValue.JsonNull() : str(e.shipId()));
            out.add(new JsonValue.JsonObject(o));
        }
        return new JsonValue.JsonArray(out);
    }

    private static JsonValue resourceMap(Map<Resource, Double> map) {
        Map<String, JsonValue> o = new LinkedHashMap<>();
        // Stable iteration via Resource enum ordinal.
        for (Resource r : Resource.values()) {
            Double v = map.get(r);
            if (v == null) continue;
            o.put(r.name(), num(Double.toString(v)));
        }
        return new JsonValue.JsonObject(o);
    }

    // ===== LOAD =====

    public static World load(Path file) throws IOException, IncompatibleSaveException {
        return fromJson(Files.readString(file));
    }

    /**
     * Parse a schema v1 or v2 envelope; v1 fields missing from v2 take their defaults.
     * Throws {@link JsonParseException} on malformed text.
     */
    public static World fromJson(String text) throws IncompatibleSaveException {
        JsonValue.JsonObject root = (JsonValue.JsonObject) JsonReader.parse(text);
        int version = (int) ((JsonValue.JsonNumber) root.values().get("schemaVersion")).asLong();
        if (version < MIN_READABLE_VERSION || version > SCHEMA_VERSION)
            throw new IncompatibleSaveException(version, SCHEMA_VERSION);

        long seed = ((JsonValue.JsonNumber) root.values().get("seed")).asLong();
        World w = WorldGenerator.generate(seed);
        w.tick = ((JsonValue.JsonNumber) root.values().get("tick")).asLong();
        w.credits = ((JsonValue.JsonNumber) root.values().get("credits")).asLong();
        w.randomEventsEnabled = !(root.values().get("randomEventsEnabled") instanceof JsonValue.JsonBool jb)
            || jb.value();
        // Before v9 there was no aid: an older game still has its shipment to come.
        if (root.values().get("aidArrivesTick") instanceof JsonValue.JsonNumber at) w.aidArrivesTick = at.asLong();
        w.aidUsed = root.values().get("aidUsed") instanceof JsonValue.JsonBool au && au.value();

        // Geometry comes from the seed, but player-placed sites come from the file.
        // Wipe the generated sites (including the Earth Hub) so the file is authoritative.
        for (Body b : w.bodies) b.sites.clear();
        for (JsonValue bv : ((JsonValue.JsonArray) root.values().get("bodies")).values()) {
            JsonValue.JsonObject bo = (JsonValue.JsonObject) bv;
            String bodyId = ((JsonValue.JsonString) bo.values().get("id")).value();
            Body body = w.findBody(bodyId);
            if (body == null) continue; // body removed from layout — skip
            for (JsonValue sv : ((JsonValue.JsonArray) bo.values().get("sites")).values()) {
                body.sites.add(loadSite(bodyId, (JsonValue.JsonObject) sv, version));
            }
        }

        w.chapter = root.values().get("chapter") instanceof JsonValue.JsonString ch
            ? Road.Chapter.valueOf(ch.value()) : Road.Chapter.OPEN;
        w.steadyDays = root.values().get("steadyDays") instanceof JsonValue.JsonNumber sd ? (int) sd.asLong() : 0;

        // Before v10 buildings had no positions, and a spaceport needs more room than the shipyard it was.
        for (Body b : w.bodies) for (Site s : b.sites) if (version < 11 || uprooted(w, s)) settle(w, s);

        // Before v4 there were no surveys: every settled body counts as surveyed.
        w.surveyedBodies.clear();
        if (root.values().get("surveyedBodies") instanceof JsonValue.JsonArray sa) {
            for (JsonValue v : sa.values()) w.surveyedBodies.add(((JsonValue.JsonString) v).value());
        } else {
            for (Body b : w.bodies) if (!b.sites.isEmpty()) w.surveyedBodies.add(b.id);
        }

        w.ships.clear();
        for (JsonValue sv : ((JsonValue.JsonArray) root.values().get("ships")).values()) {
            w.ships.add(loadShip((JsonValue.JsonObject) sv));
        }
        // Before v8 a route short of fuel halted until resumed; now its ship waits and leaves by itself.
        if (version < 8) {
            for (Ship s : w.ships) {
                if (s.route == null || s.routeHalt == null || s.state != ShipState.IDLE
                    || !s.route.loadAt(s.routeLeg).equals(s.currentSiteId)) continue;
                s.routeHalt = null;
                TransitPhase.startLoading(w, s);
            }
        }

        JsonValue.JsonObject tech = (JsonValue.JsonObject) root.values().get("tech");
        for (JsonValue v : ((JsonValue.JsonArray) tech.values().get("researched")).values()) {
            w.tech.researched.add(((JsonValue.JsonString) v).value());
        }
        // Plan 16 counts techs; what an older game had learnt before it was given the five below.
        int learnt = w.tech.researched.size();
        if (version < 11) for (String id : List.of("metalworking", "manufacturing", "fuel-chemistry", "rocketry", "orbital-launch"))
            w.tech.researched.add(id);
        JsonValue activeId = tech.values().get("activeId");
        w.tech.activeId = activeId instanceof JsonValue.JsonString jsa ? jsa.value() : null;
        w.tech.accumulatedPoints = ((JsonValue.JsonNumber) tech.values().get("accumulatedPoints")).asDouble();

        JsonValue.JsonObject goals = (JsonValue.JsonObject) root.values().get("goals");
        for (JsonValue v : ((JsonValue.JsonArray) goals.values().get("achieved")).values()) {
            w.goals.achieved.add(((JsonValue.JsonString) v).value());
        }
        if (version < 11) w.goals.achieved.add("first-launch"); // it flew before anyone counted
        if (goals.values().get("tallies") instanceof JsonValue.JsonObject tallies) {
            tallies.values().forEach((k, v) -> {
                if (v instanceof JsonValue.JsonNumber n) w.goals.tallies.put(k, n.asLong());
            });
        }
        if (version < 11 && learnt > 0) w.goals.tallies.put(GoalState.TECHS, (long) learnt);

        for (JsonValue ev : ((JsonValue.JsonArray) root.values().get("events")).values()) {
            w.emit(loadEvent((JsonValue.JsonObject) ev));
        }

        return w;
    }

    private static boolean uprooted(World w, Site s) {
        var land = Placement.land(w, s);
        return s.buildings.stream().anyMatch(b -> b.isPlaced() && !Placement.holds(land, b));
    }

    /**
     * Finds a spot for every building with none, or whose ground is no longer level. A town that grew over the ground a spaceport needs
     * is laid out afresh, biggest first, rather than losing it.
     */
    private static void settle(World w, Site s) {
        var land = Placement.land(w, s);
        for (Building b : s.buildings) if (b.isPlaced() && !Placement.holds(land, b)) b.x = b.z = -1;
        Placement.placeAll(w, s);
        if (s.buildings.stream().allMatch(Building::isPlaced)) return;
        for (Building b : s.buildings) b.x = b.z = -1;
        Placement.placeAll(w, s);
    }

    private static Site loadSite(String bodyId, JsonValue.JsonObject o, int version) {
        String id = ((JsonValue.JsonString) o.values().get("id")).value();
        String name = ((JsonValue.JsonString) o.values().get("name")).value();
        double lat = ((JsonValue.JsonNumber) o.values().get("lat")).asDouble();
        double lon = ((JsonValue.JsonNumber) o.values().get("lon")).asDouble();
        int siteBase = (int) ((JsonValue.JsonNumber) o.values().get("siteBase")).asLong();
        Site s = new Site(id, name, bodyId, lat, lon, siteBase);
        s.population = (int) ((JsonValue.JsonNumber) o.values().get("population")).asLong();
        s.populationCap = (int) ((JsonValue.JsonNumber) o.values().get("populationCap")).asLong();
        s.morale = ((JsonValue.JsonNumber) o.values().get("morale")).asDouble();
        loadResourceMap((JsonValue.JsonObject) o.values().get("stockpile"),    s.stockpile);
        loadResourceMap((JsonValue.JsonObject) o.values().get("stockpileCap"), s.stockpileCap);
        if (o.values().get("dustDays") instanceof JsonValue.JsonNumber dd) s.dustDays = (int) dd.asLong();
        if (o.values().get("dustFactor") instanceof JsonValue.JsonNumber df) s.dustFactor = df.asDouble();
        if (o.values().get("supplyWarned") instanceof JsonValue.JsonArray sw) {
            for (JsonValue v : sw.values())
                if (v instanceof JsonValue.JsonString rs) s.supplyWarned.add(Resource.valueOf(rs.value()));
        }
        if (o.values().get("stuckDays") instanceof JsonValue.JsonNumber sd) s.stuckDays = (int) sd.asLong();
        for (JsonValue bv : ((JsonValue.JsonArray) o.values().get("buildings")).values()) {
            JsonValue.JsonObject bo = (JsonValue.JsonObject) bv;
            String typeName = ((JsonValue.JsonString) bo.values().get("type")).value();
            boolean yard = typeName.equals("SHIPYARD"); // before v11
            BuildingType type = yard ? BuildingType.SPACEPORT : BuildingType.valueOf(typeName);
            int level = (int) ((JsonValue.JsonNumber) bo.values().get("level")).asLong();
            Building b = new Building(type, level);
            b.enabled = ((JsonValue.JsonBool) bo.values().get("enabled")).value();
            // Before v3 there were no ids or construction: number the buildings in list order.
            if (bo.values().get("daysLeft") instanceof JsonValue.JsonNumber dl) b.daysLeft = (int) dl.asLong();
            if (bo.values().get("offlineDays") instanceof JsonValue.JsonNumber od) b.offlineDays = (int) od.asLong();
            if (bo.values().get("x") instanceof JsonValue.JsonNumber bx && bo.values().get("z") instanceof JsonValue.JsonNumber bz) {
                b.x = (int) bx.asLong();
                b.z = (int) bz.asLong();
                if (bo.values().get("turn") instanceof JsonValue.JsonNumber q) b.turn = (int) q.asLong() & 3;
            }
            if (yard) {
                // Finished with its stages, at least as fast as it was, and any work on it done.
                int was = b.level + (b.daysLeft > 0 ? 1 : 0);
                b.level = was <= 1 ? 3 : was <= 3 ? 4 : 5;
                b.daysLeft = 0;
                b.x = b.z = -1;
            }
            String prio = optString(bo, "priority");
            if (prio != null) b.priority = Workforce.Priority.valueOf(prio);
            String cause = optString(bo, "damagedBy");
            if (cause != null) {
                b.damagedBy = EventKind.valueOf(cause);
                if (bo.values().get("damagedTick") instanceof JsonValue.JsonNumber dt) b.damagedTick = dt.asLong();
            }
            // Before v5 a disabled power plant was always a one-day outage that cleared itself.
            if (version < 5 && type == BuildingType.POWER_PLANT && !b.enabled) {
                b.enabled = true;
                b.offlineDays = 1;
            }
            if (bo.values().get("id") instanceof JsonValue.JsonNumber idn) {
                b.id = (int) idn.asLong();
                s.buildings.add(b);
            } else {
                s.addBuilding(b);
            }
        }
        return s;
    }

    private static Ship loadShip(JsonValue.JsonObject o) {
        String id = ((JsonValue.JsonString) o.values().get("id")).value();
        String name = ((JsonValue.JsonString) o.values().get("name")).value();
        ShipClass cls = ShipClass.valueOf(((JsonValue.JsonString) o.values().get("class")).value());
        JsonValue currentSiteIdV = o.values().get("currentSiteId");
        String currentSiteId = currentSiteIdV instanceof JsonValue.JsonString jss ? jss.value() : null;
        Ship s = new Ship(id, name, cls, currentSiteId);
        s.orbitingBodyId = optString(o, "orbitingBodyId");
        s.state = ShipState.valueOf(((JsonValue.JsonString) o.values().get("state")).value());
        if (o.values().get("tank") instanceof JsonValue.JsonObject tk) loadResourceMap(tk, s.tank);
        else if (o.values().get("fuel") instanceof JsonValue.JsonNumber f) s.tank.put(Resource.HYDROGEN, f.asDouble()); // before v5
        if (o.values().get("buildDaysLeft") instanceof JsonValue.JsonNumber bd) s.buildDaysLeft = (int) bd.asLong();
        if (o.values().get("yardBuildingId") instanceof JsonValue.JsonNumber yd) s.yardBuildingId = (int) yd.asLong();
        loadResourceMap((JsonValue.JsonObject) o.values().get("cargo"), s.cargo);
        if (o.values().get("route") instanceof JsonValue.JsonObject ro) {
            Map<Resource, Double> out = new EnumMap<>(Resource.class), in = new EnumMap<>(Resource.class);
            loadResourceMap((JsonValue.JsonObject) ro.values().get("outbound"), out);
            loadResourceMap((JsonValue.JsonObject) ro.values().get("inbound"), in);
            s.route = new Route(optString(ro, "homeSiteId"), optString(ro, "awaySiteId"), out, in,
                Route.LeaveRule.valueOf(optString(ro, "leave")));
            String leg = optString(o, "routeLeg");
            if (leg != null) s.routeLeg = Route.Leg.valueOf(leg);
            s.routeHalt = optString(o, "routeHalt");
            if (o.values().get("tripsCompleted") instanceof JsonValue.JsonNumber tc) s.tripsCompleted = (int) tc.asLong();
            if (o.values().get("loadingDays") instanceof JsonValue.JsonNumber ld) s.loadingDays = (int) ld.asLong();
            if (o.values().get("fuelWaitDays") instanceof JsonValue.JsonNumber fw) s.fuelWaitDays = (int) fw.asLong();
        }
        JsonValue tv = o.values().get("transit");
        if (tv instanceof JsonValue.JsonObject to) {
            Map<Resource, Double> snapshot = new EnumMap<>(Resource.class);
            loadResourceMap((JsonValue.JsonObject) to.values().get("cargoSnapshot"), snapshot);
            s.transit = new Transit(
                optString(to, "originSiteId"),
                optString(to, "destSiteId"),
                optString(to, "destBodyId"),
                ((JsonValue.JsonNumber) to.values().get("departureTick")).asLong(),
                ((JsonValue.JsonNumber) to.values().get("arrivalTick")).asLong(),
                snapshot,
                optString(to, "originBodyId"));
        }
        return s;
    }

    private static Event loadEvent(JsonValue.JsonObject o) {
        long tick = ((JsonValue.JsonNumber) o.values().get("tick")).asLong();
        EventSeverity sev = EventSeverity.valueOf(
            ((JsonValue.JsonString) o.values().get("severity")).value());
        EventKind kind = EventKind.valueOf(
            ((JsonValue.JsonString) o.values().get("kind")).value());
        String msg = ((JsonValue.JsonString) o.values().get("message")).value();
        return new Event(tick, sev, kind, msg,
            optString(o, "bodyId"), optString(o, "siteId"), optString(o, "shipId"));
    }

    private static JsonValue optStr(String s) {
        return s == null ? new JsonValue.JsonNull() : str(s);
    }

    private static String optString(JsonValue.JsonObject o, String key) {
        JsonValue v = o.values().get(key);
        return v instanceof JsonValue.JsonString js ? js.value() : null;
    }

    private static void loadResourceMap(JsonValue.JsonObject o, Map<Resource, Double> target) {
        for (Resource r : Resource.values()) {
            JsonValue v = o.values().get(r.name());
            if (v instanceof JsonValue.JsonNumber jn) target.put(r, jn.asDouble());
        }
        // Saves before schema v5 called hydrogen FUEL.
        if (o.values().get("FUEL") instanceof JsonValue.JsonNumber jn && !o.values().containsKey("HYDROGEN"))
            target.put(Resource.HYDROGEN, jn.asDouble());
    }

    // ===== helpers =====

    private static JsonValue str(String s) { return new JsonValue.JsonString(s); }
    private static JsonValue num(long n)   { return new JsonValue.JsonNumber(Long.toString(n)); }
    private static JsonValue num(int n)    { return new JsonValue.JsonNumber(Integer.toString(n)); }
    private static JsonValue num(String n) { return new JsonValue.JsonNumber(n); }
}
