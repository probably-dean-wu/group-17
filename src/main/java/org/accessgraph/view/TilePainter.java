package org.accessgraph.view;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.util.function.Predicate;
import org.accessgraph.interface_adapter.VectorTile;

/**
 * Draws the ground of the map (land, water, green space, buildings and roads) for one tile from raw map data.
 * Names and landmarks are not drawn here; they are placed over the finished map so that they stay sharp and
 * upright whatever the zoom. The data comes in the OpenMapTiles layout, whose layer and class names appear
 * below.
 */
final class TilePainter {
    private static final String[] ROADS = {"service", "minor", "tertiary", "secondary", "primary", "trunk", "motorway"};
    /** The width of each kind of road, in pixels of a 256-pixel tile at zoom 14. */
    private static final double[] WIDTHS = {1.0, 1.7, 2.4, 2.9, 3.4, 3.8, 4.2};
    /** The first zoom level at which each kind of road is drawn. */
    private static final int[] FROM_ZOOM = {16, 13, 11, 10, 8, 5, 5};
    private static final int BUILDINGS_FROM_ZOOM = 16;

    private final VectorTile data;
    private final MapStyle style;
    private final int zoom;
    private final int pixels;
    /** How many of these tiles fit across the data tile; more than one when the data is enlarged. */
    private final double across;
    private final double cellX;
    private final double cellY;
    private final Graphics2D g;

    private TilePainter(VectorTile data, int dataZoom, int dataX, int dataY, int zoom, int x, int y, int pixels,
                        MapStyle style, Graphics2D g) {
        this.data = data;
        this.style = style;
        this.zoom = zoom;
        this.pixels = pixels;
        this.g = g;
        across = Math.pow(2, zoom - dataZoom);
        cellX = x - dataX * across;
        cellY = y - dataY * across;
    }

    /**
     * Draws tile ({@code zoom}, {@code x}, {@code y}) from the data of tile ({@code dataZoom}, {@code dataX},
     * {@code dataY}), which is the same tile or the one that contains it at a lower zoom level.
     *
     * @param pixels the width and height of the picture; more than 256 gives a sharper map on dense displays
     */
    static BufferedImage paint(VectorTile data, int dataZoom, int dataX, int dataY, int zoom, int x, int y,
                               int pixels, MapStyle style) {
        BufferedImage image = new BufferedImage(pixels, pixels, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
            new TilePainter(data, dataZoom, dataX, dataY, zoom, x, y, pixels, style, g).paint();
        } finally {
            g.dispose();
        }
        return image;
    }

    private void paint() {
        g.setColor(style.land);
        g.fillRect(0, 0, pixels, pixels);

        fill("landcover", feature -> is(feature, "class", "sand"), style.sand);
        fill("landcover", feature -> is(feature, "class", "wood", "grass", "wetland"), style.green);
        fill("landuse", feature -> is(feature, "class", "commercial", "retail"), style.commercial);
        fill("landuse", feature -> is(feature, "class", "industrial", "railway"), style.industrial);
        fill("landuse", feature -> is(feature, "class", "hospital"), style.hospital);
        fill("landuse", feature -> is(feature, "class", "school", "university", "college", "kindergarten"),
                style.education);
        fill("landuse", feature -> is(feature, "class", "cemetery", "stadium", "pitch", "playground", "track"),
                style.green);
        fill("park", feature -> true, style.green);
        fill("water", feature -> !is(feature, "brunnel", "tunnel"), style.water);
        stroke("waterway", feature -> !is(feature, "brunnel", "tunnel"), style.water, wide(1.2), false);
        fill("aeroway", feature -> true, style.aeroway);
        stroke("aeroway", feature -> is(feature, "class", "runway"), style.aeroway, wide(7), false);
        stroke("aeroway", feature -> is(feature, "class", "taxiway"), style.aeroway, wide(1.6), false);

        if (zoom >= BUILDINGS_FROM_ZOOM) {
            Path2D buildings = shapes("building", VectorTile.AREA, feature -> true);
            g.setColor(style.building);
            g.fill(buildings);
            g.setColor(style.buildingEdge);
            g.setStroke(new BasicStroke((float) (0.6 * pixels / 256.0)));
            g.draw(buildings);
        }

        if (zoom >= 12) {
            stroke("transportation", feature -> is(feature, "class", "rail") && !is(feature, "brunnel", "tunnel"),
                    style.rail, wide(0.9), false);
        }
        if (zoom >= 17) {
            stroke("transportation", feature -> is(feature, "class", "path", "track"), style.path, wide(0.5), true);
        }
        // Roads on the ground first, then the bridges that cross over them.
        roads(false);
        roads(true);
    }

