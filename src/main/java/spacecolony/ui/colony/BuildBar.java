package spacecolony.ui.colony;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridLayout;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import javax.swing.BorderFactory;
import javax.swing.Icon;
import javax.swing.JPanel;
import javax.swing.JToggleButton;
import spacecolony.sim.BuildCost;
import spacecolony.sim.BuildingCatalog;
import spacecolony.sim.BuildingType;
import spacecolony.sim.Construction;
import spacecolony.sim.Resource;
import spacecolony.ui.GameIcons;
import spacecolony.ui.UiColors;

/** The strip of buildings along the bottom of the colony view (Plan 15 §5). */
public final class BuildBar extends JPanel {
    /** Each button is named this plus its {@link BuildingType}. */
    public static final String BUTTON_PREFIX = "build.";
    static final int HEIGHT = 76;
    /** What the player can order, in the order a town grows. */
    static final List<BuildingType> TYPES = List.of(BuildingType.WATER_PUMP, BuildingType.FARM, BuildingType.POWER_PLANT,
        BuildingType.HABITAT, BuildingType.MINE, BuildingType.FURNACE, BuildingType.RESEARCH_LAB, BuildingType.REFINERY,
        BuildingType.FACTORY, BuildingType.FUEL_PLANT, BuildingType.ELECTROLYZER, BuildingType.SPACEPORT);

    private final Map<BuildingType, Item> items = new EnumMap<>(BuildingType.class);

    /**
     * {@code picked} hears which building was chosen, or null when the chosen one is clicked again;
     * {@code hovered} which one the mouse is over, or null.
     */
    BuildBar(Consumer<BuildingType> picked, Consumer<BuildingType> hovered) {
        setLayout(new GridLayout(1, 0, 3, 0));
        setBackground(UiColors.PANEL_BACKGROUND);
        setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(UiColors.PANEL_BORDER),
            BorderFactory.createEmptyBorder(4, 4, 4, 4)));
        for (BuildingType t : TYPES) {
            Item item = new Item(t);
            item.addActionListener(e -> picked.accept(item.isSelected() ? t : null));
            item.addMouseListener(new MouseAdapter() {
                @Override public void mouseEntered(MouseEvent e) { hovered.accept(t); }
                @Override public void mouseExited(MouseEvent e) { hovered.accept(null); }
            });
            items.put(t, item);
            add(item);
        }
    }

    JToggleButton button(BuildingType t) { return items.get(t); }

    void setPicked(BuildingType t) { items.forEach((k, i) -> i.setSelected(k == t)); }

    /** Greys out {@code t}, with the reason for screen readers and tests, or enables it for null. */
    void setWhyNot(BuildingType t, String why) {
        Item i = items.get(t);
        i.setEnabled(why == null);
        i.getAccessibleContext().setAccessibleDescription(why);
        i.repaint();
    }

    /** Shows {@code t} with a padlock in place of its cost while something other than money keeps it closed. */
    void setLocked(BuildingType t, boolean locked) {
        Item i = items.get(t);
        if (i.locked == locked) return;
        i.locked = locked;
        i.repaint();
    }

    boolean isLocked(BuildingType t) { return items.get(t).locked; }

    private static String shortName(BuildingType t) {
        return switch (t) {
            case RESEARCH_LAB -> "Lab";
            case POWER_PLANT -> "Power";
            case WATER_PUMP -> "Pump";
            case ELECTROLYZER -> "Electrolysis";
            default -> BuildingCatalog.displayName(t);
        };
    }

    /** Icon, name and cost. */
    private static final class Item extends JToggleButton {
        private final BuildingType type;
        private boolean locked;

        Item(BuildingType type) {
            super(shortName(type));
            this.type = type;
            setName(BUTTON_PREFIX + type);
            setFocusable(false);
            setBorder(null);
            setContentAreaFilled(false);
            setPreferredSize(new Dimension(62, HEIGHT - 10));
            setMinimumSize(new Dimension(40, HEIGHT - 10));
            getAccessibleContext().setAccessibleName("Build " + BuildingCatalog.displayName(type));
        }

        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = (Graphics2D) g0.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            int w = getWidth();
            boolean over = getModel().isRollover() && isEnabled();
            g.setColor(isSelected() ? UiColors.SELECTION : over ? new Color(24, 34, 52) : UiColors.BACKGROUND);
            g.fillRoundRect(0, 0, w - 1, getHeight() - 1, 8, 8);
            g.setColor(isSelected() ? UiColors.INFO : UiColors.PANEL_BORDER);
            g.drawRoundRect(0, 0, w - 1, getHeight() - 1, 8, 8);
            if (!isEnabled()) g.setComposite(java.awt.AlphaComposite.SrcOver.derive(.45f));
            Icon icon = GameIcons.building(type, 26);
            icon.paintIcon(this, g, (w - 26) / 2, 6);
            g.setFont(getFont().deriveFont(10.5f));
            FontMetrics fm = g.getFontMetrics();
            g.setColor(UiColors.FOREGROUND);
            g.drawString(getText(), (w - fm.stringWidth(getText())) / 2, 45);
            if (locked) paintLock(g, w / 2); else paintCost(g, w);
            g.dispose();
        }

        private static void paintLock(Graphics2D g, int mid) {
            g.setColor(UiColors.FOREGROUND);
            g.setStroke(new java.awt.BasicStroke(1.6f));
            g.drawArc(mid - 3, 50, 6, 8, 0, 180);
            g.fillRoundRect(mid - 5, 54, 11, 8, 3, 3);
        }

        private void paintCost(Graphics2D g, int w) {
            BuildCost cost = Construction.buildCost(type);
            g.setFont(getFont().deriveFont(10f));
            FontMetrics fm = g.getFontMetrics();
            int width = -4;
            for (double v : cost.resources().values()) width += 12 + fm.stringWidth(String.format("%.0f", v)) + 4;
            int x = (w - width) / 2;
            g.setColor(UiColors.FOREGROUND_DIM);
            for (Resource r : Resource.values()) {
                Double v = cost.resources().get(r);
                if (v == null) continue;
                String text = String.format("%.0f", v);
                GameIcons.resource(r, 11).paintIcon(this, g, x, 51);
                g.drawString(text, x + 12, 60);
                x += 12 + fm.stringWidth(text) + 4;
            }
        }
    }
}
