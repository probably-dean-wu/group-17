package org.accessgraph.view;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.font.FontRenderContext;
import java.awt.font.GlyphVector;
import java.awt.font.LineMetrics;
import java.awt.font.TextAttribute;
import java.awt.geom.AffineTransform;
import java.awt.geom.Arc2D;
import java.awt.geom.Area;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.accessgraph.interface_adapter.VectorTile;
import org.accessgraph.use_case.station_map.MapViewport;

/**
 * Draws names over the map: towns and districts, streets, water, and a small coloured disc with a name for
 * each landmark. Names are laid out afresh for every frame, upright and at full sharpness whatever the zoom.
 * The most important names are placed first and a name that would touch one already placed is left out, so
 * the map never crowds. Call {@link #paint} on the Swing event dispatch thread.
 */
final class MapLabels {
    /** What kind of place a landmark is, which decides the picture and the colour of its disc. */
    enum Mark {
        PARK, HEALTH, CAMPUS, LIBRARY, MUSEUM, SIGHT, CIVIC, RAIL, AIRPORT, SHOPS;

        Color color(MapStyle style) {
            switch (this) {
                case PARK: return style.parkMark;
                case HEALTH: return style.healthMark;
                case CAMPUS: case LIBRARY: return style.learningMark;
                case MUSEUM: case SIGHT: return style.sightMark;
                case CIVIC: return style.civicMark;
                case RAIL: case AIRPORT: return style.travelMark;
                default: return style.shopMark;
            }
        }
    }

    private static final int REGION = 0;
    private static final int CITY = 1;
    private static final int TOWN = 2;
    private static final int DISTRICT = 3;
    private static final int LANDMARK = 4;
    private static final int STREET = 5;
    private static final int WATER = 6;
    private static final int PLATE = 7;
    private static final Font[] FONTS = {
            spaced(Ui.semibold(12), 0.1f), Ui.semibold(19), Ui.semibold(14), spaced(Ui.semibold(11), 0.08f),
            Ui.semibold(11), Ui.font(11, false), Ui.font(12, false).deriveFont(Font.ITALIC), Ui.semibold(10)};
    /** The width at which a name of each kind is broken onto another line; none for names that stay whole. */
    private static final double[] WRAP = {150, 170, 130, 110, 104, 0, 100, 0};
    /** The clear space kept around a name of each kind. */
    private static final double[] ROOM = {10, 12, 10, 9, 7, 3, 8, 6};
    private static final FontRenderContext MEASURE = new FontRenderContext(null, true, true);
    private static final int LEFT = 0;
    private static final int CENTRE = 1;
    private static final int RIGHT = 2;
    /** Room around a name inside its picture, for the halo. */
    private static final double PAD = 3;
    private static final double DISC = 9;
    /** How far past the edge of the view names are still laid out, so they slide in rather than pop up. */
    private static final double MARGIN = 120;
    /** Over how much zooming a name fades in or out. */
    private static final double FADE = 0.12;
    /** A street's name is repeated about this often along it, and never closer to itself than the second. */
    private static final double STREET_EVERY = 420;
    private static final double SAME_NAME_APART = 300;
    private static final int LOOK_UP = 3;
    private static final int SPRITES_KEPT = 4;
    /** The halo is the name stamped in the halo colour a little way off in each of these directions. */
    private static final float[][] HALO = {{-1, 0}, {1, 0}, {0, -1}, {0, 1}, {-0.75f, -0.75f}, {0.75f, -0.75f},
            {-0.75f, 0.75f}, {0.75f, 0.75f}, {-1.5f, 0}, {1.5f, 0}, {0, -1.5f}, {0, 1.5f}};
    private static final Map<Mark, Shape> GLYPHS = new EnumMap<>(Mark.class);

    private final DrawnTiles tiles;
    private final Map<Mark, Sprite> discs = new EnumMap<>(Mark.class);
    private boolean landmarks = true;

    MapLabels(DrawnTiles tiles) {
        this.tiles = tiles;
    }

    /** Shows or leaves out the landmarks, for a map that is about something else, such as the subway lines. */
    void setLandmarks(boolean shown) {
        landmarks = shown;
    }

    /** The names in one square of map data. */
    static final class Sheet {
        final Label[] labels;

        Sheet(Label[] labels) {
            this.labels = labels;
        }
    }

    /** One name, where it belongs on the map, and the zoom levels between which it is shown. */
    static final class Label {
        final int kind;
        final String text;
        /** The place of a name that sits on a point, as fractions of the width and height of the world. */
        final double x;
        final double y;
        /** The course of a street, as pairs of such fractions; null for other names. */
        final double[] line;
        final double from;
        final double to;
        /** Lower numbers are placed first and so win any contest for room. */
        final int weight;
        final Mark mark;
        private String[] lines;
        private float[] widths;
        private float width;
        private float height;
        private float ascent;
        private float lineHeight;
        /** The pictures made of this name so far. A street's name may be needed at more than one slant. */
        private final List<Sprite> sprites = new ArrayList<>(1);

        Label(int kind, String text, double x, double y, double[] line, double from, double to, int weight,
                Mark mark) {
            this.kind = kind;
            this.text = text;
            this.x = x;
            this.y = y;
            this.line = line;
            this.from = from;
            this.to = to;
            this.weight = weight;
            this.mark = mark;
        }

