package org.accessgraph.view;

import java.awt.AWTEvent;
import java.awt.AlphaComposite;
import java.awt.Component;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GraphicsConfiguration;
import java.awt.GraphicsEnvironment;
import java.awt.LayoutManager;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Toolkit;
import java.awt.event.AWTEventListener;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import javax.swing.BorderFactory;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;

/**
 * A rounded sheet of glass that floats above a {@link Glass.Backdrop} and holds other controls. Its bounds
 * reach {@link #pad()} pixels past the glass on every side so that it can paint its own shadow there.
 */
class GlassSurface extends JPanel implements Glass.Padded {
    private final int radius;
    private final int pad;
    private final float top;
    private final float bottom;
    private final Anim.Entrance entrance = new Anim.Entrance(this);
    private final Anim.Value glow = new Anim.Value(this, 0, 320, Anim.SMOOTH);
    private final AWTEventListener pointerWatch = this::pointerMoved;
    private final Skin skin = new Skin();
    private boolean keepsContents;
    private boolean holding;
    private BufferedImage contents;
    private double contentsScale;
    private boolean followsPointer;
    private Point pointer;

    /** {@code top} and {@code bottom} set how milky the glass is; see {@link Glass#surface}. */
    GlassSurface(LayoutManager layout, int radius, int pad, float top, float bottom) {
        super(layout);
        this.radius = radius;
        this.pad = pad;
        this.top = top;
        this.bottom = bottom;
        setOpaque(false);
        setBorder(BorderFactory.createEmptyBorder(pad, pad, pad, pad));
        // Glass is solid to the pointer: without listeners of its own, clicks and scrolling on its empty
        // areas would pass through to whatever lies underneath.
        addMouseListener(new MouseAdapter() { });
        addMouseWheelListener(event -> { });
    }

    @Override public int pad() {
        return pad;
    }

    /** Lets a pool of light follow the pointer across this surface. */
    void followPointer() {
        followsPointer = true;
    }

    /**
     * Keeps a picture of everything inside the surface. A surface with a lot in it can then follow a moving
     * backdrop cheaply: see {@link #holdContents}.
     */
    void keepContents() {
        keepsContents = true;
    }

    /**
     * While held, painting reuses the saved picture of the contents and redraws only the glass behind them.
     * Whoever moves the backdrop holds the contents around each frame it paints itself; every other repaint
     * still paints the contents afresh, so a change inside the surface is never missed.
     */
    void holdContents(boolean hold) {
        holding = hold;
    }

    /** Plays the arrival: the surface fades in while sliding from {@code dx}, {@code dy} pixels away. */
    void enter(int delay, double dx, double dy) {
        entrance.play(delay, 760, dx, dy);
    }

    void shake() {
        entrance.shake();
    }

    RoundRectangle2D shape() {
        return new RoundRectangle2D.Float(pad, pad, getWidth() - 2 * pad, getHeight() - 2 * pad,
                2 * radius, 2 * radius);
    }

    /** Clicks on the shadow fall through to whatever is underneath. */
    @Override public boolean contains(int x, int y) {
        return shape().contains(x, y);
    }

    @Override public void addNotify() {
        super.addNotify();
        if (followsPointer && !GraphicsEnvironment.isHeadless()) {
            Toolkit.getDefaultToolkit().addAWTEventListener(pointerWatch, AWTEvent.MOUSE_MOTION_EVENT_MASK);
        }
    }

    @Override public void removeNotify() {
        if (followsPointer && !GraphicsEnvironment.isHeadless()) {
            Toolkit.getDefaultToolkit().removeAWTEventListener(pointerWatch);
        }
        super.removeNotify();
    }

    /** Children take the mouse events over them, so the pointer is watched for the whole window instead. */
    private void pointerMoved(AWTEvent event) {
        if (!(event instanceof MouseEvent) || !isShowing()) {
            return;
        }
        MouseEvent mouse = (MouseEvent) event;
        Component source = mouse.getComponent();
        if (source == null || SwingUtilities.getWindowAncestor(source) != SwingUtilities.getWindowAncestor(this)) {
            return;
        }
        Point here = SwingUtilities.convertPoint(source, mouse.getPoint(), this);
        if (shape().contains(here)) {
            pointer = here;
            glow.to(1);
            repaint();
        } else {
            glow.to(0);
        }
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

    @Override protected void paintChildren(Graphics graphics) {
        if (!keepsContents || getWidth() < 1 || getHeight() < 1) {
            super.paintChildren(graphics);
            return;
        }
        GraphicsConfiguration display = getGraphicsConfiguration();
        double sharp = display == null ? 1 : display.getDefaultTransform().getScaleX();
        int wide = (int) Math.ceil(getWidth() * sharp);
        int tall = (int) Math.ceil(getHeight() * sharp);
        boolean blank = contents == null || contents.getWidth() != wide || contents.getHeight() != tall
                || contentsScale != sharp;
        if (blank) {
            contents = new BufferedImage(wide, tall, BufferedImage.TYPE_INT_ARGB_PRE);
            contentsScale = sharp;
        }
        if (blank || !holding) {
            // Repaint the part that was asked for, or all of a new picture, onto a cleared patch.
            Rectangle patch = blank ? null : graphics.getClipBounds();
            if (patch == null) {
                patch = new Rectangle(0, 0, getWidth(), getHeight());
            }
            Graphics2D pen = contents.createGraphics();
            pen.scale(sharp, sharp);
            pen.setClip(patch);
            pen.setComposite(AlphaComposite.Clear);
            pen.fill(patch);
            pen.setComposite(AlphaComposite.SrcOver);
            super.paintChildren(pen);
            pen.dispose();
        }
        Graphics2D exact = (Graphics2D) graphics.create();
        exact.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        exact.scale(1 / sharp, 1 / sharp);
        exact.drawImage(contents, 0, 0, null);
        exact.dispose();
    }

    @Override protected void paintComponent(Graphics graphics) {
        Graphics2D g = Ui.smooth(graphics);
        try {
            RoundRectangle2D shape = shape();
            boolean scene = Glass.surface(g, this, this, shape, top, bottom);
            Glass.glow(g, shape, pointer, (float) glow.get());
            // The shadow and rim never change while the size stays the same, so they are painted once and kept.
            skin.paint(g, this, scene ? 1 : 0, pen -> {
                Glass.shadow(pen, shape, Math.max(2, pad - 3), 0.42f, 3);
                Glass.edge(pen, shape, (top + bottom) / 2, scene);
            });
        } finally {
            g.dispose();
        }
    }
}
