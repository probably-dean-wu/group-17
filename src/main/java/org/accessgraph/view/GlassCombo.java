package org.accessgraph.view;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GraphicsDevice;
import java.awt.LayoutManager;
import java.awt.Rectangle;
import java.awt.Window;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import javax.swing.BorderFactory;
import javax.swing.DefaultListCellRenderer;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JList;
import javax.swing.JPopupMenu;
import javax.swing.Popup;
import javax.swing.PopupFactory;
import javax.swing.SwingUtilities;
import javax.swing.plaf.basic.BasicComboBoxUI;
import javax.swing.plaf.basic.BasicComboPopup;
import javax.swing.plaf.basic.BasicPopupMenuUI;
import javax.swing.plaf.basic.ComboPopup;

/**
 * Draws a combo box as a pop-up button: its value with a pair of chevrons, and a rounded glass menu that
 * springs out from under it. The combo box itself is unchanged, so keyboard use works as usual.
 */
final class GlassCombo extends BasicComboBoxUI {
    private static final int HEIGHT = 34;
    private static final int CHEVRONS = 24;
    private final boolean compact;
    private Anim.Value hover;

    private GlassCombo(boolean compact) {
        this.compact = compact;
    }

    /** A combo box that fills its row, with the value on the left. */
    static <T> JComboBox<T> wide(JComboBox<T> combo) {
        combo.setUI(new GlassCombo(false));
        return combo;
    }

    /** A combo box only as wide as its values, for a short choice at the end of a row. */
    static <T> JComboBox<T> compact(JComboBox<T> combo) {
        combo.setUI(new GlassCombo(true));
        return combo;
    }

    @Override public void installUI(JComponent component) {
        super.installUI(component);
        hover = new Anim.Value(comboBox, 0, 200, Anim.SETTLE);
        comboBox.setOpaque(false);
        comboBox.setFont(Ui.font(14, false));
        comboBox.setForeground(Ui.INK);
        comboBox.setBorder(BorderFactory.createEmptyBorder(0, 8, 0, 0));
        comboBox.setRenderer(new Item());
        comboBox.setMaximumRowCount(8);
        MouseAdapter pointer = new MouseAdapter() {
            @Override public void mouseEntered(MouseEvent event) {
                hover.to(1);
            }

            @Override public void mouseExited(MouseEvent event) {
                hover.to(0);
            }
        };
        comboBox.addMouseListener(pointer);
        arrowButton.addMouseListener(pointer);
    }

    @Override protected JButton createArrowButton() {
        return new Chevrons();
    }

    @Override protected LayoutManager createLayoutManager() {
        return new ComboBoxLayoutManager() {
            @Override public void layoutContainer(Container parent) {
                arrowButton.setBounds(parent.getWidth() - CHEVRONS, 0, CHEVRONS, parent.getHeight());
            }
        };
    }

    @Override protected ComboPopup createPopup() {
        return new Menu(comboBox, compact);
    }

    @Override public Dimension getPreferredSize(JComponent component) {
        FontMetrics metrics = comboBox.getFontMetrics(comboBox.getFont());
        int widest = 0;
        for (int index = 0; index < comboBox.getItemCount(); index++) {
            widest = Math.max(widest, metrics.stringWidth(String.valueOf(comboBox.getItemAt(index))));
        }
        return new Dimension(widest + 8 + 6 + CHEVRONS + (compact ? 4 : 0), HEIGHT);
    }

    @Override public Dimension getMinimumSize(JComponent component) {
        return new Dimension(60, HEIGHT);
    }

    @Override public void paint(Graphics graphics, JComponent component) {
        Graphics2D g = Ui.smooth(graphics);
        try {
            float lit = (float) Math.max(hover.get(), comboBox.hasFocus() ? 0.6 : 0);
            if (lit > 0 && comboBox.isEnabled()) {
                g.setColor(new Color(118, 118, 128, Math.round(36 * lit)));
                g.fill(new RoundRectangle2D.Float(0, 0, comboBox.getWidth(), comboBox.getHeight(), 20, 20));
            }
            Object value = comboBox.getSelectedItem();
            if (value == null) {
                return;
            }
            g.setFont(comboBox.getFont());
            g.setColor(comboBox.isEnabled() ? comboBox.getForeground() : Ui.OFF);
            FontMetrics metrics = g.getFontMetrics();
            String text = String.valueOf(value);
            int room = comboBox.getWidth() - 8 - CHEVRONS;
            int x = compact ? Math.max(8, comboBox.getWidth() - CHEVRONS - 2 - metrics.stringWidth(text)) : 8;
            g.clipRect(0, 0, 8 + room, comboBox.getHeight());
            g.drawString(text, x, (comboBox.getHeight() + metrics.getAscent() - metrics.getDescent()) / 2);
        } finally {
            g.dispose();
        }
    }

    /** The up-and-down chevrons that mark a control as a menu of choices. */
    private static final class Chevrons extends JButton {
        Chevrons() {
            setOpaque(false);
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setBorder(null);
        }