    /** Every kind of road gets its outline before any gets its surface, so that junctions join up cleanly. */
    private void roads(boolean bridges) {
        Path2D[] lines = new Path2D[ROADS.length];
        Path2D[] ramps = new Path2D[ROADS.length];
        for (int kind = 0; kind < ROADS.length; kind++) {
            if (zoom < FROM_ZOOM[kind]) {
                continue;
            }
            String name = ROADS[kind];
            Predicate<VectorTile.Feature> here = feature -> is(feature, "class", name)
                    && is(feature, "brunnel", "bridge") == bridges;
            lines[kind] = shapes("transportation", VectorTile.LINE, here.and(feature -> feature.number("ramp",
                    0) == 0));
            ramps[kind] = shapes("transportation", VectorTile.LINE, here.and(feature -> feature.number("ramp",
                    0) != 0));
        }
        for (int pass = 0; pass < 2; pass++) {
            boolean surface = pass == 1;
            for (int kind = 0; kind < ROADS.length; kind++) {
                if (lines[kind] == null) {
                    continue;
                }
                boolean fast = kind >= 5;
                g.setColor(surface ? (fast ? style.highway : style.road)
                        : fast ? style.highwayEdge : kind >= 3 ? style.mainRoadEdge : style.roadEdge);
                double width = wide(WIDTHS[kind]);
                double edge = surface ? 0 : 2 * Math.max(0.6, Math.min(1.1, width * 0.28)) * pixels / 256.0;
                g.setStroke(new BasicStroke((float) (width + edge), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g.draw(lines[kind]);
                g.setStroke(new BasicStroke((float) (width * 0.62 + edge), BasicStroke.CAP_ROUND,
                        BasicStroke.JOIN_ROUND));
                g.draw(ramps[kind]);
            }
        }
    }

    /**
     * A line width in picture pixels. Widths are given for zoom 14. Lines thin out as the map zooms out, and
     * close in they grow almost as fast as the map itself, so that streets keep something like their true
     * width on the ground.
     */
    private double wide(double atFourteen) {
        double grown = zoom <= 14 ? atFourteen * Math.pow(0.72, 14 - zoom)
                : atFourteen * 1.5 * Math.pow(1.8, zoom - 15);
        return Math.max(0.5, grown) * pixels / 256.0;
    }

    private void fill(String layer, Predicate<VectorTile.Feature> wanted, Color color) {
        g.setColor(color);
        g.fill(shapes(layer, VectorTile.AREA, wanted));
    }

    private void stroke(String layer, Predicate<VectorTile.Feature> wanted, Color color, double width, boolean dashed) {
        g.setColor(color);
        g.setStroke(dashed
                ? new BasicStroke((float) width, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND, 1f,
                        new float[]{(float) (width * 3), (float) (width * 2)}, 0f)
                : new BasicStroke((float) width, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(shapes(layer, VectorTile.LINE, wanted));
    }

    /**
     * Gathers the wanted features of a layer into one shape, in picture pixels. Outer rings and holes wind in
     * opposite directions in the data, so the non-zero rule fills areas and leaves their holes open.
     */
    private Path2D shapes(String layerName, int type, Predicate<VectorTile.Feature> wanted) {
        VectorTile.Layer layer = data.layer(layerName);
        Path2D.Float path = new Path2D.Float(Path2D.WIND_NON_ZERO);
        double scale = pixels * across / layer.extent;
        double left = cellX * layer.extent / across;
        double top = cellY * layer.extent / across;
        double size = layer.extent / across;
        // Anything wholly outside this tile, allowing for the width of a line, need not be drawn.
        double margin = size * 0.25;
        for (VectorTile.Feature feature : layer.features) {
            if (feature.type != type || !wanted.test(feature)) {
                continue;
            }
            for (int[] part : feature.parts) {
                if (part.length < (type == VectorTile.AREA ? 6 : 4) || outside(part, left, top, size, margin)) {
                    continue;
                }
                path.moveTo((part[0] - left) * scale, (part[1] - top) * scale);
                for (int index = 2; index < part.length; index += 2) {
                    path.lineTo((part[index] - left) * scale, (part[index + 1] - top) * scale);
                }
                if (type == VectorTile.AREA) {
                    path.closePath();
                }
            }
        }
        return path;
    }

    private static boolean outside(int[] part, double left, double top, double size, double margin) {
        int minX = Integer.MAX_VALUE;
        int minY = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE;
        int maxY = Integer.MIN_VALUE;
        for (int index = 0; index < part.length; index += 2) {
            minX = Math.min(minX, part[index]);
            maxX = Math.max(maxX, part[index]);
            minY = Math.min(minY, part[index + 1]);
            maxY = Math.max(maxY, part[index + 1]);
        }
        return maxX < left - margin || minX > left + size + margin || maxY < top - margin || minY > top + size + margin;
    }

    private static boolean is(VectorTile.Feature feature, String key, String... values) {
        String actual = feature.text(key);
        for (String value : values) {
            if (value.equals(actual)) {
                return true;
            }
        }
        return false;
    }
}
