package org.accessgraph.view;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Insets;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.geom.RoundRectangle2D;
import java.util.ArrayList;
import java.util.List;
import javax.swing.BorderFactory;
import javax.swing.JCheckBox;

/**
 * A check box drawn as a row with its label on the left and a sliding switch on the right. The knob moves
 * as well as changing colour, so the state never depends on colour alone.
 */
final class Switch extends JCheckBox {
    private static final int TRACK_WIDTH = 42;
    private static final int TRACK_HEIGHT = 26;
    private static final int KNOB = 22;
    private static final int LINE = 19;
    private final Anim.Value slide = new Anim.Value(this, 0, 360, Anim.SPRING);
    private final Anim.Value squeeze = new Anim.Value(this, 0, 160, Anim.SETTLE);
    private boolean ring;

    Switch(String text) {
        super(text);
        setOpaque(false);
        setFocusPainted(false);
        setFont(Ui.font(14, false));
        setForeground(Ui.INK);
        setBorder(BorderFactory.createEmptyBorder(8, 14, 8, 12));
        addItemListener(event -> slide.to(isSelected() ? 1 : 0));
        getModel().addChangeListener(event -> squeeze.to(getModel().isArmed() && getModel().isPressed() ? 1 : 0));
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

    private int textWidth() {
        Insets insets = getInsets();
        int width = getWidth() > 0 ? getWidth() : 312;
        return Math.max(40, width - insets.left - insets.right - TRACK_WIDTH - 12);
    }

    /** Breaks the label into lines that fit beside the switch. */
    private List<String> lines(FontMetrics metrics) {
        List<String> lines = new ArrayList<>();
        String line = "";
        for (String word : getText().split(" ")) {
            String longer = line.isEmpty() ? word : line + " " + word;
            if (!line.isEmpty() && metrics.stringWidth(longer) > textWidth()) {
                lines.add(line);
                line = word;
            } else {
                line = longer;
            }
        }
        lines.add(line);
        return lines;
    }

    @Override public Dimension getPreferredSize() {
        Insets insets = getInsets();
        int text = lines(getFontMetrics(getFont())).size() * LINE;
        return new Dimension(getWidth() > 0 ? getWidth() : 312, Math.max(46, text + insets.top + insets.bottom));
    }

    @Override protected void paintComponent(Graphics graphics) {
        Graphics2D g = Ui.smooth(graphics);
        try {
            Insets insets = getInsets();
            g.setFont(getFont());
            g.setColor(isEnabled() ? getForeground() : Ui.OFF);
            FontMetrics metrics = g.getFontMetrics();
            List<String> lines = lines(metrics);
            int y = (getHeight() - lines.size() * LINE) / 2 + (LINE + metrics.getAscent() - metrics.getDescent()) / 2;
            for (String line : lines) {
                g.drawString(line, insets.left, y);
                y += LINE;
            }

            if (!isEnabled()) {
                g.setComposite(AlphaComposite.SrcOver.derive(0.45f));
            }
            double on = slide.get();
            final double pressed = isEnabled() ? squeeze.get() : 0;
            double left = getWidth() - insets.right - TRACK_WIDTH;
            double top = (getHeight() - TRACK_HEIGHT) / 2.0;
            RoundRectangle2D track = new RoundRectangle2D.Double(left, top, TRACK_WIDTH, TRACK_HEIGHT, TRACK_HEIGHT,
                    TRACK_HEIGHT);
            if (ring) {
                g.setStroke(new BasicStroke(3f));
                g.setColor(new Color(0, 113, 227, 150));
                g.draw(Glass.inset(track, -2.5));
            }
            g.setColor(Ui.mix(Ui.OFF, Ui.ACCENT, on));
            g.fill(track);
            // While pressed the knob stretches toward the side it is about to move to.
            double width = KNOB + 5 * pressed;
            double travel = TRACK_WIDTH - 4 - width;
            RoundRectangle2D knob = new RoundRectangle2D.Double(left + 2 + Math.max(0, Math.min(1.08, on)) * travel,
                    top + 2, width, KNOB, KNOB, KNOB);
            Glass.shadow(g, knob, 3, 0.3f, 1, Color.BLACK);
            g.setColor(Color.WHITE);
            g.fill(knob);
        } finally {
            g.dispose();
        }
    }
}