        @Override protected void paintComponent(Graphics graphics) {
            final Graphics2D g = Ui.smooth(graphics);
            double x = getWidth() / 2.0 - 1;
            double y = getHeight() / 2.0;
            Path2D marks = new Path2D.Double();
            marks.moveTo(x - 3.5, y - 2.5);
            marks.lineTo(x, y - 6);
            marks.lineTo(x + 3.5, y - 2.5);
            marks.moveTo(x - 3.5, y + 2.5);
            marks.lineTo(x, y + 6);
            marks.lineTo(x + 3.5, y + 2.5);
            g.setStroke(new BasicStroke(1.7f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.setColor(Ui.MUTED);
            g.draw(marks);
            g.dispose();
        }
    }

    /** One choice in the menu: highlighted under the pointer, ticked if it is the current value. */
    private final class Item extends DefaultListCellRenderer {
        private boolean highlighted;
        private boolean current;

        @Override public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                                                                boolean selected, boolean focused) {
            super.getListCellRendererComponent(list, value, index, false, false);
            highlighted = selected;
            current = index >= 0 && index == comboBox.getSelectedIndex();
            setOpaque(false);
            setFont(Ui.font(14, false));
            setForeground(selected ? Color.WHITE : Ui.INK);
            setBorder(BorderFactory.createEmptyBorder(0, 10, 0, 28));
            return this;
        }

        @Override protected void paintComponent(Graphics graphics) {
            Graphics2D g = Ui.smooth(graphics);
            if (highlighted) {
                g.setColor(Ui.ACCENT);
                g.fill(new RoundRectangle2D.Float(0, 1, getWidth(), getHeight() - 2, 20, 20));
            }
            if (current) {
                double x = getWidth() - 20;
                double y = getHeight() / 2.0;
                Path2D tick = new Path2D.Double();
                tick.moveTo(x, y + 0.5);
                tick.lineTo(x + 3.5, y + 4);
                tick.lineTo(x + 10, y - 3.5);
                g.setStroke(new BasicStroke(1.9f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g.setColor(getForeground());
                g.draw(tick);
            }
            g.dispose();
            super.paintComponent(graphics);
        }
    }

    /** The menu of choices: a thicker piece of glass that grows out of the control which opened it. */
    private static final class Menu extends BasicComboPopup {
        /** Room around the glass for its shadow. */
        private static final int PAD = 14;
        private static final int INSET = 6;
        private static final int ROW = 32;
        /**
         * Swing's own popup factory, which draws a menu inside the window whenever it fits. The macOS look and
         * feel replaces the shared factory with one that gives every menu a native window of its own, and a
         * see-through native window flickers while the menu animates open.
         */
        private static final PopupFactory INSIDE_WINDOW = new PopupFactory();
        private final Anim.Entrance entrance = new Anim.Entrance(this, 0.6, 1, 0);
        private final boolean compact;

        Menu(JComboBox<Object> combo, boolean compact) {
            super(combo);
            this.compact = compact;
            setOpaque(false);
            setBorder(BorderFactory.createEmptyBorder(PAD + INSET, PAD + INSET, PAD + INSET, PAD + INSET));
            scroller.setOpaque(false);
            scroller.getViewport().setOpaque(false);
            scroller.setBorder(null);
            Ui.slim(scroller.getVerticalScrollBar());
            list.setOpaque(false);
            list.setFixedCellHeight(ROW);
        }

        /** Every row has the same fixed height, whatever the renderer would ask for. */
        @Override protected int getPopupHeightForRowCount(int maxRowCount) {
            return Math.max(1, Math.min(maxRowCount, comboBox.getItemCount())) * ROW;
        }

        /** Sizes the list and places the menu just under the control, lined up with its right edge. */
        @Override protected Rectangle computePopupBounds(int x, int y, int width, int height) {
            Rectangle fitted = super.computePopupBounds(x, y, width, height);
            int menuWidth = Math.max(comboBox.getWidth(), compact ? 120 : 160);
            boolean above = fitted.y < 0;
            return new Rectangle(comboBox.getWidth() - menuWidth - PAD,
                    above ? fitted.y - PAD - 4 - 2 * INSET : comboBox.getHeight() + 4 - PAD,
                    menuWidth - 2 * INSET, fitted.height);
        }

        /** Asks for the menu to be drawn inside the window, rather than in a native window of its own. */
        @Override public void updateUI() {
            setUI(new BasicPopupMenuUI() {
                @Override public Popup getPopup(JPopupMenu menu, int x, int y) {
                    return INSIDE_WINDOW.getPopup(menu.getInvoker(), menu, x, y);
                }
            });
        }

        @Override public void show() {
            super.show();
            if (clearHost()) {
                entrance.play(0, 380, 0, -6);
            } else {
                // A menu too big for the window has a native window of its own, which flickers if repainted
                // many times a second, so it appears in place without the entrance.
                entrance.settle();
            }
        }

        /**
         * Swing puts the menu inside an opaque holder; clear it so the rounded corners and shadow show. Returns
         * whether the menu is drawn inside the control's own window.
         */
        private boolean clearHost() {
            Container holder = getParent();
            Window window = SwingUtilities.getWindowAncestor(this);
            if (window == null || window == SwingUtilities.getWindowAncestor(comboBox)) {
                if (holder instanceof JComponent) {
                    ((JComponent) holder).setOpaque(false);
                }
                return true;
            }
            // The menu did not fit inside the main window, so it was given a small window of its own.
            if (!window.getGraphicsConfiguration().getDevice()
                    .isWindowTranslucencySupported(GraphicsDevice.WindowTranslucency.PERPIXEL_TRANSLUCENT)) {
                return false;
            }
            for (Container parent = holder; parent != null && parent != window; parent = parent.getParent()) {
                if (parent instanceof JComponent) {
                    ((JComponent) parent).setOpaque(false);
                }
            }
            try {
                window.setBackground(new Color(0, 0, 0, 0));
            } catch (RuntimeException unsupported) {
                // This platform cannot make the menu's window see-through; it keeps square corners.
            }
            return false;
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
                        getHeight() - 2 * PAD, 32, 32);
                Glass.shadow(g, shape, PAD - 2, 0.42f, 3);
                boolean scene = Glass.surface(g, comboBox, this, shape, 0.88f, 0.76f);
                Glass.edge(g, shape, 0.82f, scene);
            } finally {
                g.dispose();
            }
        }
    }
}