        /** Breaks the name into lines and measures them, the first time it is needed. */
        private void measure() {
            if (lines != null) {
                return;
            }
            Font font = FONTS[kind];
            lines = wrap(kind == DISTRICT || kind == REGION ? text.toUpperCase(Locale.ROOT) : text, font, WRAP[kind]);
            widths = new float[lines.length];
            for (int index = 0; index < lines.length; index++) {
                widths[index] = wide(lines[index], font);
                width = Math.max(width, widths[index]);
            }
            LineMetrics metrics = font.getLineMetrics("Ag", MEASURE);
            ascent = metrics.getAscent();
            lineHeight = ascent + metrics.getDescent();
            height = lineHeight * lines.length;
            if (kind == PLATE) {
                width += 10;
                height = 15;
            }
        }

        /** The picture made most lately for this look, sharpness and alignment, at whatever slant; or null. */
        private Sprite nearest(MapStyle style, double scale, int align) {
            for (int index = sprites.size() - 1; index >= 0; index--) {
                Sprite made = sprites.get(index);
                if (made.style == style && made.scale == scale && made.align == align) {
                    return made;
                }
            }
            return null;
        }

        private Color ink(MapStyle style) {
            switch (kind) {
                case CITY: case TOWN: return style.placeText;
                case LANDMARK: return Ui.mix(mark.color(style), style.markInk, 0.28);
                case STREET: return style.streetText;
                case WATER: return style.waterText;
                case PLATE: return style.plateText;
                default: return style.districtText;
            }
        }

        /**
         * The name as a picture. A picture is kept for each look, sharpness, alignment and slant asked for
         * lately; when there is none yet and {@code make} is false, the answer is null.
         */
        private Sprite sprite(MapStyle style, double scale, int align, double angle, boolean make) {
            for (Sprite made : sprites) {
                if (made.style == style && made.scale == scale && made.align == align && made.angle == angle) {
                    return made;
                }
            }
            if (!make) {
                return null;
            }
            double boxWidth = width + 2 * PAD;
            double boxHeight = height + 2 * PAD;
            double cos = Math.abs(Math.cos(angle));
            double sin = Math.abs(Math.sin(angle));
            double spanX = boxWidth * cos + boxHeight * sin;
            double spanY = boxWidth * sin + boxHeight * cos;
            BufferedImage image = new BufferedImage((int) Math.ceil(spanX * scale) + 1,
                    (int) Math.ceil(spanY * scale) + 1, BufferedImage.TYPE_INT_ARGB_PRE);
            Graphics2D g = image.createGraphics();
            try {
                sharp(g);
                g.scale(scale, scale);
                g.translate(spanX / 2, spanY / 2);
                g.rotate(angle);
                g.translate(-boxWidth / 2, -boxHeight / 2);
                if (kind == PLATE) {
                    Shape plate = new RoundRectangle2D.Double(PAD, PAD, width, height, 7, 7);
                    g.setColor(style.plate);
                    g.fill(plate);
                    g.setColor(style.plateEdge);
                    g.setStroke(new BasicStroke(1f));
                    g.draw(plate);
                }
                Font font = FONTS[kind];
                GlyphVector[] glyphs = new GlyphVector[lines.length];
                float[] starts = new float[lines.length];
                float first = (float) (PAD + (height - lineHeight * lines.length) / 2 + ascent);
                for (int index = 0; index < lines.length; index++) {
                    glyphs[index] = font.createGlyphVector(g.getFontRenderContext(), lines[index]);
                    float slack = width - widths[index];
                    starts[index] = (float) (PAD + (align == CENTRE ? slack / 2 : align == RIGHT ? slack : 0));
                }
                if (kind != PLATE) {
                    // Stamping the letters is far quicker than tracing a thick outline around them.
                    g.setColor(style.halo);
                    for (float[] shift : HALO) {
                        for (int index = 0; index < lines.length; index++) {
                            g.drawGlyphVector(glyphs[index], starts[index] + shift[0],
                                    first + index * lineHeight + shift[1]);
                        }
                    }
                }
                g.setColor(ink(style));
                for (int index = 0; index < lines.length; index++) {
                    g.drawGlyphVector(glyphs[index], starts[index], first + index * lineHeight);
                }
            } finally {
                g.dispose();
            }
            Sprite sprite = new Sprite(image, spanX, spanY, style, scale, align, angle);
            if (sprites.size() >= SPRITES_KEPT) {
                sprites.remove(0);
            }
            sprites.add(sprite);
            return sprite;
        }
    }

    /** A picture ready to be stamped onto the map. */
    private static final class Sprite {
        final BufferedImage image;
        final double width;
        final double height;
        final MapStyle style;
        final double scale;
        final int align;
        final double angle;

        Sprite(BufferedImage image, double width, double height, MapStyle style, double scale, int align,
                double angle) {
            this.image = image;
            this.width = width;
            this.height = height;
            this.style = style;
            this.scale = scale;
            this.align = align;
            this.angle = angle;
        }
    }

    /** A name on its way to the screen: where it would go, and once placed, how it is set. */
    private static final class Spot {
        final Label label;
        final double x;
        final double y;
        final double angle;
        final float alpha;
        double textX;
        double textY;
        int align = CENTRE;

        Spot(Label label, double x, double y, double angle, float alpha) {
            this.label = label;
            this.x = x;
            this.y = y;
            this.angle = angle;
            this.alpha = alpha;
            textX = x;
            textY = y;
        }
    }

