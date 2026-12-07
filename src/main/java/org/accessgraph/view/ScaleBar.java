package org.accessgraph.view;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.RoundRectangle2D;
import java.util.Locale;
import javax.accessibility.AccessibleRole;
import javax.swing.Timer;
import org.accessgraph.use_case.station_map.MapScale;
import org.accessgraph.use_case.station_map.MapViewport;

/**
 * A scale bar for the map. It fades in whenever the zoom changes, to show how far things are at the new
 * zoom, and fades out again a moment after the zooming stops. It draws straight onto the map with no
 * background, and lets clicks through to the map beneath.
 *
 * <p>How visible it is follows from the time of the last zoom, worked out afresh at each paint. While the
 * map is zooming it is painted with every frame of the map anyway, so it asks for no painting of its own
 * then; a slow timer keeps the fade moving only when nothing else is painting.
 */
final class ScaleBar extends Painted {
    /** The longest the bar itself gets; the distance shown is the largest round one that fits in this. */
    static final int LONGEST = 120;
    private static final int LEFT = 10;
    private static final int BAR_TOP = 21;
    private static final int BAR_HEIGHT = 5;
    private static final long FADE_IN_NANOS = 200_000_000L;
    private static final long LINGER_NANOS = 1_800_000_000L;
    private static final long FADE_OUT_NANOS = 450_000_000L;
    /** How long after another paint the fade still counts as being kept moving by it. */
    private static final long RECENT_NANOS = 60_000_000L;
    private final Timer fade = new Timer(33, event -> keepFading());
    private MapScale scale;
    private double zoom = Double.NaN;
    /** When the scale began to appear and when the zoom last changed; zero for never. */
    private long appearedAt;
    private long zoomedAt;
    private long paintedAt;

    ScaleBar() {
        super(AccessibleRole.LABEL);
    }

    @Override String described() {
        return scale == null ? "Map scale" : "Map scale: " + scale.getLabel();
    }

    /**
     * Brings the scale up to date with the view, and shows it if the zoom has changed since the last time.
     *
     * @param painting whether the caller is about to paint the whole map itself, so no repaint need be asked for
     */
    void show(MapViewport view, boolean painting) {
        boolean zoomed = !Double.isNaN(zoom) && view.getZoom() != zoom;
        zoom = view.getZoom();
        scale = MapScale.fitting(view.metresPerPixel(), LONGEST,
                MapScale.usesMiles(Locale.getDefault(Locale.Category.FORMAT)));
        if (zoomed) {
            long now = System.nanoTime();
            // Coming back while it is still fading out, it carries on from how visible it is.
            appearedAt = now - (long) (visible(now) * FADE_IN_NANOS);
            zoomedAt = now;
            if (!fade.isRunning()) {
                fade.start();
            }
        }
        if (!painting && (zoomed || showing())) {
            repaint();
        }
    }

    /** Puts the scale away at once, for when the map is closed. */
    void clear() {
        fade.stop();
        zoomedAt = 0;
        zoom = Double.NaN;
        repaint();
    }

    /** Whether the scale is on show or on its way out, as opposed to put away. */
    boolean showing() {
        return zoomedAt != 0 && System.nanoTime() - zoomedAt < LINGER_NANOS + FADE_OUT_NANOS;
    }

    /** The distance the bar stands for, in words; empty before the map has been shown. */
    String label() {
        return scale == null ? "" : scale.getLabel();
    }

    /** How visible the scale is at a moment in time, from 0 for hidden to 1 for fully shown. */
    private double visible(long now) {
        if (zoomedAt == 0) {
            return 0;
        }
        // Without animation it is simply there until its time is up.
        if (!Anim.enabled()) {
            return now - zoomedAt < LINGER_NANOS ? 1 : 0;
        }
        double in = (now - appearedAt) / (double) FADE_IN_NANOS;
        double out = 1 - (now - zoomedAt - LINGER_NANOS) / (double) FADE_OUT_NANOS;
        return Math.max(0, Math.min(1, Math.min(in, out)));
    }

    /** Repaints while the scale is fading, unless the map's own frames are already doing so. */
    private void keepFading() {
        long now = System.nanoTime();
        if (!showing()) {
            fade.stop();
            repaint();
        } else if (now - paintedAt > RECENT_NANOS && (now - appearedAt < FADE_IN_NANOS + RECENT_NANOS
                || now - zoomedAt > LINGER_NANOS - RECENT_NANOS)) {
            repaint();
        }
    }

    @Override public Dimension getPreferredSize() {
        return new Dimension(LEFT + LONGEST + 56, BAR_TOP + BAR_HEIGHT + 6);
    }

    /** The scale is only looked at, so the pointer passes through it to the map. */
    @Override public boolean contains(int x, int y) {
        return false;
    }

    @Override protected void paintComponent(Graphics graphics) {
        long now = System.nanoTime();
        paintedAt = now;
        double alpha = visible(now);
        if (scale == null || alpha <= 0) {
            return;
        }
        Graphics2D g = Ui.smooth(graphics);
        try {
            g.setComposite(AlphaComposite.SrcOver.derive((float) alpha));
            g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
            final Color ink = Ui.INK;
            // A pale surround in the light appearance and a dark one in the dark keeps it readable on any map.
            Color surround = Ui.dark() ? new Color(20, 22, 26, 215) : new Color(255, 255, 255, 225);
            double length = scale.getPixels();
            RoundRectangle2D bar = new RoundRectangle2D.Double(LEFT, BAR_TOP, length, BAR_HEIGHT, BAR_HEIGHT,
                    BAR_HEIGHT);
            g.setColor(surround);
            g.setStroke(new BasicStroke(3.5f));
            g.draw(bar);
            g.fill(bar);
            // The first half is filled, which marks the halfway distance.
            Graphics2D half = (Graphics2D) g.create();
            half.clipRect(LEFT, BAR_TOP, (int) Math.round(length / 2), BAR_HEIGHT);
            half.setColor(ink);
            half.fill(bar);
            half.dispose();
            g.setColor(ink);
            g.setStroke(new BasicStroke(1.2f));
            g.draw(bar);

            g.setFont(Ui.semibold(11));
            FontMetrics metrics = g.getFontMetrics();
            int baseline = BAR_TOP - 6;
            String far = scale.getLabel();
            write(g, "0", LEFT - metrics.stringWidth("0") / 2f, baseline, ink, surround);
            write(g, far, (float) (LEFT + length - metrics.stringWidth(far) / 2f), baseline, ink, surround);
        } finally {
            g.dispose();
        }
    }

    /** Text with its surround, stamped a little way off in each direction before the text itself. */
    private static void write(Graphics2D g, String text, float x, float baseline, Color ink, Color surround) {
        g.setColor(surround);
        for (int dx = -1; dx <= 1; dx++) {
            for (int dy = -1; dy <= 1; dy++) {
                if (dx != 0 || dy != 0) {
                    g.drawString(text, x + dx, baseline + dy);
                }
            }
        }
        g.setColor(ink);
        g.drawString(text, x, baseline);
    }
}
