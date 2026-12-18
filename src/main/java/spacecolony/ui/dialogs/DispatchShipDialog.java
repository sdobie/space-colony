package spacecolony.ui.dialogs;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.GridLayout;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JTextField;
import spacecolony.engine.Engine;
import spacecolony.sim.Resource;
import spacecolony.sim.Ship;
import spacecolony.sim.ShipClass;
import spacecolony.sim.Site;
import spacecolony.sim.Route;
import spacecolony.sim.World;
import spacecolony.sim.commands.Command;
import spacecolony.sim.commands.DispatchShipCommand;
import spacecolony.sim.commands.SetRouteCommand;
import spacecolony.sim.commands.StopRouteCommand;
import spacecolony.sim.phases.CommandPhase;
import spacecolony.ui.GameIcons;

public class DispatchShipDialog {
    static final String ROUTE_BOX = "Repeat as a supply route";
    static final String LEAVE_WHEN_FULL = "When the load is aboard";
    static final String LEAVE_AFTER_5 = "After 5 days with what's there";

    public static void show(Component parent, Engine engine, String shipId) {
        Ship ship = engine.world().findShip(shipId);
        if (ship == null) return;
        Map<String, Destination> destinations = destinations(engine.world(), ship);
        if (destinations.isEmpty()) {
            JOptionPane.showMessageDialog(parent, "No destination sites exist yet.");
            return;
        }
        Form form = new Form(engine.world(), ship, destinations);
        // Re-show the form (entries kept) until the cargo fits, the trip is affordable, or the
        // player cancels, so an overfull hold or a fuel shortfall is a popup right here rather
        // than a line in the event strip.
        while (true) {
            int result = JOptionPane.showConfirmDialog(parent, form.panel,
                (ship.route != null ? "Edit route of " : "Dispatch ") + shipId,
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
            if (result != JOptionPane.OK_OPTION) return;
            Outcome o = form.outcome(engine.world());
            if (o.error() != null) {
                JOptionPane.showMessageDialog(parent, o.error(), o.title(), JOptionPane.WARNING_MESSAGE);
                continue;
            }
            for (Command c : o.commands()) engine.enqueue(c);
            return;
        }
    }

    /** What OK does: the commands to send, or a popup title and message to show instead. */
    record Outcome(List<Command> commands, String title, String error) {
        static Outcome send(Command... c) { return new Outcome(List.of(c), null, null); }
        static Outcome refuse(String title, String error) { return new Outcome(List.of(), title, error); }
    }

    /**
     * The dispatch form: destination, a cargo column, and for haulers and tankers a
     * "Repeat as a supply route" box with a "Bring back" column and a leave rule (Plan 12 §5.5).
     */
    static final class Form {
        final JPanel panel = new JPanel(new BorderLayout(0, 6));
        final JComboBox<String> dest;
        final JCheckBox route = new JCheckBox(ROUTE_BOX);
        final JComboBox<String> leave = new JComboBox<>(new String[] {LEAVE_WHEN_FULL, LEAVE_AFTER_5});
        final Map<Resource, JTextField> send = new EnumMap<>(Resource.class);
        final Map<Resource, JTextField> back = new EnumMap<>(Resource.class);
        final JLabel fuelLine = new JLabel(" ");
        private final Ship ship;
        private final Map<String, Destination> destinations;

        Form(World w, Ship ship, Map<String, Destination> destinations) {
            this.ship = ship;
            this.destinations = destinations;
            dest = new JComboBox<>(destinations.keySet().toArray(new String[0]));
            boolean routes = canRoute(ship);
            JPanel top = new JPanel(new GridLayout(0, 2, 4, 4));
            top.add(new JLabel("Destination:"));
            top.add(dest);
            if (routes) {
                top.add(route);
                top.add(new JLabel(""));
                top.add(new JLabel("Leave:"));
                top.add(leave);
            }
            panel.add(top, BorderLayout.NORTH);
            JPanel grid = new JPanel(new GridLayout(0, routes ? 3 : 2, 4, 4));
            if (ship.shipClass.cargoCap() <= 0) {
                grid.add(new JLabel(NO_CARGO_TEXT));
                grid.add(new JLabel(""));
            } else {
                grid.add(new JLabel(""));
                grid.add(new JLabel("Send"));
                if (routes) grid.add(new JLabel("Bring back"));
                for (Resource r : Resource.values()) {
                    if (!r.isStockpileable()) continue;
                    JLabel label = new JLabel(r.name() + ":", GameIcons.resource(r, GameIcons.SMALL), JLabel.LEADING);
                    label.setIconTextGap(6);
                    grid.add(label);
                    JTextField f = new JTextField("0");
                    send.put(r, f);
                    grid.add(f);
                    if (routes) {
                        JTextField b = new JTextField("0");
                        back.put(r, b);
                        grid.add(b);
                    }
                }
            }
            panel.add(grid, BorderLayout.CENTER);
            fuelLine.setForeground(spacecolony.ui.UiColors.FOREGROUND_DIM);
            panel.add(fuelLine, BorderLayout.SOUTH);
            if (ship.route != null) prefill(w, ship.route);
            route.addActionListener(e -> sync(w));
            dest.addActionListener(e -> sync(w));
            sync(w);
        }

        private void prefill(World w, Route r) {
            route.setSelected(true);
            dest.setSelectedItem(r.awaySiteId());
            leave.setSelectedItem(r.leave() == Route.LeaveRule.AFTER_5_DAYS ? LEAVE_AFTER_5 : LEAVE_WHEN_FULL);
            r.outbound().forEach((res, v) -> { if (send.containsKey(res)) send.get(res).setText(fmt(v)); });
            r.inbound().forEach((res, v) -> { if (back.containsKey(res)) back.get(res).setText(fmt(v)); });
        }

        private static String fmt(double v) {
            return v == Math.rint(v) ? Long.toString((long) v) : Double.toString(v);
        }

        /** Enables the route-only parts while the box is ticked, and shows the round trip's fuel. */
        void sync(World w) {
            boolean on = route.isSelected();
            leave.setEnabled(on);
            back.values().forEach(f -> f.setEnabled(on));
            fuelLine.setText(on ? roundTripText(w) : " ");
        }

        private String roundTripText(World w) {
            Destination d = destinations.get((String) dest.getSelectedItem());
            Site home = w.findSite(ship.route != null ? ship.route.homeSiteId() : ship.currentSiteId);
            Site away = d == null || d.siteId() == null ? null : w.findSite(d.siteId());
            if (home == null || away == null || away == home) return "A route runs between two colonies.";
            double est = CommandPhase.roundTripEstimate(w, ship.shipClass, home, away, read(send), read(back));
            return String.format("Round trip fuel ≈%.0f, taken at %s", est, home.name);
        }

        Outcome outcome(World w) {
            Map<Resource, Double> out = read(send);
            Destination d = destinations.get((String) dest.getSelectedItem());
            if (route.isSelected()) {
                if (d == null || d.siteId() == null)
                    return Outcome.refuse("Not a colony", "A supply route runs between two colonies.");
                Map<Resource, Double> in = read(back);
                Route.LeaveRule rule = LEAVE_AFTER_5.equals(leave.getSelectedItem())
                    ? Route.LeaveRule.AFTER_5_DAYS : Route.LeaveRule.WHEN_FULL;
                SetRouteCommand set = new SetRouteCommand(ship.id, d.siteId(), out, in, rule);
                if (ship.route != null) {
                    // Editing: only from home, idle or halted, where the old route can be stopped first.
                    boolean atHome = ship.state == spacecolony.sim.ShipState.IDLE
                        && ship.route.homeSiteId().equals(ship.currentSiteId);
                    if (!atHome) return Outcome.refuse("Not home", EDIT_WHEN_HOME + ".");
                    return Outcome.send(new StopRouteCommand(ship.id), set);
                }
                String why = CommandPhase.whyNotRoute(w, ship, d.siteId(), out, in);
                if (why != null)
                    return Outcome.refuse(why.startsWith("Not enough fuel") ? "Not enough fuel" : "Can't start route",
                        why + ".");
                return Outcome.send(set);
            }
            String overflow = CommandPhase.cargoOverflow(ship, out);
            if (overflow != null) return Outcome.refuse("Too much cargo", overflow + ".");
            String shortfall = fuelShortfall(w, ship, d, out);
            if (shortfall != null)
                return Outcome.refuse("Not enough fuel", shortfall
                    + ".\nCarry less cargo, pick a closer destination, bring hydrogen or synfuel here,"
                    + " or build a Fuel plant.");
            return Outcome.send(d.siteId() != null
                ? new DispatchShipCommand(ship.id, d.siteId(), out)
                : DispatchShipCommand.toBody(ship.id, d.bodyId(), out));
        }

        private static Map<Resource, Double> read(Map<Resource, JTextField> fields) {
            Map<Resource, Double> m = new EnumMap<>(Resource.class);
            for (var entry : fields.entrySet()) {
                String raw = entry.getValue().getText().trim();
                if (raw.isEmpty()) continue;
                try {
                    double v = Double.parseDouble(raw);
                    if (v > 0) m.put(entry.getKey(), v);
                } catch (NumberFormatException ignored) { /* skip bad input */ }
            }
            return m;
        }
    }

    static final String EDIT_WHEN_HOME = "Edit the route when the ship is home";

    /** Haulers and tankers can run supply routes (Plan 12 §5.1). */
    static boolean canRoute(Ship ship) {
        return ship.shipClass == ShipClass.HAULER || ship.shipClass == ShipClass.TANKER;
    }

    /** The fuel rejection the sim would give this dispatch, or null if the trip is affordable. */
    static String fuelShortfall(World w, Ship ship, Destination d, Map<Resource, Double> manifest) {
        String destBodyId = d.bodyId();
        if (d.siteId() != null) {
            Site site = w.findSite(d.siteId());
            if (site == null) return null; // the sim reports this one
            destBodyId = site.bodyId;
        }
        return CommandPhase.fuelShortfall(w, ship, destBodyId, manifest);
    }

    static final String NO_CARGO_TEXT = "Explorers carry no cargo";

    /** Where a combo label sends the ship: a site, or (colonizers and explorers) a body. */
    record Destination(String siteId, String bodyId) {}

    /**
     * Combo labels in order: every site id, then, for a colonizer, "&lt;Body&gt; (unsettled)" for
     * each body without a site, or for an explorer, "&lt;Body&gt; (surveyed)" or "(unsurveyed)"
     * for every body but the one it orbits.
     */
    static Map<String, Destination> destinations(World w, Ship ship) {
        Map<String, Destination> out = new LinkedHashMap<>();
        for (var b : w.bodies)
            for (Site s : b.sites)
                out.put(s.id, new Destination(s.id, null));
        if (ship.shipClass == ShipClass.COLONIZER) {
            for (var b : w.bodies)
                if (b.sites.isEmpty()) out.put(b.name + " (unsettled)", new Destination(null, b.id));
        } else if (ship.shipClass == ShipClass.EXPLORER) {
            for (var b : w.bodies) {
                if (b.id.equals(ship.orbitingBodyId)) continue;
                String tag = w.isSurveyed(b.id) ? " (surveyed)" : " (unsurveyed)";
                out.put(b.name + tag, new Destination(null, b.id));
            }
        }
        return out;
    }
}
