package spacecolony.ui;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Rectangle;
import java.util.List;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.Scrollable;
import javax.swing.ScrollPaneConstants;
import javax.swing.SwingConstants;
import spacecolony.engine.Engine;
import spacecolony.engine.EngineEvent;
import spacecolony.engine.Selection;
import spacecolony.sim.Body;
import spacecolony.sim.BuildCost;
import spacecolony.sim.Building;
import spacecolony.sim.BuildingCatalog;
import spacecolony.sim.BuildingType;
import spacecolony.sim.Construction;
import spacecolony.sim.DeadEnd;
import spacecolony.sim.PopCapBreakdown;
import spacecolony.sim.Fuels;
import spacecolony.sim.Resource;
import spacecolony.sim.ResourceSurvey;
import spacecolony.sim.ShipClass;
import spacecolony.sim.Workforce;
import spacecolony.sim.World;
import spacecolony.sim.Ship;
import spacecolony.sim.ShipState;
import spacecolony.sim.Site;
import spacecolony.sim.TechEffects;
import spacecolony.sim.TechState;
import spacecolony.sim.economy.BuildForecast;
import spacecolony.sim.economy.BuildingOutcome;
import spacecolony.sim.economy.DayReport;
import spacecolony.sim.economy.FlowLine;
import spacecolony.sim.economy.Limit;

public class DetailPanel extends JPanel {
    private final Engine engine;
    private final JPanel content = new WidthTrackingPanel();
    private final SphereMiniRenderer miniRenderer;
    /** Kept across refreshes so open rows stay open as the days tick. */
    private final ResourceLedgerPanel ledger = new ResourceLedgerPanel();
    private String ledgerSiteId;