    /** The parts of the screen already spoken for. */
    private static final class Taken {
        private double[] boxes = new double[512];
        private int count;
        private final Map<String, List<double[]>> names = new HashMap<>();

        void add(double left, double top, double right, double bottom) {
            if (count + 4 > boxes.length) {
                boxes = java.util.Arrays.copyOf(boxes, boxes.length * 2);
            }
            boxes[count++] = left;
            boxes[count++] = top;
            boxes[count++] = right;
            boxes[count++] = bottom;
        }

        boolean free(double left, double top, double right, double bottom) {
            for (int index = 0; index < count; index += 4) {
                if (left < boxes[index + 2] && right > boxes[index] && top < boxes[index + 3]
                        && bottom > boxes[index + 1]) {
                    return false;
                }
            }
            return true;
        }

        /** Whether the same name already stands within {@code apart} of this point. */
        boolean repeats(String name, double x, double y, double apart) {
            for (double[] point : names.getOrDefault(name, List.of())) {
                if (Math.hypot(point[0] - x, point[1] - y) < apart) {
                    return true;
                }
            }
            return false;
        }

        void name(String name, double x, double y) {
            names.computeIfAbsent(name, missing -> new ArrayList<>()).add(new double[]{x, y});
        }
    }

    // ---- Reading the names out of the map data --------------------------------------------------------------

    /** Picks out of one square of map data the names worth showing. Safe to call from any thread. */
    static Sheet read(VectorTile tile, int zoom, int x, int y) {
        List<Label> labels = new ArrayList<>();
        double across = Math.pow(2, zoom);
        places(tile.layer("place"), x, y, across, labels);
        landmarks(tile.layer("poi"), x, y, across, labels);
        airports(tile.layer("aerodrome_label"), x, y, across, labels);
        streets(tile.layer("transportation_name"), x, y, across, labels);
        water(tile.layer("water_name"), zoom, x, y, across, labels);
        return new Sheet(labels.toArray(new Label[0]));
    }

    /**
     * The point a feature sits on, as fractions of the world, or null if it lies outside its own square. Data
     * squares overlap at their edges, and a name must be taken from exactly one of them.
     */
    private static double[] point(VectorTile.Feature feature, int extent, int x, int y, double across) {
        if (feature.type != VectorTile.POINT || feature.parts.length == 0 || feature.parts[0].length < 2) {
            return null;
        }
        int px = feature.parts[0][0];
        int py = feature.parts[0][1];
        if (px < 0 || py < 0 || px >= extent || py >= extent) {
            return null;
        }
        return new double[]{(x + px / (double) extent) / across, (y + py / (double) extent) / across};
    }

    private static void places(VectorTile.Layer layer, int x, int y, double across, List<Label> labels) {
        for (VectorTile.Feature feature : layer.features) {
            String name = feature.text("name");
            double[] at = point(feature, layer.extent, x, y, across);
            if (at == null || name.isEmpty()) {
                continue;
            }
            int rank = (int) feature.number("rank", 50);
            switch (feature.text("class")) {
                case "country":
                    add(labels, REGION, name, at, 1, 5.5, 60 + rank, null);
                    break;
                case "state":
                case "province":
                    add(labels, REGION, name, at, 4, 8.5, 80 + rank, null);
                    break;
                case "city":
                    // The few largest cities are set larger than the rest.
                    if (rank <= 4) {
                        add(labels, CITY, name, at, 3, 12.6, rank, null);
                    } else {
                        add(labels, TOWN, name, at, 6, 13.6, 90 + rank, null);
                    }
                    break;
                case "town":
                    add(labels, TOWN, name, at, 9, 14.6, 100 + rank, null);
                    break;
                case "village":
                    add(labels, TOWN, name, at, 11.5, 15.6, 150 + rank, null);
                    break;
                case "borough":
                case "suburb":
                    add(labels, DISTRICT, name, at, 11, 15.2, 380 + rank, null);
                    break;
                case "quarter":
                    add(labels, DISTRICT, name, at, 12.5, 16.2, 400 + rank, null);
                    break;
                case "neighbourhood":
                    add(labels, DISTRICT, name, at, 13.6, 17.2, 420 + rank, null);
                    break;
                default:
            }
        }
    }

