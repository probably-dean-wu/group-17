package org.accessgraph.view;

import java.awt.Component;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Shape;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JComponent;

/**
 * What the journey panel shrinks to when it is put away: a narrow strip of glass holding one symbol for each
 * thing the panel can do. Every symbol is a real button with a name and a tool tip, so the strip can be used
 * from the keyboard and by assistive technology.
 */
final class SideRail extends GlassSurface {
    private static final int PAD = 12;
    private static final int INSET = 5;

    SideRail() {
        super(null, 26, PAD, 0.6f, 0.4f);
        setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
        setBorder(BorderFactory.createEmptyBorder(PAD + INSET, PAD + INSET, PAD + INSET, PAD + INSET));
        getAccessibleContext().setAccessibleName("Journey panel, collapsed");
    }

    /** Adds a button showing {@code symbol}; {@code name} is read out for it and shown as its tool tip. */
    GlassButton add(String name, Shape symbol, Runnable action) {
        GlassButton button = new GlassButton(name, GlassButton.Kind.BARE).symbol(symbol);
        button.setAlignmentX(Component.CENTER_ALIGNMENT);
        button.addActionListener(event -> action.run());
        add(button);
        return button;
    }

    /** A thin line between two groups of buttons. */
    void addSeparator() {
        add(Box.createVerticalStrut(4));
        add(new JComponent() {
            @Override public Dimension getPreferredSize() {
                return new Dimension(26, 1);
            }

            @Override public Dimension getMaximumSize() {
                return new Dimension(26, 1);
            }

            @Override protected void paintComponent(Graphics g) {
                g.setColor(Ui.HAIRLINE);
                g.fillRect(0, 0, getWidth(), 1);
            }
        });
        add(Box.createVerticalStrut(4));
    }
}
