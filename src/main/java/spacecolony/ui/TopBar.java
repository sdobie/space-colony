package spacecolony.ui;

import java.awt.BorderLayout;
import java.awt.FlowLayout;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.Timer;
import spacecolony.engine.Engine;
import spacecolony.engine.EngineEvent;
import spacecolony.engine.Speed;

public class TopBar extends JPanel {
    private final Engine engine;
    private final JLabel tickLabel = new JLabel();
    private final JLabel creditsLabel = new JLabel();
    private final JLabel statusLabel = new JLabel();
    /** Why auto-pause stopped the clock (Plan 12 §4.3); blank otherwise. */
    private final JLabel pauseLabel = new JLabel();
    private final Timer statusClear = new Timer(3000, e -> statusLabel.setText(""));
    private final JButton pauseBtn = speedButton("⏸", Speed.PAUSED);
    private final JButton x1Btn = speedButton("1×", Speed.X1);
    private final JButton x4Btn = speedButton("4×", Speed.X4);
    private final JButton x16Btn = speedButton("16×", Speed.X16);

    // Component names the tutorial highlights (Plan 6 §5.4).
    public static final String TARGET_X1 = "topbar.speed.x1";
    public static final String TARGET_X16 = "topbar.speed.x16";
    public static final String TARGET_TECH = "topbar.tech";
    public static final String TARGET_GOALS = "topbar.goals";
    public static final String TARGET_NEXT_GOAL = "topbar.nextGoal";

    /** "Next: Launch Day" with a small progress bar; opens the Goals window (Plan 12 §6.2). */
    private final JButton nextGoal = new JButton();
    private final JPanel nextGoalBox = new JPanel(new BorderLayout(0, 1));

    public TopBar(Engine engine) {
        this.engine = engine;
        x1Btn.setName(TARGET_X1);
        x16Btn.setName(TARGET_X16);
        setLayout(new BorderLayout());
        setBackground(UiColors.PANEL_BACKGROUND);
        setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, UiColors.PANEL_BORDER));

        JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT, 16, 8));
        left.setOpaque(false);
        tickLabel.setForeground(UiColors.FOREGROUND);
        creditsLabel.setForeground(UiColors.FOREGROUND);
        left.add(tickLabel);
        left.add(creditsLabel);
        pauseLabel.setForeground(UiColors.WARNING);
        left.add(pauseLabel);
        statusLabel.setForeground(UiColors.INFO);
        left.add(statusLabel);
        statusClear.setRepeats(false);

        JPanel center = new JPanel(new FlowLayout(FlowLayout.CENTER, 6, 4));
        center.setOpaque(false);
        center.add(pauseBtn);
        center.add(x1Btn);
        center.add(x4Btn);
        center.add(x16Btn);

        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 8));
        right.setOpaque(false);
        JButton tech = menuButton("Tech",  () -> TechModal.show(this, engine));
        tech.setName(TARGET_TECH);
        JButton goals = menuButton("Goals", () -> GoalsModal.show(this, engine));
        goals.setName(TARGET_GOALS);
        nextGoal.setName(TARGET_NEXT_GOAL);
        nextGoal.setFocusable(false);
        nextGoal.setBorderPainted(false);
        nextGoal.setContentAreaFilled(false);
        nextGoal.setForeground(UiColors.FOREGROUND);
        nextGoal.setMargin(new java.awt.Insets(0, 0, 0, 0));
        nextGoal.addActionListener(e -> GoalsModal.show(this, engine));
        nextGoalBox.setOpaque(false);
        nextGoalBox.add(nextGoal, BorderLayout.CENTER);
        right.add(nextGoalBox);
        right.add(tech);
        right.add(goals);

        add(left,   BorderLayout.WEST);
        add(center, BorderLayout.CENTER);
        add(right,  BorderLayout.EAST);

        engine.addListener(e -> {
            if (e instanceof EngineEvent.WorldChanged
             || e instanceof EngineEvent.WorldReplaced
             || e instanceof EngineEvent.SpeedChanged) {
                refresh();
            }
        });
        refresh();
    }

    /** Shows {@code text} (e.g. "Saved “colony”") for 3 seconds. */
    public void toast(String text) {
        statusLabel.setText(text);
        statusClear.restart();
    }

    String statusText() { return statusLabel.getText(); }

    String pauseText() { return pauseLabel.getText(); }

    String nextGoalText() { return nextGoal.getText(); }

    JButton nextGoalButton() { return nextGoal; }

    /** "Next: Break Ground", or "All goals achieved". */
    static String nextGoalText(spacecolony.sim.World w) {
        var next = spacecolony.sim.GoalCatalog.nextGoals(w, 1);
        return next.isEmpty() ? "All goals achieved" : "Next: " + next.get(0).name();
    }

    private void refreshNextGoal() {
        var w = engine.world();
        var next = spacecolony.sim.GoalCatalog.nextGoals(w, 1);
        String text = nextGoalText(w);
        if (!text.equals(nextGoal.getText())) nextGoal.setText(text);
        nextGoal.setToolTipText(next.isEmpty() ? null : next.get(0).description() + "  (click for all goals)");
        double f = next.isEmpty() ? 1.0 : next.get(0).displayProgress(w);
        java.awt.Component old = ((BorderLayout) nextGoalBox.getLayout()).getLayoutComponent(BorderLayout.SOUTH);
        if (!(old instanceof ProgressBar pb) || Math.abs(pb.fraction() - f) > 1e-6) {
            if (old != null) nextGoalBox.remove(old);
            nextGoalBox.add(new ProgressBar(f, UiColors.INFO), BorderLayout.SOUTH);
            nextGoalBox.revalidate();
        }
    }

    /** "Paused: Mars Base runs out of WATER in 7 days", cut to {@code max} characters with an ellipsis. */
    static String pauseText(String reason, int max) {
        if (reason == null) return "";
        String t = "Paused: " + reason;
        return t.length() <= max ? t : t.substring(0, max - 1) + "…";
    }

    private JButton speedButton(String label, Speed s) {
        JButton b = new JButton(label);
        b.setFocusable(false);
        b.addActionListener(e -> engine.setSpeed(s));
        return b;
    }

    private JButton menuButton(String label, Runnable action) {
        JButton b = new JButton(label);
        b.setFocusable(false);
        b.addActionListener(e -> action.run());
        return b;
    }

    private void refresh() {
        long tick = engine.world().tick;
        long year = tick / 365;
        long day = tick % 365 + 1;
        tickLabel.setText(String.format("Tick %d  ·  Y%d D%d", tick, year, day));
        creditsLabel.setText("Credits: " + engine.world().credits);
        Speed sp = engine.speed();
        pauseBtn.setEnabled(sp != Speed.PAUSED);
        x1Btn.setEnabled(sp != Speed.X1);
        x4Btn.setEnabled(sp != Speed.X4);
        x16Btn.setEnabled(sp != Speed.X16);
        refreshNextGoal();
        String reason = engine.autoPause().reason();
        pauseLabel.setText(pauseText(reason, 60));
        pauseLabel.setToolTipText(reason == null ? null : "Paused: " + reason);
    }
}