    /**
     * Landmarks are the few kinds of place people steer by. The data also holds every shop, café and bicycle
     * stand; leaving those out is most of what keeps the map calm.
     */
    private static void landmarks(VectorTile.Layer layer, int x, int y, double across, List<Label> labels) {
        for (VectorTile.Feature feature : layer.features) {
            String name = feature.text("name");
            double[] at = point(feature, layer.extent, x, y, across);
            if (at == null || name.isEmpty()) {
                continue;
            }
            String sort = feature.text("subclass");
            int rank = (int) feature.number("rank", 30);
            switch (feature.text("class")) {
                case "railway":
                    if (sort.equals("station") || sort.equals("halt")) {
                        add(labels, name, at, 13, 300, rank, Mark.RAIL);
                    }
                    break;
                case "hospital":
                    if (sort.equals("hospital")) {
                        add(labels, name, at, 13.5, 310, rank, Mark.HEALTH);
                    }
                    break;
                case "stadium":
                    add(labels, name, at, 13.5, 320, rank, Mark.SIGHT);
                    break;
                case "zoo":
                case "aquarium":
                case "castle":
                    add(labels, name, at, 13.5, 325, rank, Mark.SIGHT);
                    break;
                case "museum":
                    add(labels, name, at, 14.5, 330, rank, Mark.MUSEUM);
                    break;
                case "attraction":
                    add(labels, name, at, rank <= 3 ? 14.5 : 16, 340, rank, Mark.SIGHT);
                    break;
                case "college":
                    add(labels, name, at, sort.equals("university") ? 14.5 : 15.5, 350, rank, Mark.CAMPUS);
                    break;
                case "town_hall":
                    if (sort.equals("townhall")) {
                        add(labels, name, at, 14.5, 360, rank, Mark.CIVIC);
                    } else if (sort.equals("courthouse")) {
                        add(labels, name, at, 16.5, 640, rank, Mark.CIVIC);
                    }
                    break;
                case "park":
                    add(labels, name, at, rank <= 2 ? 13.5 : rank <= 6 ? 15 : 16.5, 500, rank, Mark.PARK);
                    break;
                case "shop":
                    if (sort.equals("mall")) {
                        add(labels, name, at, 15, 520, rank, Mark.SHOPS);
                    }
                    break;
                case "theatre":
                case "cinema":
                    add(labels, name, at, 16, 600, rank, Mark.SIGHT);
                    break;
                case "library":
                    if (sort.equals("library")) {
                        add(labels, name, at, 16, 610, rank, Mark.LIBRARY);
                    }
                    break;
                case "school":
                    add(labels, name, at, 16.5, 620, rank, Mark.CAMPUS);
                    break;
                case "art_gallery":
                    add(labels, name, at, 16.8, 630, rank, Mark.MUSEUM);
                    break;
                case "monument":
                    add(labels, name, at, 16.8, 650, rank, Mark.SIGHT);
                    break;
                default:
            }
        }
    }

    private static void airports(VectorTile.Layer layer, int x, int y, double across, List<Label> labels) {
        for (VectorTile.Feature feature : layer.features) {
            String name = feature.text("name");
            double[] at = point(feature, layer.extent, x, y, across);
            if (at == null || name.isEmpty()) {
                continue;
            }
            // Airfields with an airline code are airports; the rest are heliports and private strips.
            if (feature.text("iata").isEmpty()) {
                continue;
            }
            boolean large = feature.text("class").equals("international");
            add(labels, name, at, large ? 9 : 10.5, 290, large ? 0 : 5, Mark.AIRPORT);
        }
    }

    private static void streets(VectorTile.Layer layer, int x, int y, double across, List<Label> labels) {
        for (VectorTile.Feature feature : layer.features) {
            if (feature.type != VectorTile.LINE) {
                continue;
            }
            double from;
            int weight;
            switch (feature.text("class")) {
                case "motorway":
                    from = 11.5;
                    weight = 1000;
                    break;
                case "trunk":
                    from = 11.5;
                    weight = 1010;
                    break;
                case "primary":
                    from = 13;
                    weight = 1020;
                    break;
                case "secondary":
                    from = 13.5;
                    weight = 1030;
                    break;
                case "tertiary":
                    from = 14.5;
                    weight = 1040;
                    break;
                case "minor":
                    from = 15.5;
                    weight = 1050;
                    break;
                case "service":
                    from = 17.5;
                    weight = 1060;
                    break;
                default: continue;
            }
            String name = feature.text("name");
            String number = feature.text("ref");
            for (int[] part : feature.parts) {
                if (part.length < 4) {
                    continue;
                }
                double[] line = new double[part.length];
                double length = 0;
                for (int index = 0; index < part.length; index += 2) {
                    line[index] = (x + part[index] / (double) layer.extent) / across;
                    line[index + 1] = (y + part[index + 1] / (double) layer.extent) / across;
                    if (index > 0) {
                        length += Math.hypot(part[index] - part[index - 2], part[index + 1] - part[index - 1]);
                    }
                }
                if (!name.isEmpty() && length >= 40) {
                    labels.add(new Label(STREET, name, 0, 0, line, from, 99, weight, null));
                }
                // A numbered highway carries its number on a small plate, halfway along the line.
                if (number.isEmpty() || number.length() > 5 || weight > 1020) {
                    continue;
                }
                double half = length / 2;
                for (int index = 2; index < part.length; index += 2) {
                    double step = Math.hypot(part[index] - part[index - 2], part[index + 1] - part[index - 1]);
                    if (step < half) {
                        half -= step;
                        continue;
                    }
                    double share = step == 0 ? 0 : half / step;
                    double middleX = part[index - 2] + (part[index] - part[index - 2]) * share;
                    double middleY = part[index - 1] + (part[index + 1] - part[index - 1]) * share;
                    if (middleX >= 0 && middleY >= 0 && middleX < layer.extent && middleY < layer.extent) {
                        labels.add(new Label(PLATE, number, (x + middleX / layer.extent) / across,
                                (y + middleY / layer.extent) / across, null, 8, 99, 900, null));
                    }
                    break;
                }
            }
        }
    }

    /** Close in, the data names every pond and fountain; those wait until the map is close enough to matter. */
    private static void water(VectorTile.Layer layer, int zoom, int x, int y, double across, List<Label> labels) {
        for (VectorTile.Feature feature : layer.features) {
            String name = feature.text("name");
            double[] at = point(feature, layer.extent, x, y, across);
            if (at == null || name.isEmpty()) {
                continue;
            }
            add(labels, WATER, name, at, zoom <= 12 ? 0 : 16.5, 99, 1500, null);
        }
    }

