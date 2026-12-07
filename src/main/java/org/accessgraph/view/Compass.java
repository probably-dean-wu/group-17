package org.accessgraph.view;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.RenderingHints;
import java.awt.event.ActionEvent;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import java.util.function.DoubleConsumer;
import javax.accessibility.AccessibleRole;
import javax.swing.AbstractAction;
import javax.swing.KeyStroke;

/**
 * A compass floating over the map. Its dial turns with the map, so the red mark always points north, and the
 * letters in the middle name the direction at the top of the map. Dragging across it turns the map, and a
 * click, or Enter, glides the map back to north up. The arrow keys turn the map a step at a time.
 */
final class Compass extends Painted implements Glass.Padded {
    private static final int PAD = 10;
    private static final int SIZE = 44;
    private static final Color NORTH = new Color(0xFF453A);
    private static final String[] LETTERS = {"N", "NE", "E", "SE", "S", "SW", "W", "NW"};
    private static final String[] WORDS = {"North", "North-east", "East", "South-east", "South", "South-west", "West",
            "North-west"};
    /** How far the map turns for each pixel dragged across the compass, and for each press of an arrow key. */
    private static final double TURN_PER_PIXEL = 1.5;
    private static final double TURN_PER_KEY = 15;
    private final Skin skin = new Skin();
    private final Anim.Value hover = new Anim.Value(this, 0, 240, Anim.SETTLE);
    private double bearing;
    private boolean ring;
    private Point held;
    private boolean dragged;

    /**
     * Creates the compass, which turns the map and points it north.
     *
     * @param turn  asked to turn the map clockwise by a number of degrees
     * @param north asked to put north back at the top
     */
    Compass(DoubleConsumer turn, Runnable north) {
        super(AccessibleRole.PUSH_BUTTON);
        setFocusable(true);
        setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        setToolTipText("Drag to turn the map. Click to put north at the top.");
        MouseAdapter mouse = new MouseAdapter() {
            @Override public void mouseEntered(MouseEvent event) {
                hover.to(1);
            }

            @Override public void mouseExited(MouseEvent event) {
                hover.to(0);
            }

            @Override public void mousePressed(MouseEvent event) {
                held = event.getPoint();
                dragged = false;
                requestFocusInWindow(FocusEvent.Cause.MOUSE_EVENT);
            }

            @Override public void mouseDragged(MouseEvent event) {
                if (held == null) {
                    return;
                }
                int across = event.getX() - held.x;
                // A hand is never quite still, so a few pixels of movement still count as a click.
                if (!dragged && Math.abs(across) < 4) {
                    return;
                }
                dragged = true;
                held = event.getPoint();
                turn.accept(across * TURN_PER_PIXEL);
            }

            @Override public void mouseReleased(MouseEvent event) {
                if (held != null && !dragged) {
                    north.run();
                }
                held = null;
            }
        };
        addMouseListener(mouse);
        addMouseMotionListener(mouse);
        bind("ENTER", "north", north);
        bind("SPACE", "north", north);
        bind("LEFT", "left", () -> turn.accept(-TURN_PER_KEY));
        bind("RIGHT", "right", () -> turn.accept(TURN_PER_KEY));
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

    private void bind(String key, String name, Runnable action) {
        getInputMap(WHEN_FOCUSED).put(KeyStroke.getKeyStroke(key), name);
        getActionMap().put(name, new AbstractAction() {
            @Override public void actionPerformed(ActionEvent event) {
                action.run();
            }
        });
    }

    /** Shows the direction at the top of the map, in degrees clockwise from north. */
    void setBearing(double degrees) {
        if (degrees == bearing) {
            return;
        }
        bearing = degrees;
        repaint();
    }

    double bearing() {
        return bearing;
    }

    /** The direction at the top of the map, to the nearest of eight. */
    private int heading() {
        return (int) Math.round(bearing / 45) % 8;
    }

    @Override String described() {
        return "Compass. " + WORDS[heading()] + " is at the top of the map."
                + (bearing == 0 ? "" : " Press Enter to put north at the top.");
    }

    @Override public int pad() {
        return PAD;
    }

    @Override public Dimension getPreferredSize() {
        return new Dimension(SIZE + 2 * PAD, SIZE + 2 * PAD);
    }

    private RoundRectangle2D disc() {
        return new RoundRectangle2D.Float(PAD, PAD, SIZE, SIZE, SIZE, SIZE);
    }

    /** Only the disc itself takes clicks; its shadow lets them through to the map. */
    @Override public boolean contains(int x, int y) {
        return disc().contains(x, y);
    }

    @Override protected void paintComponent(Graphics graphics) {
        Graphics2D g = Ui.smooth(graphics);
        try {
            g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
            float over = (float) hover.get();
            RoundRectangle2D disc = disc();
            float top = 0.74f + 0.1f * over;
            float bottom = 0.52f + 0.14f * over;
            boolean scene = Glass.surface(g, this, this, disc, top, bottom);
            skin.paint(g, this, scene ? 1 : 0, pen -> {
                Glass.shadow(pen, disc, PAD - 3, 0.3f, 2);
                Glass.edge(pen, disc, 0.63f, scene);
            });

            // The dial turns against the map's turn, so its red mark stays over north.
            Graphics2D dial = (Graphics2D) g.create();
            dial.translate(disc.getCenterX(), disc.getCenterY());
            dial.rotate(-Math.toRadians(bearing));
            for (int mark = 1; mark < 12; mark++) {
                boolean quarter = mark % 3 == 0;
                dial.setColor(quarter ? Ui.INK : Ui.MUTED);
                dial.setStroke(new BasicStroke(quarter ? 1.5f : 1.1f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                double turn = Math.toRadians(30 * mark);
                double inner = quarter ? 14.2 : 15.8;
                dial.draw(new Line2D.Double(Math.sin(turn) * inner, -Math.cos(turn) * inner, Math.sin(turn) * 18.2,
                        -Math.cos(turn) * 18.2));
            }
            Path2D.Double needle = new Path2D.Double();
            needle.moveTo(0, -19.6);
            needle.lineTo(-3.6, -13.4);
            needle.lineTo(3.6, -13.4);
            needle.closePath();
            dial.setColor(NORTH);
            dial.fill(needle);
            dial.dispose();

            String letters = LETTERS[heading()];
            g.setFont(Ui.semibold(letters.length() == 1 ? 16 : 12));
            g.setColor(Ui.INK);
            FontMetrics metrics = g.getFontMetrics();
            g.drawString(letters, (float) (disc.getCenterX() - metrics.stringWidth(letters) / 2.0),
                    (float) (disc.getCenterY() + (metrics.getAscent() - metrics.getDescent()) / 2.0));
            if (ring) {
                g.setStroke(new BasicStroke(3f));
                g.setColor(new Color(0, 113, 227, 150));
                g.draw(Glass.inset(disc, -2.5));
            }
        } finally {
            g.dispose();
        }
    }
}
