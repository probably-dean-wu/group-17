package org.accessgraph.view;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Component;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.LinearGradientPaint;
import java.awt.RadialGradientPaint;
import java.awt.RenderingHints;
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import javax.swing.JComponent;

/**
 * Paints the frosted glass that controls are made of. Glass belongs to the layer of controls floating above
 * the content: it shows a blurred, brightened copy of whatever lies behind it, catches light along its rim,
 * and casts a soft shadow. Content resting on glass uses a thin fill instead of more glass.
 *
 * <p>A sheet of glass is painted in two parts. {@link #surface} fills the inside with the blurred scene and
 * a milky tint, using only plain image and rectangle drawing, which stays fast however often the scene
 * changes. {@link #edge} then draws the smooth rim on top; it depends only on the shape, so large sheets
 * keep it in a {@link Skin}.
 */
final class Glass {
    /** A scene that glass floats above. It supplies a blurred copy of itself to show through the glass. */
    interface Backdrop {
        /**
         * Draws the blurred scene where it lies behind {@code over}, in {@code over}'s coordinates. Returns
         * false, drawing nothing, when there is no scene to show yet.
         */
        boolean paintBehind(Graphics2D g, JComponent over);
    }

    /** A component that paints past its visible shape, for a shadow or a focus ring. */
    interface Padded {
        /** How far the component's bounds extend beyond its visible shape on every side. */
        int pad();
    }

    /** Scenes are blurred at this fraction of their size, which is both fast and part of the softening. */
    static final int BLUR_SCALE = 8;
    private static final Color SHADOW = new Color(20, 30, 60);
    private static final float[] RIM_STOPS = {0f, 0.3f, 0.62f, 1f};
    /** Light catches the rim of a sheet of glass, brightly on light glass and only faintly on dark. */
    private static final Color[] RIM_COLORS = {white(1f), white(0.25f), white(0.12f), white(0.8f)};
    private static final Color[] DARK_RIM_COLORS = {white(0.34f), white(0.1f), white(0.05f), white(0.2f)};

    private Glass() { }

    static Color white(float alpha) {
        return new Color(1f, 1f, 1f, Math.max(0f, Math.min(1f, alpha)));
    }

    /**
     * The tint that turns a blurred scene into glass: milky white in the light appearance and smoky grey in
     * the dark one. {@code alpha} is how much of the tint covers the scene.
     */
    static Color milk(float alpha) {
        if (!Ui.dark()) {
            return white(alpha);
        }
        return new Color(34 / 255f, 36 / 255f, 41 / 255f, Math.max(0f, Math.min(1f, alpha * 0.9f + 0.06f)));
    }

    /**
     * The fill of something resting on glass, such as a card or a field. On light glass it is a brighter
     * white; on dark glass it is a faint lightening, which is how a raised surface reads in the dark.
     */
    static Color raised(float alpha) {
        if (!Ui.dark()) {
            return white(alpha);
        }
        return alpha >= 1f ? new Color(0x3A3C42) : white(alpha * 0.16f);
    }

    static int bleed(Component component) {
        return component instanceof Padded ? ((Padded) component).pad() : 0;
    }

    /** The scene that {@code from} floats above, found among its ancestors; null if transparency is reduced. */
    private static Backdrop backdrop(Component from) {
        if (Ui.reduceTransparency()) {
            return null;
        }
        for (Component parent = from; parent != null; parent = parent.getParent()) {
            if (parent instanceof Backdrop) {
                return (Backdrop) parent;
            }
        }
        return null;
    }

