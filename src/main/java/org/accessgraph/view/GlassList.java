package org.accessgraph.view;

import java.awt.Color;
import java.awt.Component;
import java.awt.Graphics2D;
import java.awt.Graphics;
import java.awt.Insets;
import java.awt.geom.RoundRectangle2D;
import javax.swing.BorderFactory;
import javax.swing.DefaultListCellRenderer;
import javax.swing.JList;
import javax.swing.ListModel;
import javax.swing.ListSelectionModel;

/** A list whose selection is a rounded highlight that glides from row to row. */
final class GlassList<T> extends JList<T> {
    static final int ROW = 36;
    private final Anim.Value glide = new Anim.Value(this, 0, 340, Anim.SPRING);
    private boolean hadSelection;

    GlassList(ListModel<T> model) {
        super(model);
        setOpaque(false);
        setFixedCellHeight(ROW);
        setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        setFont(Ui.font(13, false));
        setBorder(BorderFactory.createEmptyBorder(4, 4, 4, 4));
        setCellRenderer(new Cell());
        addListSelectionListener(event -> {
            int index = getSelectedIndex();
            if (index >= 0) {
                if (hadSelection) {
                    glide.to(index);
                } else {
                    glide.jump(index);
                }
            }
            hadSelection = index >= 0;
            repaint();
        });
    }

    @Override protected void paintComponent(Graphics graphics) {
        if (getSelectedIndex() >= 0) {
            Graphics2D g = Ui.smooth(graphics);
            Insets insets = getInsets();
            RoundRectangle2D highlight = new RoundRectangle2D.Double(insets.left, insets.top + glide.get() * ROW + 1,
                    getWidth() - insets.left - insets.right, ROW - 2, 24, 24);
            Glass.shadow(g, highlight, 4, 0.25f, 2, Ui.ACCENT);
            g.setColor(Ui.ACCENT);
            g.fill(highlight);
            g.dispose();
        }
        super.paintComponent(graphics);
    }

    private static final class Cell extends DefaultListCellRenderer {
        @Override public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                                                                boolean selected, boolean focused) {
            super.getListCellRendererComponent(list, value, index, false, false);
            setOpaque(false);
            setBorder(BorderFactory.createEmptyBorder(0, 10, 0, 10));
            setForeground(selected ? Color.WHITE : Ui.INK);
            return this;
        }
    }
}
