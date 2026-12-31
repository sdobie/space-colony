package spacecolony.ui;

import java.awt.Component;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiPredicate;
import java.util.function.Supplier;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPopupMenu;
import spacecolony.engine.Engine;
import spacecolony.sim.BuildCost;
import spacecolony.sim.Building;
import spacecolony.sim.BuildingCatalog;
import spacecolony.sim.Construction;
import spacecolony.sim.Resource;
import spacecolony.sim.Site;
import spacecolony.sim.Workforce;
import spacecolony.sim.commands.CancelConstructionCommand;
import spacecolony.sim.commands.DemolishBuildingCommand;
import spacecolony.sim.commands.RepairBuildingCommand;
import spacecolony.sim.commands.SetPriorityCommand;
import spacecolony.sim.commands.UpgradeBuildingCommand;
import spacecolony.sim.economy.BuildForecast;

/**
 * What can be done to a building (Plan 8 §5.2): Upgrade, Repair, Cancel construction,
 * who gets workers first, and Demolish, each with its cost or refund. They fill the menu behind each building row's ⋯ button
 * and the selected building's card. Those that can't be used now are disabled, with the reason as
 * their tooltip.
 */
public final class BuildingMenu {
    public static final String UPGRADE = "building.upgrade";
    public static final String REPAIR = "building.repair";
    public static final String CANCEL = "building.cancel";
    public static final String DEMOLISH = "building.demolish";

    public static final String PRIORITY = "building.priority";

    /** Asks before demolishing; tests replace it. */
    static BiPredicate<Component, String> confirm = (parent, message) ->
        JOptionPane.showConfirmDialog(parent, message, "Demolish", JOptionPane.OK_CANCEL_OPTION,
            JOptionPane.WARNING_MESSAGE) == JOptionPane.OK_OPTION;

    private BuildingMenu() {}

    /** One thing to do: {@code whyNot} is null when it can be done now, and {@code tip} may be null. */
    public record Action(String name, String text, String whyNot, String tip, Runnable run) {
        String tooltip() { return whyNot != null ? whyNot : tip; }
    }

    public static JPopupMenu create(Engine engine, Site s, Building b) {
        JPopupMenu menu = new JPopupMenu();
        for (Action a : actions(engine, s, b, menu::getInvoker)) {
            JMenuItem item = new JMenuItem(a.text());
            item.setName(a.name());
            item.setEnabled(a.whyNot() == null);
            item.setToolTipText(a.tooltip());
            item.addActionListener(e -> a.run().run());
            menu.add(item);
        }
        return menu;
    }

    /** {@code parent}: what the demolish question opens over. */
    public static List<Action> actions(Engine engine, Site s, Building b, Supplier<Component> parent) {
        List<Action> out = new ArrayList<>();
        String name = BuildingCatalog.displayName(b.type);
        if (b.level >= 1 && !b.isUnderConstruction()) {
            String text = b.level >= Construction.MAX_LEVEL ? "Upgrade"
                : "Upgrade to L" + (b.level + 1) + " · " + Construction.upgradeCost(b.type, b.level + 1).describe();
            String why = Construction.whyNotUpgrade(engine.world(), s, b);
            out.add(new Action(UPGRADE, text, why, why == null ? upgradePreview(engine, s, b) : null,
                () -> engine.enqueue(new UpgradeBuildingCommand(s.id, b.id))));
        }
        if (!b.enabled) {
            out.add(new Action(REPAIR, "Repair · " + Construction.repairCost(b.type).describe(),
                Construction.whyNotRepair(s, b), null, () -> engine.enqueue(new RepairBuildingCommand(s.id, b.id))));
        }
        if (b.isUnderConstruction()) {
            String what = b.level == 0 ? "Cancel construction" : "Cancel upgrade";
            out.add(new Action(CANCEL, what + " · refund " + BuildCost.describe(Construction.cancelRefund(b)), null, null,
                () -> engine.enqueue(new CancelConstructionCommand(s.id, b.id))));
        } else {
            Map<Resource, Double> refund = Construction.demolishRefund(b);
            if (Workforce.jobs(b.type, b.level) > 0) {
                Workforce.Priority next = b.priority.next();
                out.add(new Action(PRIORITY, "Workers: " + b.priority.label() + " · change to " + next.label(), null,
                    "When people are short, buildings set to First get theirs before Normal, and Last goes without",
                    () -> engine.enqueue(new SetPriorityCommand(s.id, b.id, next))));
            }
            out.add(new Action(DEMOLISH, "Demolish… · refund " + BuildCost.describe(refund),
                Construction.whyNotDemolish(engine.world(), s, b), null, () -> {
                    String msg = "Demolish " + name + " L" + b.level + " at " + s.name + "?\nRefund: "
                        + BuildCost.describe(refund) + "." + lostNote(s, refund) + warningNote(s, b);
                    if (confirm.test(parent.get(), msg)) engine.enqueue(new DemolishBuildingCommand(s.id, b.id));
                }));
        }
        return out;
    }

    /** What the colony would lose for good (Plan 14 §4), set apart by a blank line; "" when nothing. */
    static String warningNote(Site s, Building b) {
        List<String> lines = Construction.demolishWarnings(s, b);
        return lines.isEmpty() ? "" : "\n\n" + String.join("\n", lines);
    }

    /** " 20 METAL would be lost: storage full." when the refund won't fit; "" otherwise. */
    static String lostNote(Site s, Map<Resource, Double> refund) {
        Map<Resource, Double> lost = new EnumMap<>(Resource.class);
        for (var e : refund.entrySet()) {
            double room = s.stockpileCap.getOrDefault(e.getKey(), 1000.0) - s.stockpile.getOrDefault(e.getKey(), 0.0);
            if (e.getValue() > room + 1e-9) lost.put(e.getKey(), e.getValue() - Math.max(0.0, room));
        }
        return lost.isEmpty() ? "" : "\n" + BuildCost.describe(lost) + " would be lost: storage full.";
    }

    /** "FOOD +1.5 a day · power 10.0 made / 12.0 used", from the upgrade forecast. */
    static String upgradePreview(Engine engine, Site s, Building b) {
        BuildForecast f = BuildForecast.ofUpgrade(engine.world(), s, b.id);
        List<String> parts = new ArrayList<>();
        for (Resource r : Resource.values()) {
            if (!r.isStockpileable()) continue;
            double d = f.delta(r);
            if (Math.abs(d) >= 0.05) parts.add(String.format("%s %+.1f a day", r, d));
        }
        parts.addAll(f.facts());
        parts.add(String.format("power %.1f made / %.1f used", f.after().powerMade, f.after().powerUsed));
        return String.join(" · ", parts);
    }
}
