package org.accessgraph.view;

import java.awt.AlphaComposite;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Insets;
import java.awt.Rectangle;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.JPanel;
import javax.swing.JViewport;
import javax.swing.Scrollable;
import javax.swing.SwingUtilities;

/**
 * Stacks components top to bottom at full width, each as tall as it needs to be at that width, so wrapped
 * text is measured correctly. A {@link Glass.Padded} child is given extra room around its box for its shadow.
 */
class Stack extends JPanel implements Scrollable, Glass.Padded {
    private static final int ASSUMED_WIDTH = 360;
    private static final int STAGGER_MILLIS = 55;
    private static final int RISE_MILLIS = 460;
    private final int gap;
    private int pad;
    private double elapsed = -1;
    private Anim running;

    Stack(int gap, int top, int left, int bottom, int right) {
        super(null);
        this.gap = gap;
        setOpaque(false);
        setBorder(BorderFactory.createEmptyBorder(top, left, bottom, right));
    }

    Stack(int gap) {
        this(gap, 0, 0, 0, 0);
    }

    /** Keeps {@code pixels} clear around the stack, so children that paint past their boxes are not cut off. */
    Stack bleeding(int pixels) {
        Insets insets = getInsets();
        pad = pixels;
        setBorder(BorderFactory.createEmptyBorder(insets.top + pixels, insets.left + pixels,
                insets.bottom + pixels, insets.right + pixels));
        return this;
    }

    @Override public int pad() {
        return pad;
    }

    /** The first stack inside {@code root}, searching {@code root} itself first. */
    static Stack find(Component root) {
        if (root instanceof Stack) {
            return (Stack) root;
        }
        if (root instanceof java.awt.Container) {
            for (Component child : ((java.awt.Container) root).getComponents()) {
                Stack found = find(child);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    /** Brings the children in one after another, each fading in as it rises into place. */
    void playEnter() {
        if (running != null) {
            running.stop();
        }
        int total = RISE_MILLIS + STAGGER_MILLIS * Math.max(0, getComponentCount() - 1);
        running = Anim.run(0, total, Anim.LINEAR, progress -> {
            elapsed = progress >= 1 ? -1 : progress * total;
            repaint();
        });
    }

    /** Places the children, or only measures them, and returns the height the stack needs. */
    private int arrange(boolean place) {
        Insets insets = getInsets();
        int width = getWidth() > 0 ? getWidth() : ASSUMED_WIDTH;
        int inner = Math.max(0, width - insets.left - insets.right);
        int y = insets.top;
        boolean first = true;
        for (Component child : getComponents()) {
            if (!child.isVisible()) {
                continue;
            }
            int bleed = Glass.bleed(child);
            if (!first) {
                y += gap;
            }
            first = false;
            // Wrapped text reports its height for the width it currently has, so set the width before asking.
            if (child.getWidth() != inner + 2 * bleed) {
                child.setSize(inner + 2 * bleed, child.getHeight());
            }
            int height = Math.max(0, child.getPreferredSize().height - 2 * bleed);
            if (place) {
                child.setBounds(insets.left - bleed, y - bleed, inner + 2 * bleed, height + 2 * bleed);
            }
            y += height;
        }
        return y + insets.bottom;
    }

    @Override public void doLayout() {
        int needed = arrange(true);
        // Inside a scroll pane the height was chosen before the final width was known; ask again if it is off.
        if (needed != getHeight() && getParent() instanceof JViewport) {
            SwingUtilities.invokeLater(this::revalidate);
        }
    }

    @Override public Dimension getPreferredSize() {
        if (isPreferredSizeSet()) {
            return super.getPreferredSize();
        }
        return new Dimension(getWidth() > 0 ? getWidth() : ASSUMED_WIDTH, arrange(false));
    }

    @Override public Dimension getMinimumSize() {
        return new Dimension(0, 0);
    }

    /** Children overlap by the room left for their shadows, so none may assume it paints alone. */
    @Override public boolean isOptimizedDrawingEnabled() {
        return false;
    }

    @Override protected void paintChildren(Graphics graphics) {
        if (elapsed < 0) {
            super.paintChildren(graphics);
            return;
        }
        Component[] children = getComponents();
        // Spacers do not count as steps, so the pace stays even however the stack is spaced.
        int[] turn = new int[children.length];
        for (int index = 0, next = 0; index < children.length; index++) {
            turn[index] = next;
            if (children[index].isVisible() && !(children[index] instanceof Box.Filler)) {
                next++;
            }
        }
        for (int index = children.length - 1; index >= 0; index--) {
            Component child = children[index];
            double progress = Math.min(1, (elapsed - turn[index] * STAGGER_MILLIS) / RISE_MILLIS);
            if (!child.isVisible() || progress <= 0) {
                continue;
            }
            double eased = Anim.SETTLE.at(progress);
            Graphics2D g = (Graphics2D) graphics.create(child.getX(), child.getY() + (int) Math.round((1 - eased) * 14),
                    child.getWidth(), child.getHeight());
            g.setComposite(AlphaComposite.SrcOver.derive((float) eased));
            // print, not paint: a panel painted directly would draw through Swing's own screen buffer at its
            // resting place, ignoring the offset and fade set up here. Printing draws only onto this graphics.
            child.print(g);
            g.dispose();
        }
    }

    @Override public Dimension getPreferredScrollableViewportSize() {
        return getPreferredSize();
    }

    @Override public int getScrollableUnitIncrement(Rectangle visible, int orientation, int direction) {
        return 24;
    }

    @Override public int getScrollableBlockIncrement(Rectangle visible, int orientation, int direction) {
        return Math.max(24, visible.height - 48);
    }

    @Override public boolean getScrollableTracksViewportWidth() {
        return true;
    }

    @Override public boolean getScrollableTracksViewportHeight() {
        return false;
    }
}