    private static void add(List<Label> labels, String name, double[] at, double from, int weight, int rank,
                            Mark mark) {
        add(labels, LANDMARK, name, at, from, 99, weight + Math.min(rank, 60), mark);
    }

    private static void add(List<Label> labels, int kind, String name, double[] at, double from, double to,
                            int weight, Mark mark) {
        labels.add(new Label(kind, name, at[0], at[1], null, from, to, weight, mark));
    }

    // ---- Laying the names out and drawing them --------------------------------------------------------------

    /**
     * Draws the names that belong in {@code view}.
     *
     * @param reserved parts of the screen that names must stay clear of, such as the station markers
     * @param making   how many nanoseconds this frame may spend turning names into pictures; names still
     *                 waiting when the time is up are left for the frames that follow
     * @return whether some names are still to come, in which case the map should be painted again soon
     */
    boolean paint(Graphics2D graphics, MapViewport view, List<Rectangle> reserved, long making) {
        MapStyle style = tiles.style();
        double zoom = view.getZoom();
        double world = MapViewport.TILE_SIZE * Math.pow(2, zoom);
        List<Spot> spots = new ArrayList<>();
        for (Sheet sheet : sheets(view, world)) {
            for (Label label : sheet.labels) {
                float alpha = (float) Math.max(0, Math.min(1, Math.min((zoom - label.from) / FADE,
                        (label.to - zoom) / FADE)));
                if (alpha <= 0 || (!landmarks && label.kind == LANDMARK)) {
                    continue;
                }
                if (label.line != null) {
                    along(label, view, world, alpha, spots);
                    continue;
                }
                MapViewport.Pixel at = view.place(label.x * world - view.getLeft(), label.y * world - view.getTop());
                if (at.x > -MARGIN && at.y > -MARGIN && at.x < view.getWidth() + MARGIN
                        && at.y < view.getHeight() + MARGIN) {
                    spots.add(new Spot(label, at.x, at.y, 0, alpha));
                }
            }
        }
        spots.sort(Comparator.comparingInt(spot -> spot.label.weight));
        Taken taken = new Taken();
        for (Rectangle box : reserved) {
            taken.add(box.x, box.y, box.x + box.width, box.y + box.height);
        }
        List<Spot> placed = new ArrayList<>();
        for (Spot spot : spots) {
            if (place(spot, taken)) {
                placed.add(spot);
            }
        }

        boolean waiting = false;
        long deadline = System.nanoTime() + making;
        Graphics2D g = (Graphics2D) graphics.create();
        try {
            double scale = g.getTransform().getScaleX();
            // Streets lie under everything else, then water and districts, then towns, then landmarks.
            for (int layer = 0; layer < 4; layer++) {
                for (Spot spot : placed) {
                    int kind = spot.label.kind;
                    int belongs = kind == STREET ? 0 : kind == LANDMARK ? 3 : kind == CITY || kind == TOWN ? 2 : 1;
                    if (belongs != layer) {
                        continue;
                    }
                    Sprite name = spot.label.sprite(style, scale, spot.align, spot.angle,
                            System.nanoTime() < deadline);
                    double turn = 0;
                    if (name == null) {
                        waiting = true;
                        // While the map is turning, a street's name is needed at a new slant on every frame.
                        // Until its sharp picture is made, the picture for another slant is turned to fit.
                        name = spot.label.nearest(style, scale, spot.align);
                        if (name == null) {
                            continue;
                        }
                        turn = spot.angle - name.angle;
                    }
                    if (kind == LANDMARK) {
                        stamp(g, disc(spot.label.mark, style, scale), spot.x, spot.y, spot.alpha);
                    }
                    if (turn == 0) {
                        stamp(g, name, spot.textX, spot.textY, spot.alpha);
                    } else {
                        stampTurned(g, name, spot.textX, spot.textY, spot.alpha, turn);
                    }
                }
            }
        } finally {
            g.dispose();
        }
        return waiting;
    }

    /**
     * The squares of names covering the view. Where a square has not arrived yet, the coarser square that
     * contains it stands in, so that names do not blink out while new data loads.
     */
    private List<Sheet> sheets(MapViewport view, double world) {
        int drawnFrom = DrawnTiles.dataZoom((int) Math.round(view.getZoom()));
        // One level before the map is drawn from the most detailed data, its names are fetched by themselves.
        int zoom = drawnFrom == VectorTile.MAX_ZOOM - 1 ? VectorTile.MAX_ZOOM : drawnFrom;
        int count = 1 << zoom;
        double size = world / count;
        // A turned view reaches further over the map than an upright one.
        double reachLeft = view.getReachLeft();
        double reachTop = view.getReachTop();
        double reachRight = reachLeft + view.getReachWidth();
        double reachBottom = reachTop + view.getReachHeight();
        int firstX = Math.max(0, (int) Math.floor((reachLeft - MARGIN) / size));
        int lastX = Math.min(count - 1, (int) Math.floor((reachRight + MARGIN) / size));
        int firstY = Math.max(0, (int) Math.floor((reachTop - MARGIN) / size));
        int lastY = Math.min(count - 1, (int) Math.floor((reachBottom + MARGIN) / size));
        Map<Long, Boolean> seen = new HashMap<>();
        List<Sheet> found = new ArrayList<>();
        for (int y = firstY; y <= lastY; y++) {
            for (int x = firstX; x <= lastX; x++) {
                for (int up = 0; up <= LOOK_UP && up <= zoom; up++) {
                    long key = TileLoader.key(zoom - up, x >> up, y >> up);
                    Boolean known = seen.get(key);
                    if (known == null) {
                        Sheet sheet = tiles.names(zoom - up, x >> up, y >> up);
                        known = sheet != null;
                        seen.put(key, known);
                        if (sheet != null) {
                            found.add(sheet);
                        }
                        if (sheet == null && up == 0 && zoom != drawnFrom && (x + 1) * size > reachLeft
                                && x * size < reachRight && (y + 1) * size > reachTop && y * size < reachBottom) {
                            tiles.fetchNames(zoom, x, y);
                        }
                    }
                    if (known) {
                        break;
                    }
                }
            }
        }
        return found;
    }

