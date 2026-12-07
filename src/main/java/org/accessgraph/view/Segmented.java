package org.accessgraph.view;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.geom.RoundRectangle2D;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;
import javax.swing.ButtonGroup;
import javax.swing.JPanel;
import javax.swing.JToggleButton;

/**
 * A row of equal segments for switching between a few closely related views. The selection is a bright
 * thumb that slides from one segment to the next. A segment can carry a small count badge.
 */
final class Segmented extends JPanel {
    /** Room above the track for a badge to sit on a segment's corner. */
    private static final int HEADROOM = 6;
    private static final int TRACK = 36;
    private static final int INSET = 3;
    private static final Color BADGE = new Color(0xC9111E);
    private final List<Segment> segments = new ArrayList<>();
    private final ButtonGroup group = new ButtonGroup();
    private final Anim.Value thumb = new Anim.Value(this, 0, 480, Anim.SPRING);
    private final IntConsumer chosen;
    private int selected;

    /** {@code chosen} is told the index whenever the passenger picks a segment. */
    Segmented(IntConsumer chosen) {
        super(null);
        this.chosen = chosen;
        setOpaque(false);
    }

    void addSegment(String title) {
        int index = segments.size();
        Segment segment = new Segment(title);
        segment.addActionListener(event -> {
            if (index != selected) {
                select(index);
                chosen.accept(index);
            }
        });
        segments.add(segment);
        group.add(segment);
        add(segment);
        if (index == 0) {
            segment.setSelected(true);
        }
        revalidate();
    }

    /** Moves the selection without reporting it, for changes the program makes itself. */
    void select(int index) {
        selected = index;
        segments.get(index).setSelected(true);
        thumb.to(index);
        repaint();
    }

    /** Sets a segment's words, an optional badge, and the full name read out by assistive technology. */
    void describe(int index, String title, String badge, String accessibleName) {
        Segment segment = segments.get(index);
        segment.setText(title);
        segment.getAccessibleContext().setAccessibleName(accessibleName);
        if (badge != null && segment.badge == null) {
            segment.pop.jump(0);
            segment.pop.to(1);
        }
        segment.badge = badge;
        repaint();
    }

    @Override public Dimension getPreferredSize() {
        return new Dimension(0, HEADROOM + TRACK);
    }

    @Override public void doLayout() {
        if (segments.isEmpty()) {
            return;
        }
        double each = (getWidth() - 2 * INSET) / (double) segments.size();
        for (int index = 0; index < segments.size(); index++) {
            int left = INSET + (int) Math.round(index * each);
            int right = INSET + (int) Math.round((index + 1) * each);
            segments.get(index).setBounds(left, HEADROOM + INSET, right - left, TRACK - 2 * INSET);
        }
    }

    @Override protected void paintComponent(Graphics graphics) {
        if (segments.isEmpty()) {
            return;
        }
        Graphics2D g = Ui.smooth(graphics);
        try {
            RoundRectangle2D track = new RoundRectangle2D.Float(0, HEADROOM, getWidth(), TRACK, TRACK, TRACK);
            g.setColor(Ui.TRACK);
            g.fill(track);
            g.setStroke(new BasicStroke(1f));
            g.setColor(Ui.dark() ? new Color(255, 255, 255, 22) : new Color(0, 0, 0, 14));
            g.draw(Glass.inset(track, 0.5));

            double each = (getWidth() - 2 * INSET) / (double) segments.size();
            int tall = TRACK - 2 * INSET;
            RoundRectangle2D shape = new RoundRectangle2D.Double(INSET + thumb.get() * each, HEADROOM + INSET, each,
                    tall, tall, tall);
            Glass.shadow(g, shape, 5, 0.2f, 2);
            g.setColor(Ui.dark() ? Glass.white(0.24f) : Glass.white(0.95f));
            g.fill(shape);
            g.setColor(Ui.dark() ? Glass.white(0.1f) : Glass.white(1f));
            g.draw(Glass.inset(shape, 0.5));
        } finally {
            g.dispose();
        }
    }

