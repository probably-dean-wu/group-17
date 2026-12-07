package org.accessgraph.interface_adapter;

import java.util.List;
import java.util.Map;

/**
 * One square of raw map data: named layers of points, lines and areas, each with its attributes. Nothing here
 * says how the map should look; the view decides what to draw and how. Coordinates are in the layer's own
 * grid, which runs from 0 to {@link Layer#extent} across the tile and may reach a little past it.
 */
public final class VectorTile {
    /** The greatest zoom level at which map data is published. Closer views enlarge data from this level. */
    public static final int MAX_ZOOM = 14;
    public static final int POINT = 1;
    public static final int LINE = 2;
    public static final int AREA = 3;
    private static final Layer NOTHING = new Layer(4096, List.of());
    private final Map<String, Layer> layers;

    public VectorTile(Map<String, Layer> layers) {
        this.layers = Map.copyOf(layers);
    }

    /** The layer with this name, or an empty layer when the tile has none. */
    public Layer layer(String name) {
        return layers.getOrDefault(name, NOTHING);
    }

    /** One kind of map content, such as water, roads or place names. */
    public static final class Layer {
        public final int extent;
        public final List<Feature> features;

        public Layer(int extent, List<Feature> features) {
            this.extent = extent;
            this.features = List.copyOf(features);
        }
    }

    /** One point set, line or area with its attributes. */
    public static final class Feature {
        /** {@link #POINT}, {@link #LINE} or {@link #AREA}. */
        public final int type;
        /** Each part is a run of x, y pairs: the points of a point set, one line, or one ring of an area. */
        public final int[][] parts;
        private final Map<String, Object> tags;

        /** Creates a feature of the given type, with its attributes and parts. */
        public Feature(int type, Map<String, Object> tags, int[][] parts) {
            this.type = type;
            this.tags = tags;
            this.parts = parts;
        }

        /** The attribute as text, or an empty string when the feature does not have it. */
        public String text(String key) {
            Object value = tags.get(key);
            return value == null ? "" : value.toString();
        }

        /** The attribute as a number, or {@code fallback} when it is missing or not a number. */
        public double number(String key, double fallback) {
            Object value = tags.get(key);
            return value instanceof Number ? ((Number) value).doubleValue() : fallback;
        }
    }
}