    /**
     * Finds where along a street its name can go. The spots are spread evenly along the whole street, so they
     * stay put as the map is dragged, and each is set straight along the stretch of street beneath it.
     */
    private static void along(Label label, MapViewport view, double world, float alpha, List<Spot> spots) {
        double[] line = label.line;
        int points = line.length / 2;
        double[] xs = new double[points];
        double[] ys = new double[points];
        double[] reach = new double[points];
        boolean visible = false;
        for (int index = 0; index < points; index++) {
            MapViewport.Pixel at = view.place(line[2 * index] * world - view.getLeft(),
                    line[2 * index + 1] * world - view.getTop());
            xs[index] = at.x;
            ys[index] = at.y;
            if (index > 0) {
                reach[index] = reach[index - 1] + Math.hypot(xs[index] - xs[index - 1], ys[index] - ys[index - 1]);
            }
            visible |= xs[index] > -MARGIN && ys[index] > -MARGIN && xs[index] < view.getWidth() + MARGIN
                    && ys[index] < view.getHeight() + MARGIN;
        }
        double length = reach[points - 1];
        label.measure();
        if (length < label.width + 16 || (!visible && length < 2 * MARGIN)) {
            return;
        }
        int repeats = Math.max(1, (int) Math.round(length / STREET_EVERY));
        double[] start = new double[2];
        double[] end = new double[2];
        for (int repeat = 0; repeat < repeats; repeat++) {
            double middle = length * (2 * repeat + 1) / (2 * repeats);
            at(xs, ys, reach, middle - label.width / 2, start);
            at(xs, ys, reach, middle + label.width / 2, end);
            double x = (start[0] + end[0]) / 2;
            double y = (start[1] + end[1]) / 2;
            if (x < -MARGIN || y < -MARGIN || x > view.getWidth() + MARGIN || y > view.getHeight() + MARGIN) {
                continue;
            }
            // A name set straight across a sharp bend would leave the street, so it is not put there.
            if (Math.hypot(end[0] - start[0], end[1] - start[1]) < 0.92 * label.width) {
                continue;
            }
            double angle = Math.atan2(end[1] - start[1], end[0] - start[0]);
            if (angle > Math.PI / 2) {
                angle -= Math.PI;
            } else if (angle < -Math.PI / 2) {
                angle += Math.PI;
            }
            // Whole degrees, so that the name's picture is not made again for every tiny change of slant.
            spots.add(new Spot(label, x, y, Math.toRadians(Math.round(Math.toDegrees(angle))), alpha));
        }
    }

    /** The point a given distance along a line. */
    private static void at(double[] xs, double[] ys, double[] reach, double distance, double[] point) {
        int index = 1;
        while (index < reach.length - 1 && reach[index] < distance) {
            index++;
        }
        double span = reach[index] - reach[index - 1];
        double part = span <= 0 ? 0 : Math.max(0, Math.min(1, (distance - reach[index - 1]) / span));
        point[0] = xs[index - 1] + (xs[index] - xs[index - 1]) * part;
        point[1] = ys[index - 1] + (ys[index] - ys[index - 1]) * part;
    }