    /** Badges are drawn last so that they sit over the corner of their segment. */
    @Override protected void paintChildren(Graphics graphics) {
        super.paintChildren(graphics);
        Graphics2D g = Ui.smooth(graphics);
        try {
            for (Segment segment : segments) {
                double size = segment.badge == null ? 0 : segment.pop.get();
                if (size <= 0) {
                    continue;
                }
                g.setFont(Ui.font(11, true));
                FontMetrics metrics = g.getFontMetrics();
                double width = Math.max(16, metrics.stringWidth(segment.badge) + 8) * size;
                double height = 16 * size;
                double centerX = segment.getX() + segment.getWidth() - 9;
                double centerY = HEADROOM + INSET + 3;
                RoundRectangle2D pill = new RoundRectangle2D.Double(centerX - width / 2, centerY - height / 2, width,
                        height, height, height);
                Glass.shadow(g, pill, 3, 0.3f, 1, BADGE);
                g.setColor(BADGE);
                g.fill(pill);
                if (size > 0.7) {
                    g.setColor(Color.WHITE);
                    g.drawString(segment.badge, (float) (centerX - metrics.stringWidth(segment.badge) / 2.0),
                            (float) (centerY + (metrics.getAscent() - metrics.getDescent()) / 2.0));
                }
            }
        } finally {
            g.dispose();
        }
    }

    private final class Segment extends JToggleButton {
        private final Anim.Value hover = new Anim.Value(this, 0, 240, Anim.SETTLE);
        private final Anim.Value press = new Anim.Value(this, 0, 110, Anim.SETTLE);
        /** The badge is painted by the whole control, partly outside this segment, so that is what repaints. */
        private final Anim.Value pop = new Anim.Value(Segmented.this, 0, 460, Anim.SPRING);
        private String badge;
        private boolean ring;

        Segment(String title) {
            super(title);
            setOpaque(false);
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setRolloverEnabled(true);
            setBorder(null);
            setForeground(Ui.INK);
            getModel().addChangeListener(event -> {
                hover.to(getModel().isRollover() ? 1 : 0);
                press.to(getModel().isArmed() && getModel().isPressed() ? 1 : 0);
            });
            addFocusListener(new FocusAdapter() {
                @Override public void focusGained(FocusEvent event) {
                    ring = Ui.fromKeyboard(event);
                    repaint();
                }

                @Override public void focusLost(FocusEvent event) {
                    ring = false;
                    repaint();
                }
            });
        }

        @Override protected void paintComponent(Graphics graphics) {
            Graphics2D g = Ui.smooth(graphics);
            try {
                double scale = 1 - 0.07 * press.get();
                g.translate(getWidth() / 2.0, getHeight() / 2.0);
                g.scale(scale, scale);
                g.translate(-getWidth() / 2.0, -getHeight() / 2.0);
                if (ring) {
                    g.setStroke(new BasicStroke(2f));
                    g.setColor(new Color(0, 113, 227, 170));
                    g.draw(new RoundRectangle2D.Float(1, 1, getWidth() - 2, getHeight() - 2, getHeight() - 2,
                            getHeight() - 2));
                }
                g.setFont(isSelected() ? Ui.semibold(12) : Ui.font(12, false));
                int alpha = isSelected() ? 255 : (int) Math.round(255 - 90 * hover.get());
                g.setColor(new Color(Ui.INK.getRed(), Ui.INK.getGreen(), Ui.INK.getBlue(), alpha));
                FontMetrics metrics = g.getFontMetrics();
                g.drawString(getText(), (float) ((getWidth() - metrics.stringWidth(getText())) / 2.0),
                        (float) ((getHeight() + metrics.getAscent() - metrics.getDescent()) / 2.0));
            } finally {
                g.dispose();
            }
        }
    }
}
