package org.accessgraph.view;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.Graphics;
import java.awt.LinearGradientPaint;
import java.awt.Shape;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import javax.swing.JButton;

/**
 * A capsule-shaped button that lifts under the pointer and gives when pressed. Its bounds reach
 * {@link #pad()} pixels past the capsule so that the shadow and focus ring have room.
 */
final class GlassButton extends JButton implements Glass.Padded {
    enum Kind {
        /** Filled with the accent colour: the one main action of a view. */
        TINT(8, 40, 22),
        /** A piece of glass of its own, for controls floating over the map. */
        GLASS(10, 38, 16),
        /** A thin fill for secondary actions that rest on a glass panel. */
        PLAIN(8, 36, 14),
        /** No background until hovered, for symbols grouped inside one glass capsule. */
        BARE(0, 42, 0);

        final int pad;
        final int height;
        final int inset;

        Kind(int pad, int height, int inset) {
            this.pad = pad;
            this.height = height;
            this.inset = inset;
        }
    }

    private final Kind kind;
    private final Anim.Value hover = new Anim.Value(this, 0, 240, Anim.SETTLE);
    private final Anim.Value press = new Anim.Value(this, 0, 110, Anim.SETTLE);
    private final Anim.Value sheen = new Anim.Value(this, 0, 800, Anim.SMOOTH);
    private final Anim.Entrance entrance = new Anim.Entrance(this, 0.88, 0.5, 0.5);
    private int height;
    private int pad;
    private Shape glyph;
    /** True when the button shows its symbol alone and keeps its words for tool tips and assistive technology. */
    private boolean symbolOnly;
    private boolean ring;

