package spacecolony.ui;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.util.EnumMap;
import java.util.Map;
import javax.swing.BorderFactory;
import javax.swing.ButtonGroup;
import javax.swing.JPanel;
import javax.swing.JToggleButton;
import spacecolony.engine.Engine;
import spacecolony.engine.EngineEvent;
import spacecolony.engine.EngineEvent.ViewChanged.View;
import spacecolony.engine.Selection;
import spacecolony.sim.Ship;
import spacecolony.sim.Site;
import spacecolony.ui.colony.ColonyViewPanel;

/** The centre of the window: the colony, its planet, or the solar system, under three tabs (Plan 15 §5). */
public class MainViewPanel extends JPanel {
    /** Each tab is named this plus its {@link View}. */
    public static final String TAB_PREFIX = "view.tab.";
    private final Engine engine;
    private final CardLayout cards = new CardLayout();
    private final JPanel stage = new JPanel(cards);
    private final Map<View, JToggleButton> tabs = new EnumMap<>(View.class);
    private final SystemMapPanel systemMap;
    private final ColonyViewPanel colonyView;

    public MainViewPanel(Engine engine) {
        super(new BorderLayout());
        this.engine = engine;
        setBackground(UiColors.BACKGROUND);
        this.systemMap = new SystemMapPanel(engine);
        this.colonyView = new ColonyViewPanel(engine);
        stage.setBackground(UiColors.BACKGROUND);
        stage.add(colonyView, View.COLONY_VIEW.name());
        stage.add(new BodyViewPanel(engine), View.BODY_VIEW.name());
        stage.add(systemMap, View.SYSTEM_MAP.name());

        JPanel strip = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 4));
        strip.setBackground(UiColors.PANEL_BACKGROUND);
        strip.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, UiColors.PANEL_BORDER));
        ButtonGroup group = new ButtonGroup();
        for (View v : View.values()) {
            JToggleButton tab = new JToggleButton(label(v)) {
                // Some screens draw the font a little wider than it measures, which would cut the name short.
                @Override public Dimension getPreferredSize() {
                    Dimension d = super.getPreferredSize();
                    return new Dimension(d.width + 12, d.height);
                }
            };
            tab.setName(TAB_PREFIX + v);
            tab.setFocusable(false);
            tab.addActionListener(e -> open(v));
            group.add(tab);
            tabs.put(v, tab);
            strip.add(tab);
        }
        add(strip, BorderLayout.NORTH);
        add(stage, BorderLayout.CENTER);
        engine.addListener(e -> { if (e instanceof EngineEvent.ViewChanged vc) show(vc.view()); });
        show(engine.view());
    }

    private static String label(View v) {
        return switch (v) { case COLONY_VIEW -> "Colony"; case BODY_VIEW -> "Planet"; case SYSTEM_MAP -> "Solar system"; };
    }

    private void show(View v) {
        cards.show(stage, v.name());
        tabs.forEach((k, tab) -> tab.setSelected(k == v));
    }

    /** A tab was clicked: show its view, with something selected for it to show. */
    private void open(View v) {
        if (v == View.COLONY_VIEW && colonyView.site() != null) engine.setSelection(Selection.site(colonyView.site().id));
        if (v == View.BODY_VIEW && engine.selection().kind() != Selection.Kind.BODY) {
            String body = bodyOfSelection();
            if (body != null) engine.setSelection(Selection.body(body));
        }
        engine.setView(v);
        show(engine.view()); // clicking the open tab again must not leave it unpressed
    }

    private String bodyOfSelection() {
        if (engine.selection().kind() == Selection.Kind.SHIP) {
            Ship ship = engine.world().findShip(engine.selection().id());
            if (ship != null && ship.orbitingBodyId != null) return ship.orbitingBodyId;
            Site dock = ship == null || ship.currentSiteId == null ? null : engine.world().findSite(ship.currentSiteId);
            if (dock != null) return dock.bodyId;
        }
        Site s = colonyView.site();
        return s == null ? null : s.bodyId;
    }

    public SystemMapPanel systemMap() { return systemMap; }
    public ColonyViewPanel colonyView() { return colonyView; }

    /** How much of the bottom of this panel is taken by controls, which the tutorial's card keeps off. */
    public int controlsHeight() { return engine.view() == View.COLONY_VIEW ? colonyView.barHeight() : 0; }
}
