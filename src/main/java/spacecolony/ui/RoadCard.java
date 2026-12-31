package spacecolony.ui;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.util.ArrayList;
import java.util.List;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextArea;
import spacecolony.engine.Engine;
import spacecolony.engine.EngineEvent;
import spacecolony.engine.Selection;
import spacecolony.sim.Road;
import spacecolony.sim.World;
import spacecolony.sim.commands.LaunchCommand;

/**
 * The road to space (Plan 16 §6.2): the current chapter, what is left of it, and at the end the
 * launch button. Gone once space is open.
 */
public final class RoadCard extends JPanel {
    public static final String TARGET = "road";
    static final String LAUNCH = "road.launch";
    /** Room for a step's words in the column, its scroll bar allowed for. */
    private static final int WORDS = ColonyListPanel.WIDTH - 72;
    private static final Color DONE = new Color(120, 200, 130);

    private final Engine engine;
    private List<Object> shown = List.of();

    RoadCard(Engine engine) {
        this.engine = engine;
        setName(TARGET);
        setOpaque(false);
        setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
        setAlignmentX(LEFT_ALIGNMENT);
        setBorder(BorderFactory.createEmptyBorder(16, 16, 14, 14));
    }

    @Override public Dimension getMaximumSize() { return new Dimension(Integer.MAX_VALUE, getPreferredSize().height); }

    /** Follows the world; true when the card changed. */
    boolean refresh() {
        World w = engine.world();
        boolean open = Road.spaceOpen(w);
        List<Object> now = new ArrayList<>();
        now.add(w.chapter);
        now.addAll(Road.steps(w));
        String why = Road.whyNotLaunch(w);
        now.add(String.valueOf(why));
        now.add(launchOrdered());
        if (now.equals(shown)) return false;
        shown = now;
        setVisible(!open);
        removeAll();
        if (open) return true;
        add(line("THE ROAD TO SPACE", UiColors.INFO, Font.BOLD, 10f));
        add(Box.createVerticalStrut(3));
        add(line((w.chapter.ordinal() + 1) + ". " + w.chapter.title(), UiColors.FOREGROUND, Font.BOLD, 14f));
        add(line(w.chapter.aim(), UiColors.FOREGROUND_DIM, Font.PLAIN, 11f));
        add(Box.createVerticalStrut(6));
        for (Road.Step s : Road.steps(w)) {
            if (w.chapter == Road.Chapter.REACHING && s.text().equals("Launch!")) continue; // the button says it
            add(step(s));
        }
        if (w.chapter == Road.Chapter.REACHING) {
            add(Box.createVerticalStrut(6));
            add(launchButton(engine));
        }
        return true;
    }

    private boolean launchOrdered() { return engine.queuedCommands().stream().anyMatch(LaunchCommand.class::isInstance); }

    /** Sends the first rocket up, with the colony on show to see it go. */
    static JButton launchButton(Engine engine) {
        String why = Road.whyNotLaunch(engine.world());
        boolean ordered = engine.queuedCommands().stream().anyMatch(LaunchCommand.class::isInstance);
        JButton b = new JButton(ordered ? "Counting down…" : "Launch!");
        b.setName(LAUNCH);
        b.setFocusable(false);
        b.setEnabled(why == null && !ordered);
        b.setToolTipText(why != null ? why : ordered ? "It goes when the clock runs" : "Send up the first rocket and open space");
        b.setAlignmentX(LEFT_ALIGNMENT);
        b.setFont(b.getFont().deriveFont(Font.BOLD, 14f));
        b.setMaximumSize(new Dimension(Integer.MAX_VALUE, 34));
        b.setPreferredSize(new Dimension(140, 34));
        b.addActionListener(e -> {
            engine.setSelection(Selection.site(Road.HUB));
            engine.setView(EngineEvent.ViewChanged.View.COLONY_VIEW);
            engine.enqueue(new LaunchCommand());
            b.setEnabled(false);
            b.setText("Counting down…");
        });
        return b;
    }

    private static JLabel line(String text, Color fg, int style, float size) {
        JLabel l = new JLabel(text);
        l.setForeground(fg);
        l.setFont(l.getFont().deriveFont(style, size));
        l.setAlignmentX(LEFT_ALIGNMENT);
        return l;
    }

    private JPanel step(Road.Step s) {
        JPanel row = new JPanel(new BorderLayout(6, 0)) {
            @Override public Dimension getMaximumSize() { return new Dimension(Integer.MAX_VALUE, getPreferredSize().height); }
        };
        row.setOpaque(false);
        row.setAlignmentX(LEFT_ALIGNMENT);
        row.setBorder(BorderFactory.createEmptyBorder(2, 0, 2, 0));
        JLabel tick = new JLabel(s.done() ? "✓" : "○");
        tick.setForeground(s.done() ? DONE : UiColors.FOREGROUND_DIM);
        tick.setVerticalAlignment(JLabel.TOP);
        tick.setPreferredSize(new Dimension(14, 14));
        row.add(tick, BorderLayout.WEST);
        // Wraps, so a long step makes the card taller, not the column wider.
        JTextArea words = DetailPanel.wrappingText(s.text(), s.done() ? UiColors.FOREGROUND_DIM : UiColors.FOREGROUND, null);
        words.setSize(WORDS, 100);
        row.add(words, BorderLayout.CENTER);
        return row;
    }

    @Override protected void paintComponent(Graphics g0) {
        Graphics2D g = (Graphics2D) g0.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(new Color(40, 78, 120, 110));
        g.fillRoundRect(6, 8, getWidth() - 12, getHeight() - 14, 12, 12);
        g.setColor(UiColors.INFO);
        g.drawRoundRect(6, 8, getWidth() - 12, getHeight() - 14, 12, 12);
        g.dispose();
    }
}