    GlassButton(String text, Kind kind) {
        super(text);
        this.kind = kind;
        height = kind.height;
        pad = kind.pad;
        setOpaque(false);
        setContentAreaFilled(false);
        setBorderPainted(false);
        setFocusPainted(false);
        setRolloverEnabled(true);
        setBorder(null);
        setForeground(kind == Kind.TINT ? Color.WHITE : Ui.INK);
        setFont(kind == Kind.BARE ? Ui.font(21, false) : kind == Kind.PLAIN ? Ui.font(14, false)
                : Ui.semibold(kind == Kind.GLASS ? 13 : 14));
        getModel().addChangeListener(event -> {
            boolean over = getModel().isRollover() && isEnabled();
            if (over && hover.target() == 0 && kind == Kind.TINT) {
                sheen.jump(0);
                sheen.to(1);
            }
            hover.to(over ? 1 : 0);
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

    /** A shorter or taller capsule than the kind's default. */
    GlassButton height(int pixels) {
        height = pixels;
        return this;
    }

    /** A small symbol drawn before the text, in a 14-pixel box. */
    GlassButton glyph(Shape symbol) {
        glyph = symbol;
        return this;
    }

    /**
     * Shows a symbol alone, in an 18-pixel box at the middle of a button as wide as it is tall. The button's
     * words are not drawn; they stay as its name for assistive technology and become its tool tip.
     */
    GlassButton symbol(Shape symbol) {
        glyph = symbol;
        symbolOnly = true;
        setToolTipText(getText());
        return this;
    }

    /** An arrowhead pointing up and to the right, the usual sign for "my location". */
    static Shape locationArrow() {
        Path2D arrow = new Path2D.Double();
        arrow.moveTo(0.5, 6.2);
        arrow.lineTo(13.5, 0.5);
        arrow.lineTo(7.8, 13.5);
        arrow.lineTo(6.3, 7.7);
        arrow.closePath();
        return arrow;
    }

    void enter(int delay, double dx, double dy) {
        entrance.play(delay, 620, dx, dy);
    }

    @Override public int pad() {
        return pad;
    }

    /** Less room around the capsule, for a small button set inside another control. */
    GlassButton padding(int pixels) {
        pad = pixels;
        return this;
    }

    @Override public Dimension getPreferredSize() {
        if (isPreferredSizeSet()) {
            return super.getPreferredSize();
        }
        FontMetrics metrics = getFontMetrics(getFont());
        int content = metrics.stringWidth(getText()) + (glyph == null ? 0 : 20);
        int width = kind == Kind.BARE || symbolOnly ? height : content + 2 * kind.inset;
        return new Dimension(width + 2 * pad, height + 2 * pad);
    }

    @Override public Dimension getMinimumSize() {
        return getPreferredSize();
    }

    @Override public Dimension getMaximumSize() {
        return getPreferredSize();
    }

    private RoundRectangle2D shape() {
        int tall = getHeight() - 2 * pad;
        return new RoundRectangle2D.Float(pad, pad, getWidth() - 2 * pad, tall, tall, tall);
    }

    @Override public boolean contains(int x, int y) {
        return shape().contains(x, y);
    }

    @Override public void paint(Graphics graphics) {
        if (entrance.resting()) {
            super.paint(graphics);
            return;
        }
        Graphics2D moved = entrance.begin(graphics);
        if (moved == null) {
            return;
        }
        try {
            super.paint(moved);
        } finally {
            moved.dispose();
        }
    }

    @Override protected void paintComponent(Graphics graphics) {
        Graphics2D g = Ui.smooth(graphics);
        try {
            float over = (float) hover.get();
            float down = (float) press.get();
            RoundRectangle2D shape = shape();
            // Grow by a pixel or so under the pointer and shrink when pressed, whatever the button's width.
            double grow = (over * 3 - down * 5) / Math.max(40, shape.getWidth());
            g.translate(getWidth() / 2.0, getHeight() / 2.0 - over * (kind == Kind.BARE ? 0 : 1));
            g.scale(1 + grow, 1 + grow);
            g.translate(-getWidth() / 2.0, -getHeight() / 2.0);
            if (!isEnabled()) {
                g.setComposite(AlphaComposite.SrcOver.derive(0.5f));
            }
            switch (kind) {
                case TINT:
                    paintTint(g, shape, over, down);
                    break;
                case GLASS:
                    paintGlass(g, shape, over, down);
                    break;
                case PLAIN:
                    paintPlain(g, shape, over);
                    break;
                default: paintBare(g, shape, over, down);
            }
            if (ring) {
                // A button with no room around it carries its ring just inside its edge, where it is not cut off.
                g.setStroke(new BasicStroke(kind == Kind.BARE ? 2f : 3f));
                g.setColor(new Color(0, 113, 227, 150));
                g.draw(Glass.inset(shape, kind == Kind.BARE ? 2.5 : -2.5));
            }
            paintLabel(g, shape);
        } finally {
            g.dispose();
        }
    }

    private void paintTint(Graphics2D g, RoundRectangle2D shape, float over, float down) {
        Glass.shadow(g, shape, 6, 0.3f + 0.12f * over, 3, Ui.ACCENT);
        g.setColor(Ui.mix(Ui.ACCENT, Color.WHITE, 0.1 * down));
        g.fill(shape);
        double sweep = sheen.get();
        if (sweep > 0 && sweep < 1) {
            // A slanted band of light crossing the button once, left to right.
            float middle = (float) (shape.getX() + (sweep * 1.6 - 0.3) * shape.getWidth());
            g.setPaint(new LinearGradientPaint(middle - 36, 0, middle + 36, 14, new float[]{0f, 0.5f, 1f},
                    new Color[]{Glass.white(0f), Glass.white(0.28f), Glass.white(0f)}));
            g.fill(shape);
        }
        g.setStroke(new BasicStroke(1f));
        g.setPaint(new GradientPaint(0, (float) shape.getMinY(), Glass.white(0.5f), 0, (float) shape.getCenterY(),
                Glass.white(0f)));
        g.draw(Glass.inset(shape, 0.75));
    }

    private void paintGlass(Graphics2D g, RoundRectangle2D shape, float over, float down) {
        Glass.shadow(g, shape, pad - 3, 0.3f + 0.1f * over, 2);
        float top = Math.min(1f, 0.74f + 0.1f * over + 0.2f * down);
        float bottom = Math.min(1f, 0.52f + 0.14f * over + 0.36f * down);
        boolean scene = Glass.surface(g, this, this, shape, top, bottom);
        Glass.edge(g, shape, (top + bottom) / 2, scene);
    }

    private void paintPlain(Graphics2D g, RoundRectangle2D shape, float over) {
        Glass.shadow(g, shape, 3, 0.1f + 0.06f * over, 1);
        g.setColor(Glass.raised(0.74f + 0.22f * over));
        g.fill(shape);
        g.setStroke(new BasicStroke(1f));
        g.setColor(Glass.raised(0.7f));
        g.draw(Glass.inset(shape, 0.5));
    }

    private void paintBare(Graphics2D g, RoundRectangle2D shape, float over, float down) {
        if (over <= 0 || !isEnabled()) {
            return;
        }
        g.setColor(Glass.raised(0.7f * over + 0.2f * down));
        g.fill(Glass.inset(shape, 4));
    }

    private void paintLabel(Graphics2D g, RoundRectangle2D shape) {
        g.setFont(getFont());
        g.setColor(getForeground());
        if (symbolOnly) {
            Graphics2D symbol = (Graphics2D) g.create();
            symbol.translate(shape.getCenterX() - 9, shape.getCenterY() - 9);
            symbol.fill(glyph);
            symbol.dispose();
            return;
        }
        if (kind == Kind.BARE && ("+".equals(getText()) || "−".equals(getText()))) {
            // Plus and minus are drawn as strokes, so they stay centred and equally heavy at any size.
            double x = shape.getCenterX();
            double y = shape.getCenterY();
            g.setStroke(new BasicStroke(1.9f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.draw(new Line2D.Double(x - 6.5, y, x + 6.5, y));
            if ("+".equals(getText())) {
                g.draw(new Line2D.Double(x, y - 6.5, x, y + 6.5));
            }
            return;
        }
        FontMetrics metrics = g.getFontMetrics();
        String text = getText();
        int content = metrics.stringWidth(text) + (glyph == null ? 0 : 20);
        double x = shape.getCenterX() - content / 2.0;
        double baseline = shape.getCenterY() + (metrics.getAscent() - metrics.getDescent()) / 2.0;
        if (glyph != null) {
            Graphics2D symbol = (Graphics2D) g.create();
            symbol.translate(x, shape.getCenterY() - 7);
            symbol.fill(glyph);
            symbol.dispose();
            x += 20;
        }
        g.drawString(text, (float) x, (float) baseline);
    }
}