    /** Claims room for a name if there is any, trying each side of a landmark's disc in turn. */
    private static boolean place(Spot spot, Taken taken) {
        Label label = spot.label;
        label.measure();
        double room = ROOM[label.kind];
        double halfWidth = label.width / 2.0;
        double halfHeight = label.height / 2.0;
        if (label.kind == STREET) {
            if (taken.repeats(label.text, spot.x, spot.y, SAME_NAME_APART)) {
                return false;
            }
            // A slanted name is fenced in by a row of small squares, which hug it far closer than one box.
            int squares = Math.max(1, (int) Math.ceil(label.width / label.height));
            double cos = Math.cos(spot.angle);
            double sin = Math.sin(spot.angle);
            double half = halfHeight + room;
            for (int pass = 0; pass < 2; pass++) {
                for (int square = 0; square < squares; square++) {
                    double along = ((square + 0.5) / squares - 0.5) * label.width;
                    double x = spot.x + cos * along;
                    double y = spot.y + sin * along;
                    if (pass == 0) {
                        if (!taken.free(x - half, y - half, x + half, y + half)) {
                            return false;
                        }
                    } else {
                        taken.add(x - half, y - half, x + half, y + half);
                    }
                }
            }
            taken.name(label.text, spot.x, spot.y);
            return true;
        }
        if (taken.repeats(label.text, spot.x, spot.y, SAME_NAME_APART)) {
            return false;
        }
        if (label.kind != LANDMARK) {
            // A town's name may step aside for something in its way; lesser names are simply left out.
            double stepX = halfWidth + 24;
            double stepY = label.height + 16;
            double[][] shifts = label.kind == CITY || label.kind == TOWN
                    ? new double[][]{{0, 0}, {0, -stepY}, {0, stepY}, {stepX, -stepY}, {-stepX, -stepY}, {stepX, stepY},
                            {-stepX, stepY}, {0, -2 * stepY}, {0, 2 * stepY}}
                    : label.kind == DISTRICT ? new double[][]{{0, 0}, {0, -stepY}, {0, stepY}}
                    : new double[][]{{0, 0}};
            for (double[] shift : shifts) {
                double x = spot.x + shift[0];
                double y = spot.y + shift[1];
                if (!taken.free(x - halfWidth - room, y - halfHeight - room, x + halfWidth + room,
                        y + halfHeight + room)) {
                    continue;
                }
                taken.add(x - halfWidth - room, y - halfHeight - room, x + halfWidth + room, y + halfHeight + room);
                taken.name(label.text, spot.x, spot.y);
                spot.textX = x;
                spot.textY = y;
                return true;
            }
            return false;
        }
        double disc = DISC + 2;
        if (!taken.free(spot.x - disc - room, spot.y - disc - room, spot.x + disc + room, spot.y + disc + room)) {
            return false;
        }
        // The name goes to the right of the disc if it can, else to the left, else underneath.
        double[][] sides = {
                {spot.x + disc + 2 + halfWidth, spot.y, LEFT},
                {spot.x - disc - 2 - halfWidth, spot.y, RIGHT},
                {spot.x, spot.y + disc + 1 + halfHeight, CENTRE}};
        for (double[] side : sides) {
            double left = side[0] - halfWidth - room;
            double top = side[1] - halfHeight - room / 2;
            double right = side[0] + halfWidth + room;
            double bottom = side[1] + halfHeight + room / 2;
            if (!taken.free(left, top, right, bottom)) {
                continue;
            }
            taken.add(left, top, right, bottom);
            taken.add(spot.x - disc - room, spot.y - disc - room, spot.x + disc + room, spot.y + disc + room);
            taken.name(label.text, spot.x, spot.y);
            spot.textX = side[0];
            spot.textY = side[1];
            spot.align = (int) side[2];
            return true;
        }
        return false;
    }

    /** Draws a picture centred on a point, lined up with the screen's own pixels so that it stays sharp. */
    private static void stamp(Graphics2D g, Sprite sprite, double x, double y, float alpha) {
        AffineTransform frame = g.getTransform();
        Point2D corner = frame.transform(new Point2D.Double(x - sprite.width / 2, y - sprite.height / 2), null);
        Graphics2D direct = (Graphics2D) g.create();
        try {
            direct.setTransform(AffineTransform.getTranslateInstance(Math.round(corner.getX()),
                    Math.round(corner.getY())));
            if (alpha < 1) {
                direct.setComposite(AlphaComposite.SrcOver.derive(alpha));
            }
            direct.drawImage(sprite.image, 0, 0, null);
        } finally {
            direct.dispose();
        }
    }

    /** Draws a picture centred on a point and turned about it, for a slant no picture has been made for yet. */
    private static void stampTurned(Graphics2D g, Sprite sprite, double x, double y, float alpha, double turn) {
        Point2D middle = g.getTransform().transform(new Point2D.Double(x, y), null);
        Graphics2D direct = (Graphics2D) g.create();
        try {
            direct.setTransform(AffineTransform.getTranslateInstance(middle.getX(), middle.getY()));
            direct.rotate(turn);
            direct.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            if (alpha < 1) {
                direct.setComposite(AlphaComposite.SrcOver.derive(alpha));
            }
            direct.drawImage(sprite.image, -sprite.image.getWidth() / 2, -sprite.image.getHeight() / 2, null);
        } finally {
            direct.dispose();
        }
    }

    /** The disc for one kind of landmark: a coloured circle with a white picture, ringed to lift it off the map. */
    private Sprite disc(Mark mark, MapStyle style, double scale) {
        Sprite sprite = discs.get(mark);
        if (sprite != null && sprite.style == style && sprite.scale == scale) {
            return sprite;
        }
        double size = 2 * DISC + 6;
        BufferedImage image = new BufferedImage((int) Math.ceil(size * scale) + 1, (int) Math.ceil(size * scale) + 1,
                BufferedImage.TYPE_INT_ARGB_PRE);
        Graphics2D g = image.createGraphics();
        try {
            sharp(g);
            g.scale(scale, scale);
            g.translate(size / 2, size / 2);
            g.setColor(style.markRing);
            g.fill(new Ellipse2D.Double(-DISC - 1.5, -DISC - 1.5, 2 * DISC + 3, 2 * DISC + 3));
            g.setColor(mark.color(style));
            g.fill(new Ellipse2D.Double(-DISC, -DISC, 2 * DISC, 2 * DISC));
            g.setColor(Color.WHITE);
            g.fill(glyph(mark));
        } finally {
            g.dispose();
        }
        sprite = new Sprite(image, size, size, style, scale, CENTRE, 0);
        discs.put(mark, sprite);
        return sprite;
    }

    private static void sharp(Graphics2D g) {
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
    }