    /**
     * Fills the inside of {@code shape} with glass: the blurred scene found through {@code from}'s ancestors,
     * lined up behind {@code over}, under a milky tint. {@code top} and {@code bottom} set how milky the glass
     * is at its top-left and bottom-right corners; the lower they are, the more of the scene shows through.
     * Returns whether there was a scene to show. Follow with {@link #edge}, which smooths the outline.
     */
    static boolean surface(Graphics2D g, Component from, JComponent over, RoundRectangle2D shape, float top,
                           float bottom) {
        Rectangle2D box = shape.getBounds2D();
        Backdrop scene = backdrop(from);
        Graphics2D inside = (Graphics2D) g.create();
        try {
            inside.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_OFF);
            inside.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            inside.clip(inset(shape, 0.75));
            boolean shown = scene != null && scene.paintBehind(inside, over);
            if (shown) {
                inside.setPaint(new GradientPaint((float) box.getMinX(), (float) box.getMinY(), milk(top),
                        (float) box.getMaxX(), (float) box.getMaxY(), milk(bottom)));
            } else {
                inside.setColor(Ui.PAPER);
            }
            inside.fill(box);
            return shown;
        } finally {
            inside.dispose();
        }
    }

    /** A pool of light that follows the pointer across the glass. */
    static void glow(Graphics2D g, RoundRectangle2D shape, Point2D at, float strength) {
        if (at == null || strength <= 0) {
            return;
        }
        Graphics2D inside = (Graphics2D) g.create();
        inside.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_OFF);
        inside.clip(inset(shape, 0.75));
        inside.setPaint(new RadialGradientPaint(at, 240f, new float[]{0f, 1f},
                new Color[]{white((Ui.dark() ? 0.14f : 0.5f) * strength), white(0f)}));
        inside.fill(new Rectangle2D.Double(at.getX() - 240, at.getY() - 240, 480, 480));
        inside.dispose();
    }

    /**
     * The outline of a sheet of glass: a soft band that smooths the edge of {@link #surface}, then light
     * caught along the rim, brightest at the top-left and bottom-right as on a real pane. {@code milk} is the
     * average of the surface's two tints; {@code scene} is what {@link #surface} returned.
     */
    static void edge(Graphics2D g, RoundRectangle2D shape, float milk, boolean scene) {
        final Rectangle2D box = shape.getBounds2D();
        g.setStroke(new BasicStroke(2f));
        g.setColor(scene ? milk(milk) : Ui.PAPER);
        g.draw(inset(shape, 1));
        g.setStroke(new BasicStroke(1f));
        g.setColor(new Color(0, 0, 0, Ui.dark() ? 110 : 22));
        g.draw(shape);
        if (box.getWidth() < 4 || box.getHeight() < 4) {
            return;
        }
        g.setStroke(new BasicStroke(1.5f));
        g.setPaint(new LinearGradientPaint((float) box.getMinX(), (float) box.getMinY(), (float) box.getMaxX(),
                (float) box.getMaxY(), RIM_STOPS, Ui.dark() ? DARK_RIM_COLORS : RIM_COLORS));
        g.draw(inset(shape, 1.25));
    }

    /**
     * A soft shadow around {@code shape}, darkest against it and fading out over {@code spread} pixels. Nothing
     * is painted under the shape itself, so a see-through shape is not darkened by its own shadow.
     */
    static void shadow(Graphics2D g, RoundRectangle2D shape, int spread, float strength, int dy, Color color) {
        for (int ring = spread; ring >= 1; ring--) {
            float alpha = strength * 2 * (spread - ring + 1) / (spread * (spread + 1f));
            g.setColor(new Color(color.getRed(), color.getGreen(), color.getBlue(),
                    Math.max(1, Math.min(255, Math.round(alpha * 255)))));
            Path2D around = new Path2D.Double(Path2D.WIND_EVEN_ODD);
            around.append(new RoundRectangle2D.Double(shape.getX() - ring, shape.getY() - ring + dy,
                    shape.getWidth() + 2 * ring, shape.getHeight() + 2 * ring,
                    shape.getArcWidth() + 2 * ring, shape.getArcHeight() + 2 * ring), false);
            around.append(shape, false);
            g.fill(around);
        }
    }

    static void shadow(Graphics2D g, RoundRectangle2D shape, int spread, float strength, int dy) {
        shadow(g, shape, spread, strength, dy, SHADOW);
    }

    static RoundRectangle2D inset(RoundRectangle2D shape, double by) {
        return new RoundRectangle2D.Double(shape.getX() + by, shape.getY() + by, shape.getWidth() - 2 * by,
                shape.getHeight() - 2 * by, Math.max(0, shape.getArcWidth() - 2 * by),
                Math.max(0, shape.getArcHeight() - 2 * by));
    }

    /** A snapshot buffer for a scene of the given size, {@link #BLUR_SCALE} times smaller than the scene. */
    static BufferedImage snapshot(BufferedImage reuse, int width, int height) {
        int smallWidth = Math.max(2, (width + BLUR_SCALE - 1) / BLUR_SCALE);
        int smallHeight = Math.max(2, (height + BLUR_SCALE - 1) / BLUR_SCALE);
        if (reuse != null && reuse.getWidth() == smallWidth && reuse.getHeight() == smallHeight) {
            return reuse;
        }
        return new BufferedImage(smallWidth, smallHeight, BufferedImage.TYPE_INT_RGB);
    }

    /** Blurs a snapshot and deepens its colour. Drawn enlarged, it becomes the scene seen through glass. */
    static void frost(BufferedImage snapshot) {
        int width = snapshot.getWidth();
        int height = snapshot.getHeight();
        int[] pixels = ((DataBufferInt) snapshot.getRaster().getDataBuffer()).getData();
        int[] scratch = new int[pixels.length];
        for (int pass = 0; pass < 3; pass++) {
            blur(pixels, scratch, width, height, 1, width);
            blur(scratch, pixels, height, width, width, 1);
        }
        for (int index = 0; index < pixels.length; index++) {
            int red = (pixels[index] >> 16) & 255;
            int green = (pixels[index] >> 8) & 255;
            int blue = pixels[index] & 255;
            int grey = (red * 54 + green * 183 + blue * 19) >> 8;
            pixels[index] = (saturate(red, grey) << 16) | (saturate(green, grey) << 8) | saturate(blue, grey);
        }
    }

    private static int saturate(int channel, int grey) {
        return Math.max(0, Math.min(255, grey + (channel - grey) * 2));
    }

    /** One box-blur pass along lines of {@code length} pixels spaced {@code step} apart in the array. */
    private static void blur(int[] in, int[] out, int length, int lines, int step, int lineStep) {
        int radius = 3;
        int window = 2 * radius + 1;
        for (int line = 0; line < lines; line++) {
            int base = line * lineStep;
            int red = 0;
            int green = 0;
            int blue = 0;
            for (int offset = -radius; offset <= radius; offset++) {
                int pixel = in[base + Math.max(0, Math.min(length - 1, offset)) * step];
                red += (pixel >> 16) & 255;
                green += (pixel >> 8) & 255;
                blue += pixel & 255;
            }
            for (int position = 0; position < length; position++) {
                out[base + position * step] = ((red / window) << 16) | ((green / window) << 8) | (blue / window);
                int entering = in[base + Math.min(length - 1, position + radius + 1) * step];
                int leaving = in[base + Math.max(0, position - radius) * step];
                red += ((entering >> 16) & 255) - ((leaving >> 16) & 255);
                green += ((entering >> 8) & 255) - ((leaving >> 8) & 255);
                blue += (entering & 255) - (leaving & 255);
            }
        }
    }
}
