package org.accessgraph.view;

import java.awt.Graphics2D;
import java.awt.GraphicsConfiguration;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.util.function.Consumer;
import javax.swing.JComponent;

/**
 * Keeps a picture of the parts of a component that change only with its size, such as a soft shadow or a
 * smooth outline. Drawing those shapes afresh on every frame is slow; drawing the saved picture is not.
 */
final class Skin {
    private BufferedImage picture;
    private int width;
    private int height;
    private double scale;
    private int variant;
    private int look;

    /**
     * Draws the skin of {@code owner}, calling {@code painter} first only if the size, the display scale or
     * {@code variant} has changed since the last time. {@code painter} draws in {@code owner}'s coordinates.
     */
    void paint(Graphics2D g, JComponent owner, int variant, Consumer<Graphics2D> painter) {
        GraphicsConfiguration display = owner.getGraphicsConfiguration();
        double sharp = display == null ? 1 : display.getDefaultTransform().getScaleX();
        if (owner.getWidth() < 1 || owner.getHeight() < 1) {
            return;
        }
        if (picture == null || width != owner.getWidth() || height != owner.getHeight() || scale != sharp
                || this.variant != variant || look != Ui.look()) {
            look = Ui.look();
            width = owner.getWidth();
            height = owner.getHeight();
            scale = sharp;
            this.variant = variant;
            picture = new BufferedImage((int) Math.ceil(width * sharp), (int) Math.ceil(height * sharp),
                    BufferedImage.TYPE_INT_ARGB_PRE);
            Graphics2D pen = picture.createGraphics();
            pen.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            pen.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
            pen.scale(sharp, sharp);
            painter.accept(pen);
            pen.dispose();
        }
        // The picture is drawn pixel for pixel on the display, whatever its scale.
        Graphics2D exact = (Graphics2D) g.create();
        exact.scale(1 / scale, 1 / scale);
        exact.drawImage(picture, 0, 0, null);
        exact.dispose();
    }
}
