package org.accessgraph.view;

import java.awt.Component;
import java.awt.Dimension;
import java.util.HashMap;
import java.util.Map;
import javax.swing.JPanel;

/**
 * Lays components out left to right. Those added with a weight share the spare width; the rest keep their
 * preferred width. Like {@link Stack}, it leaves {@link Glass.Padded} children room for their shadows.
 */
final class Row extends JPanel implements Glass.Padded {
    private final int gap;
    private final Map<Component, Double> weights = new HashMap<>();

    Row(int gap) {
        super(null);
        this.gap = gap;
        setOpaque(false);
    }

    Row with(Component component, double weight) {
        weights.put(component, weight);
        add(component);
        return this;
    }

    @Override public int pad() {
        int most = 0;
        for (Component child : getComponents()) {
            most = Math.max(most, Glass.bleed(child));
        }
        return most;
    }

    private static Dimension box(Component child) {
        Dimension size = child.getPreferredSize();
        int bleed = Glass.bleed(child);
        return new Dimension(size.width - 2 * bleed, size.height - 2 * bleed);
    }

    @Override public Dimension getPreferredSize() {
        int width = 0;
        int height = 0;
        int shown = 0;
        for (Component child : getComponents()) {
            if (!child.isVisible()) {
                continue;
            }
            Dimension box = box(child);
            width += box.width;
            height = Math.max(height, box.height);
            shown++;
        }
        int pad = pad();
        return new Dimension(width + gap * Math.max(0, shown - 1) + 2 * pad, height + 2 * pad);
    }

    @Override public void doLayout() {
        int pad = pad();
        int spare = getWidth() - 2 * pad;
        double weight = 0;
        int shown = 0;
        for (Component child : getComponents()) {
            if (!child.isVisible()) {
                continue;
            }
            double share = weights.getOrDefault(child, 0.0);
            weight += share;
            if (share == 0) {
                spare -= box(child).width;
            }
            shown++;
        }
        spare -= gap * Math.max(0, shown - 1);
        int x = pad;
        int height = getHeight() - 2 * pad;
        for (Component child : getComponents()) {
            if (!child.isVisible()) {
                continue;
            }
            double share = weights.getOrDefault(child, 0.0);
            int width = share == 0 ? box(child).width : (int) Math.max(0, Math.round(spare * share / weight));
            int bleed = Glass.bleed(child);
            child.setBounds(x - bleed, pad - bleed, width + 2 * bleed, height + 2 * bleed);
            x += width + gap;
        }
    }

    @Override public boolean isOptimizedDrawingEnabled() {
        return false;
    }
}