    public DetailPanel(Engine engine) {
        this.engine = engine;
        setName(TARGET);
        setLayout(new BorderLayout());
        setBackground(UiColors.PANEL_BACKGROUND);
        setBorder(BorderFactory.createMatteBorder(0, 1, 0, 0, UiColors.PANEL_BORDER));
        content.setLayout(new BoxLayout(content, BoxLayout.Y_AXIS));
        content.setOpaque(false);
        content.setBorder(BorderFactory.createEmptyBorder(8, 10, 8, 10));
        JScrollPane scroll = new JScrollPane(content,
            ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED,
            ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.setBorder(null);
        scroll.getViewport().setBackground(UiColors.PANEL_BACKGROUND);
        add(scroll, BorderLayout.CENTER);
        this.miniRenderer = new SphereMiniRenderer(engine);

        engine.addListener(e -> {
            if (e instanceof EngineEvent.SelectionChanged
             || e instanceof EngineEvent.BuildingSelected
             || e instanceof EngineEvent.WorldChanged
             || e instanceof EngineEvent.WorldReplaced) refresh();
            // The selected building's card is near the top: bring it into sight.
            if (e instanceof EngineEvent.BuildingSelected) scroll.getVerticalScrollBar().setValue(0);
        });
        refresh();
    }

    private void refresh() {
        content.removeAll();
        Selection sel = engine.selection();
        switch (sel.kind()) {
            case BODY -> renderBody(engine.world().findBody(sel.id()));
            case SITE -> renderSite(engine.world().findSite(sel.id()));
            case SHIP -> renderShip(engine.world().findShip(sel.id()));
            case NONE -> renderNone();
        }
        content.revalidate();
        content.repaint();
    }

    private void renderNone() {
        addLabel("(No selection)", UiColors.FOREGROUND_DIM);
    }

    private void renderBody(Body b) {
        if (b == null) { renderNone(); return; }
        addLabel(b.name, UiColors.FOREGROUND);
        addLabel(b.type.name() + "  ·  " + b.sites.size() + " site(s)", UiColors.FOREGROUND_DIM);
        miniRenderer.setBody(b);
        JPanel wrap = new JPanel(new FlowLayout(FlowLayout.LEFT)) {
            // Never taller than the globe, so the Resources rows sit right under it.
            @Override public Dimension getMaximumSize() {
                return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
            }
        };
        wrap.setOpaque(false);
        wrap.setAlignmentX(LEFT_ALIGNMENT);
        wrap.add(miniRenderer);
        content.add(wrap);
        JButton open = new JButton("Open body view");
        open.addActionListener(e -> {
            engine.setSelection(Selection.body(b.id));
            engine.setView(EngineEvent.ViewChanged.View.BODY_VIEW);
        });
        content.add(open);
        content.add(Box.createVerticalStrut(6));
        World w = engine.world();
        if (!w.isSurveyed(b.id)) {
            addLabel(UNSURVEYED_TEXT, UiColors.FOREGROUND_DIM);
            addLabel("Send an explorer to survey it.", UiColors.FOREGROUND_DIM);
            return;
        }
        addLabel("Resources (surveyed)", UiColors.FOREGROUND_DIM);
        List<ResourceSurvey.Entry> entries = ResourceSurvey.of(b);
        if (entries.isEmpty()) addLabel("  No useful resources.", UiColors.FOREGROUND_DIM);
        for (ResourceSurvey.Entry e : entries) {
            java.awt.Color fg = e.rating() == ResourceSurvey.Rating.RICH ? UiColors.FOREGROUND : UiColors.FOREGROUND_DIM;
            // Short enough for the 330 px column on one line.
            JLabel row = addLabel(resourceRow(e), fg);
            row.setIcon(GameIcons.resource(e.resource(), GameIcons.SMALL));
            row.setBorder(BorderFactory.createEmptyBorder(1, 8, 1, 0));
            row.setToolTipText("Best " + e.resource() + " at "
                + degrees(e.bestLat(), e.bestLon()) + ". The body view's overlay shows where.");
        }
    }

    static final String UNSURVEYED_TEXT = "Resources unknown.";

    /** {@code ORE  Rich  avg .51  best .85}. */
    static String resourceRow(ResourceSurvey.Entry e) {
        return e.resource() + "  " + e.rating().label() + "  avg " + ResourceSurvey.fmt(e.average())
            + "  best " + ResourceSurvey.fmt(e.best());
    }

    /** {@code 23°N 104°W} for a latitude and longitude in radians. */
    static String degrees(double lat, double lon) {
        long la = Math.round(Math.toDegrees(lat));
        long lo = Math.round(Math.toDegrees(lon));
        return Math.abs(la) + "°" + (la < 0 ? "S" : "N") + " " + Math.abs(lo) + "°" + (lo < 0 ? "W" : "E");
    }

    /** {@code Ground: ORE .19 · SIL .45 · ICE .10 · BIO .21}: the yields at a colony's spot. */
    static String groundLine(Body b, Site s) {
        StringBuilder sb = new StringBuilder("Ground:");
        List<ResourceSurvey.Entry> here = ResourceSurvey.at(b, s.lat, s.lon);
        if (here.isEmpty()) return "Ground: nothing to mine or farm";
        for (int i = 0; i < here.size(); i++) {
            sb.append(i == 0 ? " " : " · ").append(ResourceSurvey.abbrev(here.get(i).resource()))
              .append(' ').append(ResourceSurvey.fmt(here.get(i).best()));
        }
        return sb.toString();
    }

    private void renderSite(Site s) {
        if (s == null) { renderNone(); return; }
        addLabel(s.name, UiColors.FOREGROUND);
        TechState tech = engine.world().tech;
        // Use the breakdown's cap rather than s.populationCap so the line always adds up;
        // the two are equal after any tick.
        PopCapBreakdown cap = PopCapBreakdown.of(s, tech);
        addLabel("Body: " + s.bodyId + "  ·  pop " + s.population + "/" + cap.cap(), UiColors.FOREGROUND_DIM);
        Body body = engine.world().findBody(s.bodyId);
        if (body != null) {
            addLabel(groundLine(body, s), UiColors.FOREGROUND_DIM)
                .setToolTipText("Yield at this colony's spot (0 to 1). Mines and farms scale with it.");
        }
        addLabel(capBreakdown(cap), UiColors.FOREGROUND_DIM)
            .setToolTipText("Pop cap = (site base + 100 per enabled habitat level) × colony management techs");
        int jobs = Workforce.jobsAt(s);
        if (jobs > 0) addLabel("Workers: " + Math.min(s.population, jobs) + " of " + jobs + " jobs filled",
                s.population < jobs ? UiColors.WARNING : UiColors.FOREGROUND_DIM)
            .setToolTipText("Everyone works. A building short of people runs that much slower: grow the colony, or pick who goes first on a building's card.");
        addLabel(moraleLine(s.morale, TechEffects.moraleCeiling(tech)), moraleColor(s.morale));
        String dust = dustLine(s);
        if (dust != null) addLabel(dust, UiColors.WARNING)
            .setToolTipText("Dust from a meteor strike dims the sky: farms plant and drink as usual but grow less FOOD");
        if (DeadEnd.isDeclared(s)) // 225px: see renderRoute
            addLabel("<html><body style='width:225px'>" + DeadEnd.message(engine.world(), s).replace("<", "&lt;")
                + "</body></html>", UiColors.WARNING);
        content.add(Box.createVerticalStrut(6));
        if (!s.id.equals(ledgerSiteId)) {
            ledger.collapseAll();
            ledgerSiteId = s.id;
        }
        DayReport day = s.lastDay != null ? s.lastDay : BuildForecast.estimate(engine.world(), s);
        Building picked = s.findBuilding(engine.selectedBuilding());
        if (picked != null) content.add(buildingCard(s, picked, day, tech));
        ledger.update(s, day);
        content.add(ledger);
        content.add(Box.createVerticalStrut(6));
        addLabel("Buildings  " + s.buildings.size(),
            UiColors.FOREGROUND_DIM);
        for (int i = 0; i < s.buildings.size(); i++) {
            Building b = s.buildings.get(i);
            BuildingOutcome o = day.outcome(i);
            World w = engine.world();
            content.add(buildingRow(s, b, rowText(w, s, b, buildingText(b, o, day, tech)), buildingColor(b, o),
                techNote(b.type, tech).trim(), progressFraction(w, s, b), progressColor(b)));
        }
        content.add(Box.createVerticalStrut(8));
        boolean canBuildShips = s.buildings.stream().anyMatch(spacecolony.sim.ShipYards::canBuild);
        if (engine.world().chapter == spacecolony.sim.Road.Chapter.REACHING && canBuildShips) {
            content.add(RoadCard.launchButton(engine));
        } else if (canBuildShips) {
            JButton ship = new JButton("Build ship...");
            ship.setName(TARGET_BUILD_SHIP);
            ship.addActionListener(e -> spacecolony.ui.dialogs.BuildShipDialog.show(this, engine, s.id));
            content.add(ship);
        }
    }

    static final String FOUND_COLONY_LABEL = "Found colony…";
    // Component names the tutorial highlights (Plan 6 §5.4).
    public static final String TARGET = "detail";
    /** The card for the building picked out in the colony view. */
    public static final String TARGET_SELECTED = "detail.selected";
    public static final String TARGET_BUILD_SHIP = "detail.buildShip";
    public static final String TARGET_DISPATCH = "detail.dispatch";
    public static final String TARGET_FOUND_COLONY = "detail.foundColony";
    /** A building row's progress bar is named this plus the building id. */
    public static final String TARGET_PROGRESS_PREFIX = "detail.progress.";
    /** Each building row's ⋯ button is named this plus the building id. */
    public static final String TARGET_BUILDING_PREFIX = "detail.building.";
    /** Each building row's tile icon is named this plus the building id. */
    public static final String TARGET_BUILDING_ICON_PREFIX = "detail.buildingIcon.";

    private void renderShip(Ship s) {
        if (s == null) { renderNone(); return; }
        addLabel(s.name + "  (" + s.shipClass + ")", UiColors.FOREGROUND);
        Body orbiting = s.orbitingBodyId == null ? null : engine.world().findBody(s.orbitingBodyId);
        if (s.state == ShipState.BUILDING) {
            renderShipUnderConstruction(s);
            return;
        }
        addLabel(orbiting != null ? "Orbiting " + orbiting.name : "State: " + s.state, UiColors.FOREGROUND_DIM);
        if (s.currentSiteId != null) addLabel("At: " + siteName(engine.world(), s.currentSiteId), UiColors.FOREGROUND_DIM);
        if (s.transit != null && s.state == ShipState.IN_TRANSIT) {
            String dest = s.transit.destSiteId() == null ? null : siteName(engine.world(), s.transit.destSiteId());
            if (dest == null) {
                Body b = engine.world().findBody(s.transit.destBodyId());
                dest = (b != null ? b.name : s.transit.destBodyId()) + " (unsettled)";
            }
            addLabel("→ " + dest + " (arrival t=" + s.transit.arrivalTick() + ")", UiColors.FOREGROUND_DIM);
        }
        addLabel(tankText(s), UiColors.FOREGROUND_DIM);
        if (s.cargoMass() > 0) {
            addLabel("Cargo:", UiColors.FOREGROUND_DIM);
            for (Resource r : Resource.values()) {
                double v = s.cargo.getOrDefault(r, 0.0);
                if (v <= 1e-6) continue;
                JLabel line = addLabel(r + ": " + String.format("%.0f", v), UiColors.FOREGROUND);
                line.setIcon(GameIcons.resource(r, GameIcons.SMALL));
                line.setBorder(BorderFactory.createEmptyBorder(1, 8, 1, 0));
            }
        }
        if (s.route != null) {
            renderRoute(s);
            return;
        }
        if (orbiting != null && s.shipClass == ShipClass.EXPLORER) {
            // An explorer flies on from orbit on its own tank.
            JButton dispatch = new JButton("Dispatch...");
            dispatch.setName(TARGET_DISPATCH);
            dispatch.addActionListener(e -> spacecolony.ui.dialogs.DispatchShipDialog.show(this, engine, s.id));
            content.add(dispatch);
        } else if (orbiting != null) {
            // An orbiting colonizer can only found a colony here (or be retired).
            JButton found = new JButton(FOUND_COLONY_LABEL);
            found.setName(TARGET_FOUND_COLONY);
            found.addActionListener(e -> {
                engine.setSelection(Selection.body(orbiting.id));
                engine.setView(EngineEvent.ViewChanged.View.BODY_VIEW);
            });
            content.add(found);
        } else if (s.state == ShipState.IDLE) {
            JButton dispatch = new JButton("Dispatch...");
            dispatch.setName(TARGET_DISPATCH);
            dispatch.addActionListener(e -> spacecolony.ui.dialogs.DispatchShipDialog.show(this, engine, s.id));
            content.add(dispatch);
        }
    }

    public static final String TARGET_STOP_ROUTE = "detail.stopRoute";
    public static final String TARGET_RESUME_ROUTE = "detail.resumeRoute";
    public static final String TARGET_EDIT_ROUTE = "detail.editRoute";

    /** The ship's supply route (Plan 12 §5.5): its colonies, loads, rule, trips, any halt, and buttons. */
    private void renderRoute(Ship s) {
        World w = engine.world();
        content.add(Box.createVerticalStrut(6));
        addLabel("Supply route", UiColors.INFO);
        // Labels, not wrapping text areas: a text area in this box column takes a share of the
        // spare height and centres itself, which spreads the lines down the panel.
        for (String line : routeLines(w, s)) addLabel(line, UiColors.FOREGROUND_DIM);
        // Swing draws CSS pixels 1.3 times as wide, so 225px is what fits this column.
        if (s.fuelWaitDays > 0)
            addLabel("<html><body style='width:225px'>" + fuelWaitLine(w, s).replace("<", "&lt;") + "</body></html>",
                     UiColors.WARNING);
        if (s.routeHalt != null)
            addLabel("<html><body style='width:225px'>Halted: " + s.routeHalt.replace("<", "&lt;") + "</body></html>",
                     UiColors.WARNING);
        content.add(Box.createVerticalStrut(6));
        JButton stop = new JButton("Stop route");
        stop.setName(TARGET_STOP_ROUTE);
        stop.setToolTipText(s.state == ShipState.IN_TRANSIT || s.state == ShipState.UNLOADING
            ? "Finish this leg, then stay at " + siteName(w, s.transit == null ? null : s.transit.destSiteId())
            : "Stop here and hand back any load");
        stop.addActionListener(e -> engine.enqueue(new spacecolony.sim.commands.StopRouteCommand(s.id)));
        content.add(stop);
        if (s.routeHalt != null) {
            JButton resume = new JButton("Resume");
            resume.setName(TARGET_RESUME_ROUTE);
            resume.addActionListener(e -> engine.enqueue(new spacecolony.sim.commands.ResumeRouteCommand(s.id)));
            content.add(resume);
        }
        JButton edit = new JButton("Edit route...");
        edit.setName(TARGET_EDIT_ROUTE);
        boolean home = spacecolony.ui.dialogs.DispatchShipDialog.canEditRoute(s);
        edit.setEnabled(home);
        edit.setToolTipText(home ? null : "Edit the route when the ship is home");
        edit.addActionListener(e -> spacecolony.ui.dialogs.DispatchShipDialog.show(this, engine, s.id));
        content.add(edit);
    }

    /** "Waiting for fuel at Earth Hub: 48 of ≈84. It leaves by itself when the tank is ready." */
    static String fuelWaitLine(World w, Ship s) {
        return String.format("Waiting for fuel at %s: %.0f of ≈%.0f. It leaves by itself when the tank is ready.",
            siteName(w, s.currentSiteId), Math.floor(s.fuelValue()),
            Math.ceil(spacecolony.sim.phases.TransitPhase.routeFuelNeed(w, s)));
    }

    /** "Earth Hub ⇄ Mars Base", "Out: 30 WATER", "Back: nothing", the leave rule, and trips and leg. */
    static java.util.List<String> routeLines(World w, Ship s) {
        spacecolony.sim.Route r = s.route;
        java.util.List<String> out = new java.util.ArrayList<>();
        out.add(siteName(w, r.homeSiteId()) + " ⇄ " + siteName(w, r.awaySiteId()));
        out.add("Out: " + loadText(r.outbound()));
        out.add("Back: " + loadText(r.inbound()));
        out.add(r.leave() == spacecolony.sim.Route.LeaveRule.AFTER_5_DAYS
            ? "Leaves after 5 days with what's loaded" : "Leaves when the load is aboard");
        out.add((s.tripsCompleted == 1 ? "1 round trip" : s.tripsCompleted + " round trips") + " · now "
            + (s.routeLeg == spacecolony.sim.Route.Leg.OUTBOUND ? "outbound to " + siteName(w, r.awaySiteId())
                                                                 : "heading home to " + siteName(w, r.homeSiteId())));
        return out;
    }

    private static String loadText(java.util.Map<Resource, Double> m) {
        return m.isEmpty() ? "nothing" : spacecolony.sim.phases.TransitPhase.amounts(m);
    }

    private static String siteName(World w, String id) {
        Site st = id == null ? null : w.findSite(id);
        return st != null ? st.name : String.valueOf(id);
    }

    private void renderShipUnderConstruction(Ship s) {
        World w = engine.world();
        content.add(wrappingText(underConstructionText(w, s), UiColors.FOREGROUND_DIM, null));
        ProgressBar bar = new ProgressBar(spacecolony.sim.ShipYards.progress(s), UiColors.WARNING);
        bar.setName(TARGET_PROGRESS_PREFIX + "ship");
        content.add(bar);
        addLabel("Cost: " + s.shipClass.cost().describe(), UiColors.FOREGROUND_DIM);
        content.add(Box.createVerticalStrut(6));
        JButton cancel = new JButton("Cancel build");
        cancel.setToolTipText("Stop building " + s.name + " and get its METAL and COMPONENTS back");
        cancel.addActionListener(e -> engine.enqueue(new spacecolony.sim.commands.RetireShipCommand(s.id)));
        content.add(cancel);
    }

    /** "Under construction at Earth Hub (Spaceport L3): 12 days left", or paused when the yard is damaged. */
    static String underConstructionText(World w, Ship s) {
        Site at = w.findSite(s.currentSiteId);
        Building yard = spacecolony.sim.ShipYards.yardOf(w, s);
        String where = (at != null ? at.name : s.currentSiteId) + (yard != null ? " (Spaceport L" + yard.level + ")" : "");
        if (yard == null || !yard.isOperational())
            return "Under construction at " + where + ": paused, the spaceport is damaged";
        return "Under construction at " + where + ": " + spacecolony.sim.ShipYards.daysLeftText(w, s);
    }

    /**
     * A building row's text with its progress note (Plan 10 §6.1): a lab adds the tech under
     * research, a spaceport says what it's building.
     */
    static String rowText(World w, Site s, Building b, String base) {
        if (b.level == 0 || !b.enabled && b.type != BuildingType.SPACEPORT) return base;
        return switch (b.type) {
            case RESEARCH_LAB -> base + " · " + researchNote(w);
            case SPACEPORT -> {
                Ship ship = spacecolony.sim.ShipYards.building(w, s, b);
                String name = BuildingCatalog.displayName(b.type) + " L" + b.level;
                String upgrading = b.isUnderConstruction() && b.enabled ? "  (upgrading, " + b.daysLeft + " d)" : "";
                if (b.level < Construction.SPACEPORT_READY) yield b.enabled ? "  Spaceport, stage " + b.level + " of "
                    + Construction.SPACEPORT_READY + upgrading : base;
                if (ship == null) yield b.enabled ? "  " + name + "   "
                    + (spacecolony.sim.Road.spaceOpen(w) ? "idle" : "ready to launch") + upgrading : base;
                if (!b.enabled) yield "  " + name + "   paused: damaged (" + ship.name + ")";
                yield "  " + name + "   building " + ship.name + ", " + spacecolony.sim.ShipYards.daysLeftText(w, ship) + upgrading;
            }
            default -> base;
        };
    }

    /** "Ion Drives 120 / 300", or "no research queued". */
    static String researchNote(World w) {
        if (w.tech.activeId == null) return "no research queued";
        spacecolony.sim.Tech t = spacecolony.sim.TechCatalog.get(w.tech.activeId);
        if (t == null) return "no research queued";
        return String.format("%s %.0f / %d", t.name(), Math.floor(w.tech.accumulatedPoints), t.researchCost());
    }

    /** How far along a building's current job is, 0..1, or null when it has none to show. */
    static Double progressFraction(World w, Site s, Building b) {
        if (b.isUnderConstruction()) {
            int total = (b.level == 0 ? Construction.buildCost(b.type) : Construction.upgradeCost(b.type, b.level + 1)).days();
            return total <= 0 ? null : Math.max(0.0, Math.min(1.0, 1.0 - b.daysLeft / (double) total));
        }
        if (b.level == 0) return null;
        return switch (b.type) {
            case SPACEPORT -> {
                Ship ship = spacecolony.sim.ShipYards.building(w, s, b);
                yield ship == null ? null : spacecolony.sim.ShipYards.progress(ship);
            }
            case RESEARCH_LAB -> researchFraction(w);
            default -> null;
        };
    }

    /** The active tech's share done, 0..1, or null when nothing is queued. */
    static Double researchFraction(World w) {
        if (w.tech.activeId == null) return null;
        spacecolony.sim.Tech t = spacecolony.sim.TechCatalog.get(w.tech.activeId);
        if (t == null || t.researchCost() <= 0) return null;
        return Math.max(0.0, Math.min(1.0, w.tech.accumulatedPoints / t.researchCost()));
    }

    private static java.awt.Color progressColor(Building b) {
        if (!b.enabled) return UiColors.FOREGROUND_DIM;
        if (b.isUnderConstruction()) return UiColors.FOREGROUND_DIM;
        return b.type == BuildingType.RESEARCH_LAB ? UiColors.INFO : UiColors.WARNING;
    }

    /** One building row: its label, a progress bar when it has one, and a ⋯ button that opens {@link BuildingMenu}. */
    private JPanel buildingRow(Site s, Building b, String text, java.awt.Color fg, String techs,
                               Double progress, java.awt.Color barColor) {
        JPanel row = new JPanel(new BorderLayout()) {
            // The text wraps, so the row's height follows its width; never stretch taller than that.
            @Override public Dimension getMaximumSize() {
                return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
            }
        };
        row.setOpaque(false);
        row.setAlignmentX(LEFT_ALIGNMENT);
        // The tile stands in for the text's indent.
        JTextArea words = wrappingText(text.stripLeading(), fg, techs.isEmpty() ? null : "Techs: " + techs);
        row.add(words, BorderLayout.CENTER);
        // The building's tile, pinned to the first line like the ⋯ button.
        JLabel icon = new JLabel(GameIcons.building(b.type, GameIcons.MEDIUM));
        icon.setName(TARGET_BUILDING_ICON_PREFIX + b.id);
        icon.setToolTipText(BuildingCatalog.displayName(b.type));
        icon.setBorder(BorderFactory.createEmptyBorder(0, 6, 0, 6));
        // Clicking a row picks the building out in the colony view.
        java.awt.event.MouseAdapter pick = new java.awt.event.MouseAdapter() {
            @Override public void mousePressed(java.awt.event.MouseEvent e) { engine.selectBuilding(b.id); }
        };
        row.addMouseListener(pick);
        words.addMouseListener(pick);
        icon.addMouseListener(pick);
        JPanel iconWrap = new JPanel(new BorderLayout());
        iconWrap.setOpaque(false);
        iconWrap.add(icon, BorderLayout.NORTH);
        row.add(iconWrap, BorderLayout.WEST);
        row.setBorder(BorderFactory.createEmptyBorder(1, 0, 1, 0));
        if (progress != null) {
            // Under the text, across the row (not nested, so the wrapped text keeps its layout).
            ProgressBar bar = new ProgressBar(progress, barColor);
            bar.setName(TARGET_PROGRESS_PREFIX + b.id);
            bar.setToolTipText(String.format("%.0f%% done", progress * 100));
            row.add(bar, BorderLayout.SOUTH);
        }
        JButton more = new JButton("⋯");
        more.setName(TARGET_BUILDING_PREFIX + b.id);
        more.setToolTipText("Upgrade, repair or demolish");
        more.setMargin(new java.awt.Insets(0, 4, 0, 4));
        more.setFocusable(false);
        more.addActionListener(e -> BuildingMenu.create(engine, s, b).show(more, 0, more.getHeight()));
        JPanel moreWrap = new JPanel(new BorderLayout());
        moreWrap.setOpaque(false);
        moreWrap.add(more, BorderLayout.NORTH); // stays on the first line when the text wraps
        row.add(moreWrap, BorderLayout.EAST);
        return row;
    }

    /** The picked-out building: what it is, how it's doing, and a button for each thing to do with it (Plan 15 §5). */
    private JPanel buildingCard(Site s, Building b, DayReport day, TechState tech) {
        JPanel card = new JPanel() {
            @Override public Dimension getMaximumSize() { return new Dimension(Integer.MAX_VALUE, getPreferredSize().height); }
        };
        card.setName(TARGET_SELECTED);
        card.setLayout(new BoxLayout(card, BoxLayout.Y_AXIS));
        card.setBackground(UiColors.SELECTION);
        card.setAlignmentX(LEFT_ALIGNMENT);
        card.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(UiColors.INFO),
            BorderFactory.createEmptyBorder(6, 8, 8, 8)));
        BuildingOutcome o = day.outcome(s.buildings.indexOf(b));
        JLabel title = new JLabel(BuildingCatalog.displayName(b.type) + (b.level == 0 ? "" : " L" + b.level));
        title.setIcon(GameIcons.building(b.type, GameIcons.MEDIUM));
        title.setIconTextGap(8);
        title.setForeground(UiColors.FOREGROUND);
        title.setFont(title.getFont().deriveFont(java.awt.Font.BOLD));
        title.setAlignmentX(LEFT_ALIGNMENT);
        card.add(title);
        // The row's words without the name, which the title has already said.
        String words = rowText(engine.world(), s, b, buildingText(b, o, day, tech)).strip();
        words = words.startsWith(title.getText()) ? words.substring(title.getText().length()).strip() : words;
        if (!words.isEmpty()) {
            JTextArea state = wrappingText(words, buildingColor(b, o), null);
            state.setAlignmentX(LEFT_ALIGNMENT);
            card.add(state);
        }
        Workforce.Crew crew = Workforce.crewOf(s, b);
        if (crew.wanted() > 0) {
            JLabel people = new JLabel("Workers " + crew.have() + " of " + crew.wanted());
            people.setForeground(crew.share() < 1 ? UiColors.WARNING : UiColors.FOREGROUND_DIM);
            people.setAlignmentX(LEFT_ALIGNMENT);
            card.add(people);
        }
        for (BuildingMenu.Action a : BuildingMenu.actions(engine, s, b, () -> this)) {
            card.add(Box.createVerticalStrut(4));
            // What it does, then what it costs, on two lines: together they are wider than the column.
            JButton button = new JButton("<html><center>" + a.text().replaceFirst(" · ", "<br>") + "</center></html>");
            button.setName(a.name());
            button.setEnabled(a.whyNot() == null);
            button.setToolTipText(a.tooltip());
            button.setFocusable(false);
            button.setAlignmentX(LEFT_ALIGNMENT);
            button.setMaximumSize(new Dimension(Integer.MAX_VALUE, button.getPreferredSize().height));
            button.addActionListener(e -> a.run().run());
            card.add(button);
        }
        JPanel wrap = new JPanel(new BorderLayout()) {
            @Override public Dimension getMaximumSize() { return new Dimension(Integer.MAX_VALUE, getPreferredSize().height); }
        };
        wrap.setOpaque(false);
        wrap.setAlignmentX(LEFT_ALIGNMENT);
        wrap.setBorder(BorderFactory.createEmptyBorder(0, 0, 8, 0));
        wrap.add(card);
        return wrap;
    }

    /** Label-styled text that wraps at word boundaries to the column's width instead of widening it. */
    static JTextArea wrappingText(String text, java.awt.Color fg, String tooltip) {
        // The indent is a border, not the text's leading spaces, so wrapped lines line up with the first.
        JTextArea area = new JTextArea();
        // A caret that follows its text scrolls the whole column to the last row on every refresh.
        if (area.getCaret() instanceof javax.swing.text.DefaultCaret c)
            c.setUpdatePolicy(javax.swing.text.DefaultCaret.NEVER_UPDATE);
        area.setText(text.stripLeading());
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        area.setEditable(false);
        area.setFocusable(false);
        area.setOpaque(false);
        area.setBorder(BorderFactory.createEmptyBorder(0, 8 * (text.length() - text.stripLeading().length()) / 2, 0, 0));
        area.setFont(javax.swing.UIManager.getFont("Label.font"));
        area.setForeground(fg);
        area.setToolTipText(tooltip);
        return area;
    }

    /**
     * The scroll pane's view: always exactly as wide as the column, so a long line wraps (building
     * rows) or ends in "…" (labels) rather than pushing the column's right side out of the window.
     */
    private static final class WidthTrackingPanel extends JPanel implements Scrollable {
        @Override public Dimension getPreferredScrollableViewportSize() { return getPreferredSize(); }
        @Override public int getScrollableUnitIncrement(Rectangle r, int orientation, int direction) { return 16; }
        @Override public int getScrollableBlockIncrement(Rectangle r, int orientation, int direction) {
            return orientation == SwingConstants.VERTICAL ? r.height : r.width;
        }
        @Override public boolean getScrollableTracksViewportWidth() { return true; }
        @Override public boolean getScrollableTracksViewportHeight() {
            return getParent() != null && getParent().getHeight() > getPreferredSize().height;
        }
    }

    /**
     * "Tank: 64 / 100 (40 hydrogen, 48 synfuel)" for an explorer, "Fuel: 40 hydrogen, 48 synfuel
     * (64 value)" otherwise; ships fly on their origin site's fuel, drawn at departure, so an
     * empty tank is normal.
     */
    static String tankText(Ship s) {
        double value = s.fuelValue();
        boolean mixed = s.tank.getOrDefault(Resource.SYNFUEL, 0.0) >= 0.5;
        String fuel;
        if (s.shipClass.tankCap() > 0)
            fuel = String.format("Tank: %.0f / %.0f (%s)", value, s.shipClass.tankCap(), Fuels.describe(s.tank));
        else if (value < 1e-6)
            fuel = "Fuel: none" + (s.currentSiteId != null ? " (fills from the colony's fuel on departure)" : "");
        else fuel = "Fuel: " + Fuels.describe(s.tank) + (mixed ? String.format(" (%.0f value)", value) : "");
        return fuel;
    }

    /**
     * A building row's text (Plan 8 §5.1): "  Farm L1   +1.5 FOOD", "  Mine L1 → L2   +0.9 ORE  (upgrading, 3 d)",
     * "  Refinery   building, 4 days left", or a damaged building's repair cost.
     */
    static String buildingText(Building b, BuildingOutcome o, DayReport day, TechState tech) {
        String name = BuildingCatalog.displayName(b.type);
        if (b.level == 0)
            return "  " + name + "   " + (b.enabled ? "building, " + days(b.daysLeft) + " left" : "building paused: damaged");
        String level = " L" + b.level + (b.isUnderConstruction() ? " → L" + (b.level + 1) : "");
        String upgrading = b.isUnderConstruction() && b.enabled ? "  (upgrading, " + b.daysLeft + " d)" : "";
        return "  " + name + level + "   " + buildingResult(b, o, day, tech) + upgrading;
    }

    private static String days(int n) { return n + (n == 1 ? " day" : " days"); }

    /** "Impact dust: farms at 75% for 14 more days", or null with clear skies. */
    static String dustLine(Site s) {
        if (s.dustDays <= 0) return null;
        return String.format("Impact dust: farms at %.0f%% for %d more %s",
            s.dustFactor * 100, s.dustDays, s.dustDays == 1 ? "day" : "days");
    }

    /**
     * What a building did yesterday: "+2.4 ORE · +0.9 SILICATE", "idle: no BIOMASS",
     * "60%: short of ORE", "+100 cap", "(disabled)".
     */
    static String buildingResult(Building b, BuildingOutcome o, DayReport day, TechState tech) {
        if (b.enabled && b.offlineDays > 0)
            return "offline after solar flare, back in " + days(b.offlineDays);
        if (!b.enabled || (o != null && o.limit() == Limit.DISABLED)) {
            String repair = "repair " + BuildCost.describe(Construction.repairCost(b.type).resources());
            if (b.damagedBy == null) return "damaged: " + repair;
            return "damaged by " + EventStripPanel.prettyKind(b.damagedBy).toLowerCase(java.util.Locale.ROOT)
                + ", " + EventStripPanel.date(b.damagedTick) + ": " + repair;
        }
        if (o == null) return "";
        String made = switch (b.type) {
            case HABITAT -> "+" + BuildingCatalog.HABITAT_CAP * b.level + " cap";
            case SPACEPORT -> "builds ships";
            case RESEARCH_LAB -> String.format("+%.1f research",
                b.level * BuildingCatalog.LAB_POINTS * TechEffects.researchLabMultiplier(tech));
            default -> {
                java.util.List<String> parts = new java.util.ArrayList<>();
                for (FlowLine l : day.linesOf(o.index()))
                    if (l.amount() > 1e-9) parts.add(String.format("+%.1f %s", l.amount(),
                        l.resource() == Resource.ENERGY ? "energy" : l.resource().name()));
                yield String.join(" · ", parts);
            }
        };
        if (o.limit() == null) return made;
        String why = ResourceLedgerPanel.limitText(o);
        // Dust's share is on the colony's dust line; the efficiency here would mix in the inputs.
        if (o.limit() == Limit.DUST) return made.isEmpty() ? why : made + " (" + why + ")";
        if (o.efficiency() <= 1e-9) return "idle: " + why;
        if (o.efficiency() < 0.995) return String.format("%.0f%%: %s", o.efficiency() * 100, why);
        return made.isEmpty() ? why : made + " (" + why + ")";
    }

    private static java.awt.Color buildingColor(Building b, BuildingOutcome o) {
        if (!b.enabled || b.offlineDays > 0) return UiColors.WARNING;
        if (b.level == 0) return UiColors.FOREGROUND_DIM;
        if (o == null || o.limit() == null) return UiColors.FOREGROUND;
        return switch (o.limit()) {
            case LOW_YIELD, NEEDS_TECH, RESERVED -> UiColors.FOREGROUND;
            default -> UiColors.WARNING;
        };
    }

    /** "Morale: 0.95 / 1.00", with a note once life-support techs lift the ceiling. */
    static String moraleLine(double morale, double ceiling) {
        String line = String.format("Morale: %.2f / %.2f", morale, ceiling);
        return ceiling > 1.0 + 1e-9 ? line + String.format("  (life support +%.0f%%)", (ceiling - 1.0) * 100.0) : line;
    }

    /** "  base 200 + habitats 100 × 1.56" (the colony-mgmt multiplier); omitted at 1.0. */
    static String capBreakdown(PopCapBreakdown c) {
        return "  base " + c.siteBase() + " + habitats " + c.habitatBoost()
            + (Math.abs(c.techMultiplier() - 1.0) > 1e-9 ? String.format(" × %.2f", c.techMultiplier()) : "");
    }

    /** Tech multipliers that currently apply to a building type, e.g. "  food ×1.30 · water ×0.70"; "" when none. */
    static String techNote(BuildingType type, TechState t) {
        java.util.List<String> parts = new java.util.ArrayList<>();
        switch (type) {
            case MINE -> {
                addMultiplier(parts, "ore", TechEffects.mineOreMultiplier(t));
                addMultiplier(parts, "silicate", TechEffects.mineSilicateMultiplier(t));
            }
            case FARM -> {
                addMultiplier(parts, "food", TechEffects.farmFoodMultiplier(t));
                addMultiplier(parts, "water", TechEffects.farmWaterDemandMultiplier(t));
            }
            case POWER_PLANT  -> addMultiplier(parts, null, TechEffects.powerPlantMultiplier(t));
            case REFINERY     -> addMultiplier(parts, null, TechEffects.refineryMultiplier(t));
            case RESEARCH_LAB -> addMultiplier(parts, null, TechEffects.researchLabMultiplier(t));
            default -> {}
        }
        return parts.isEmpty() ? "" : "  " + String.join(" · ", parts);
    }

    private static void addMultiplier(java.util.List<String> parts, String what, double m) {
        if (Math.abs(m - 1.0) <= 1e-9) return;
        parts.add((what == null ? "" : what + " ") + String.format("×%.2f", m));
    }

    // Growth needs morale > 0.7 and decline starts below 0.3 (ProductionPhase).
    private static java.awt.Color moraleColor(double morale) {
        if (morale < 0.3) return UiColors.ERROR;
        if (morale <= 0.7) return UiColors.WARNING;
        return UiColors.FOREGROUND_DIM;
    }

    private JLabel addLabel(String text, java.awt.Color fg) {
        JLabel l = new JLabel(text);
        l.setForeground(fg);
        l.setAlignmentX(LEFT_ALIGNMENT);
        content.add(l);
        return l;
    }
}