    private static Font spaced(Font font, float tracking) {
        return font.deriveFont(Map.of(TextAttribute.TRACKING, tracking));
    }

    private static float wide(String text, Font font) {
        return (float) font.createGlyphVector(MEASURE, text).getLogicalBounds().getWidth();
    }

    /** Breaks a long name at spaces into at most three lines. */
    private static String[] wrap(String text, Font font, double limit) {
        if (limit <= 0 || wide(text, font) <= limit) {
            return new String[]{text};
        }
        List<String> lines = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : text.split(" ")) {
            if (line.length() > 0 && lines.size() < 2 && wide(line + " " + word, font) > limit) {
                lines.add(line.toString());
                line.setLength(0);
            }
            if (line.length() > 0) {
                line.append(' ');
            }
            line.append(word);
        }
        lines.add(line.toString());
        return lines.toArray(new String[0]);
    }

    /** The white picture inside a disc, drawn around the origin and about eleven points across. */
    private static synchronized Shape glyph(Mark mark) {
        return GLYPHS.computeIfAbsent(mark, MapLabels::draw);
    }

    private static Shape draw(Mark mark) {
        Area shape = new Area();
        switch (mark) {
            case PARK:
                shape.add(new Area(new Ellipse2D.Double(-3.7, -5.4, 7.4, 7.4)));
                shape.add(new Area(new Rectangle2D.Double(-0.8, 1.4, 1.6, 4)));
                break;
            case HEALTH:
                shape.add(new Area(new Rectangle2D.Double(-1.6, -4.8, 3.2, 9.6)));
                shape.add(new Area(new Rectangle2D.Double(-4.8, -1.6, 9.6, 3.2)));
                break;
            case CAMPUS: case LIBRARY:
                if (mark == Mark.CAMPUS) {
                    shape.add(new Area(polygon(-5.8, -1.3, 0, -4.3, 5.8, -1.3, 0, 1.7)));
                    Path2D.Double band = new Path2D.Double();
                    band.moveTo(-3.3, 0.9);
                    band.lineTo(-3.3, 3);
                    band.quadTo(0, 5.4, 3.3, 3);
                    band.lineTo(3.3, 0.9);
                    band.lineTo(0, 2.6);
                    band.closePath();
                    shape.add(new Area(band));
                } else {
                    shape.add(new Area(polygon(-5.2, -3.4, -0.5, -2.2, -0.5, 4, -5.2, 2.8)));
                    shape.add(new Area(polygon(0.5, -2.2, 5.2, -3.4, 5.2, 2.8, 0.5, 4)));
                }
                break;
            case MUSEUM: case CIVIC:
                shape.add(new Area(polygon(-5.2, -1.9, 0, -5, 5.2, -1.9)));
                for (double left : new double[]{-4, -0.8, 2.4}) {
                    shape.add(new Area(new Rectangle2D.Double(left, -1, 1.6, 4)));
                }
                shape.add(new Area(new Rectangle2D.Double(-5.2, 3.5, 10.4, 1.5)));
                break;
            case SIGHT:
                double[] star = new double[20];
                for (int point = 0; point < 10; point++) {
                    double radius = point % 2 == 0 ? 5.5 : 2.3;
                    double turn = Math.toRadians(-90 + 36 * point);
                    star[2 * point] = radius * Math.cos(turn);
                    star[2 * point + 1] = radius * Math.sin(turn) + 0.3;
                }
                shape.add(new Area(polygon(star)));
                break;
            case RAIL:
                shape.add(new Area(new RoundRectangle2D.Double(-3.8, -5, 7.6, 7.8, 3, 3)));
                shape.subtract(new Area(new RoundRectangle2D.Double(-2.5, -3.6, 5, 2.6, 1, 1)));
                shape.subtract(new Area(new Ellipse2D.Double(-2.6, 0.3, 1.4, 1.4)));
                shape.subtract(new Area(new Ellipse2D.Double(1.2, 0.3, 1.4, 1.4)));
                shape.add(new Area(polygon(-3.2, 3.4, -1.9, 3.4, -3.3, 5.4, -4.6, 5.4)));
                shape.add(new Area(polygon(1.9, 3.4, 3.2, 3.4, 4.6, 5.4, 3.3, 5.4)));
                break;
            case AIRPORT:
                shape.add(new Area(polygon(0, -5.6, 1, -4.2, 1, -1.4, 5.6, 1.6, 5.6, 2.9, 1, 1.5, 0.8, 3.7, 2.4, 4.9,
                        2.4, 5.6, 0, 5, -2.4, 5.6, -2.4, 4.9, -0.8, 3.7, -1, 1.5, -5.6, 2.9, -5.6, 1.6, -1, -1.4, -1,
                        -4.2)));
                break;
            default:
                shape.add(new Area(new RoundRectangle2D.Double(-4.2, -1.6, 8.4, 6.6, 2, 2)));
                shape.add(new Area(new BasicStroke(1.3f).createStrokedShape(
                        new Arc2D.Double(-2.2, -4.6, 4.4, 5.6, 0, 180, Arc2D.OPEN))));
        }
        return shape;
    }

    private static Path2D polygon(double... points) {
        Path2D.Double path = new Path2D.Double();
        path.moveTo(points[0], points[1]);
        for (int index = 2; index < points.length; index += 2) {
            path.lineTo(points[index], points[index + 1]);
        }
        path.closePath();
        return path;
    }
}
