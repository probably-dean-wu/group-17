package org.accessgraph.view;

import java.awt.BasicStroke;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.geom.RoundRectangle2D;

/**
 * A group of rows or a block of text resting on a glass panel. It is a thin, light fill and not a second
 * sheet of glass, so text on it stays easy to read. Its contents are stacked top to bottom.
 */
final class Card extends Stack {
    static final int PAD = 8;
    private static final int RADIUS = 16;
    private final Anim.Entrance entrance = new Anim.Entrance(this, 0.92, 0.5, 0.5);
    private final Skin skin = new Skin();

    /** {@code inset} is the space between the card's edge and its contents. */
    Card(int gap, int inset) {
        super(gap, PAD + inset, PAD + inset, PAD + inset, PAD + inset);
    }

    Card() {
        this(0, 0);
    }

    @Override public int pad() {
        return PAD;
    }

    /** Makes the card appear again, to show that its contents have just changed. */
    void appear() {
        entrance.play(0, 480, 0, 0);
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
            RoundRectangle2D shape = new RoundRectangle2D.Float(PAD, PAD, getWidth() - 2 * PAD,
                    getHeight() - 2 * PAD, 2 * RADIUS, 2 * RADIUS);
            boolean solid = Ui.reduceTransparency();
            skin.paint(g, this, solid ? 1 : 0, pen -> {
                Glass.shadow(pen, shape, 6, 0.07f, 2);
                pen.setColor(Glass.raised(solid ? 1f : 0.68f));
                pen.fill(shape);
                pen.setStroke(new BasicStroke(1f));
                pen.setColor(Glass.raised(0.6f));
                pen.draw(Glass.inset(shape, 0.5));
            });
        } finally {
            g.dispose();
        }
    }
}
