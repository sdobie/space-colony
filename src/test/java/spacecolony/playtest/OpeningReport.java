package spacecolony.playtest;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import spacecolony.sim.BuildingType;
import spacecolony.sim.EventKind;
import spacecolony.sim.Event;
import spacecolony.sim.Resource;
import spacecolony.sim.Road;
import spacecolony.sim.Simulator;
import spacecolony.sim.Site;
import spacecolony.sim.World;
import spacecolony.world.WorldGenerator;

/**
 * Plays many games without a window, by the {@link ContinuousPlayTester}'s script, and says how each
 * style fares on the road to space: how many launch, when, and how many hubs die. Run it with
 * {@code ./gradlew openingReport} (args: seeds, days, styles...; {@code -v} on one seed tells its story).
 */
public final class OpeningReport {
    private OpeningReport() {}

    public static void main(String[] args) {
        int seeds = args.length > 0 ? Integer.parseInt(args[0]) : 100, days = args.length > 1 ? Integer.parseInt(args[1]) : 720;
        boolean tell = Arrays.asList(args).contains("-v");
        List<ContinuousPlayTester.Style> styles = new ArrayList<>();
        for (int i = 2; i < args.length; i++) if (!args[i].equals("-v")) styles.add(ContinuousPlayTester.Style.valueOf(args[i].toUpperCase(java.util.Locale.ROOT)));
        if (styles.isEmpty()) styles.addAll(List.of(ContinuousPlayTester.Style.values()));
        System.out.printf("%d seeds, %d days%n%-14s %8s %6s %6s %6s %8s %8s %6s %7s%n", seeds, days,
            "style", "launched", "ch.1", "ch.2", "launch", "earliest", "latest", "dead", "worlds");
        for (var style : styles) {
            List<Integer> first = new ArrayList<>(), second = new ArrayList<>(), launch = new ArrayList<>();
            int dead = 0, worlds = 0;
            Map<String, Integer> stuckAt = new TreeMap<>();
            for (int i = 0; i < seeds; i++) {
                World w = play(tell && seeds == 1 ? Long.getLong("seed", 7) : 1000L + i * 7919L, style, days, first, second, launch, tell && seeds == 1);
                Site hub = w.findSite(Road.HUB);
                if (tell && seeds > 1 && !Road.spaceOpen(w)) System.out.println("seed " + w.seed + " " + style + " never launched");
                if (hub.population == 0) dead++;
                worlds += (int) w.bodies.stream().filter(b -> !b.sites.isEmpty()).count();
                if (!Road.spaceOpen(w)) for (Road.Step s : Road.steps(w)) if (!s.done()) stuckAt.merge(s.text().replaceAll(" \\(.*", ""), 1, Integer::sum);
            }
            System.out.printf("%-14s %4d/%-4d %5s %6s %6s %8s %8s %6d %7.1f  %s%n", style, launch.size(), seeds, mid(first), mid(second),
                mid(launch), launch.isEmpty() ? "-" : launch.stream().min(Integer::compare).get(),
                launch.isEmpty() ? "-" : launch.stream().max(Integer::compare).get(), dead, worlds / (double) seeds, stuckAt);
        }
    }

    private static String mid(List<Integer> days) {
        return days.isEmpty() ? "-" : String.valueOf(days.stream().sorted().skip(days.size() / 2).findFirst().orElseThrow());
    }

    private static World play(long seed, ContinuousPlayTester.Style style, int days, List<Integer> first, List<Integer> second,
                              List<Integer> launch, boolean tell) {
        ContinuousPlayTester.seed = seed;
        ContinuousPlayTester.style = style;
        ContinuousPlayTester.rng = new Random(seed ^ 0x5eedL);
        World w = WorldGenerator.generate(seed);
        Site hub = w.findSite(Road.HUB);
        Simulator sim = new Simulator();
        while (w.tick < days && hub.population > 0) {
            var plan = ContinuousPlayTester.choose(w);
            if (plan != null) sim.enqueue(plan.cmd());
            Road.Chapter before = w.chapter;
            sim.advance(w);
            if (w.chapter != before) (switch (before) { case FOOTHOLD -> first; case STANDING -> second; default -> launch; }).add((int) w.tick);
            if (!tell) continue;
            if (plan != null) System.out.println(w.tick + " " + plan.desc());
            for (Event e : w.recentEvents) if (e.tick() >= w.tick - 1 && (e.kind() == EventKind.CHAPTER_COMPLETED || e.kind() == EventKind.RESEARCH_COMPLETED))
                System.out.println(w.tick + "   * " + e.message());
            if (w.tick % 20 == 0) {
                StringBuilder sb = new StringBuilder(w.tick + "   pop " + hub.population + "/" + hub.populationCap + " jobs " + spacecolony.sim.Workforce.jobsAt(hub) + " b" + hub.buildings.size() + " steady " + w.steadyDays);
                for (Resource r : Resource.values()) if (r.isStockpileable())
                    sb.append(String.format(" %s %.0f%+.1f", r.name().substring(0, 3), hub.stockpile.getOrDefault(r, 0.0), hub.lastDay.net(r)));
                System.out.println(sb.append(String.format(" pw %.0f/%.0f", hub.lastDay.powerUsed, hub.lastDay.powerMade)));
            }
        }
        return w;
    }
}
