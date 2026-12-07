package org.accessgraph.view;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.geom.RoundRectangle2D;
import javax.swing.BorderFactory;
import javax.swing.JPasswordField;
import javax.swing.JTextField;

/** Rounded text fields with a focus ring that fades in. */
final class Fields {
    /** Room around each field for its focus ring. */
    static final int PAD = 4;
    private static final int RADIUS = 13;

    private Fields() { }

    static JTextField text(int columns) {
        return new Text(columns);
    }

    static JPasswordField password(int columns) {
        return new Password(columns);
    }

    private static Anim.Value prepare(JTextField field) {
        field.setOpaque(false);
        field.setFont(Ui.font(15, false));
        field.setForeground(Ui.INK);
        field.setCaretColor(Ui.ACCENT);
        field.setSelectionColor(new Color(0, 113, 227, 70));
        field.setBorder(BorderFactory.createEmptyBorder(PAD + 10, PAD + 14, PAD + 10, PAD + 14));
        Anim.Value focus = new Anim.Value(field, 0, 240, Anim.SMOOTH);
        field.addFocusListener(new FocusAdapter() {
            @Override public void focusGained(FocusEvent event) {
                focus.to(1);
            }

            @Override public void focusLost(FocusEvent event) {
                focus.to(0);
            }
        });
        return focus;
    }

    private static void paintBox(Graphics graphics, JTextField field, double focus) {
        Graphics2D g = Ui.smooth(graphics);
        try {
            RoundRectangle2D shape = new RoundRectangle2D.Float(PAD + 0.5f, PAD + 0.5f, field.getWidth() - 2 * PAD - 1,
                    field.getHeight() - 2 * PAD - 1, 2 * RADIUS, 2 * RADIUS);
            if (focus > 0) {
                g.setStroke(new BasicStroke(4f));
                g.setColor(new Color(0, 113, 227, (int) Math.round(72 * focus)));
                g.draw(Glass.inset(shape, -2));
            }
            g.setColor(Glass.raised((float) (0.8 + 0.19 * focus)));
            g.fill(shape);
            g.setStroke(new BasicStroke(1f));
            g.setColor(Ui.mix(Ui.OFF, Ui.ACCENT, focus));
            g.draw(shape);
        } finally {
            g.dispose();
        }
    }

    private static final class Text extends JTextField implements Glass.Padded {
        private final Anim.Value focus;

        Text(int columns) {
            super(columns);
            focus = prepare(this);
        }

        @Override public int pad() {
            return PAD;
        }

        @Override protected void paintComponent(Graphics graphics) {
            paintBox(graphics, this, focus.get());
            super.paintComponent(graphics);
        }
    }

    private static final class Password extends JPasswordField implements Glass.Padded {
        private final Anim.Value focus;

        Password(int columns) {
            super(columns);
            focus = prepare(this);
        }

        @Override public int pad() {
            return PAD;
        }

        @Override protected void paintComponent(Graphics graphics) {
            paintBox(graphics, this, focus.get());
            super.paintComponent(graphics);
        }
    }
}
