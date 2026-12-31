package spacecolony.options;

/** How finely the colony view is drawn (Plan 15 §3). */
public enum ColonyDetail {
    /** Twice the panel's size each way: native on a high-density screen, smoothed on others. */
    SHARP("Sharp", 2),
    /** A quarter of the pixels, for slower machines. */
    FAST("Fast", 1);

    private final String label;
    private final int scale;
    ColonyDetail(String label, int scale) { this.label = label; this.scale = scale; }

    public String label() { return label; }
    /** Pixels drawn per panel pixel, each way. */
    public int scale() { return scale; }
}
