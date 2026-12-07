package org.accessgraph.view;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.Insets;
import java.util.function.IntConsumer;
import javax.swing.BorderFactory;
import javax.swing.KeyStroke;

/**
 * The small sheet that opens beside the map-mode button. It chooses what the map shows, the ordinary map or
 * the subway lines over it, and whether the window is light, dark or follows the system.
 */
final class MapModeMenu extends GlassSurface {
    static final int WIDTH = 272;
    /** The choices of appearance, in the order they are offered. */
    static final int AUTOMATIC = 0;
    static final int LIGHT = 1;
    static final int DARK = 2;
    /** The choices of map, in the order they are offered. */
    static final int STANDARD = 0;
    static final int TRANSIT = 1;
    private static final int PAD = 12;
    private final Stack content = new Stack(6);

    /**
     * Creates the menu for choosing the map and its appearance.
     *
     * @param map        told which map was chosen: {@link #STANDARD} or {@link #TRANSIT}
     * @param appearance told which appearance was chosen: {@link #AUTOMATIC}, {@link #LIGHT} or {@link #DARK}
     */
    MapModeMenu(IntConsumer map, IntConsumer appearance) {
        super(new BorderLayout(), 22, PAD, 0.82f, 0.66f);
        setBorder(BorderFactory.createEmptyBorder(PAD + 12, PAD + 14, PAD + 14, PAD + 14));
        Segmented maps = new Segmented(map);
        maps.addSegment("Standard");
        maps.addSegment("Transit");
        maps.getAccessibleContext().setAccessibleName("Map");
        Segmented looks = new Segmented(appearance);
        looks.addSegment("Automatic");
        looks.addSegment("Light");
        looks.addSegment("Dark");
        looks.getAccessibleContext().setAccessibleName("Appearance");
        content.add(Ui.header("Map"));
        content.add(maps);
        content.add(Ui.header("Appearance"));
        content.add(looks);
        add(content);
        getAccessibleContext().setAccessibleName("Map mode");
        registerKeyboardAction(event -> setVisible(false), KeyStroke.getKeyStroke("ESCAPE"),
                WHEN_ANCESTOR_OF_FOCUSED_COMPONENT);
    }

    @Override public Dimension getPreferredSize() {
        Insets insets = getInsets();
        int inner = WIDTH + 2 * PAD - insets.left - insets.right;
        // The rows report their height for the width they have, so they are given it first.
        if (content.getWidth() != inner) {
            content.setSize(inner, content.getHeight());
        }
        return new Dimension(WIDTH + 2 * PAD, content.getPreferredSize().height + insets.top + insets.bottom);
    }
}
