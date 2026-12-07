package org.accessgraph.data_access;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.accessgraph.interface_adapter.VectorTile;

/**
 * Reads a tile in the Mapbox Vector Tile format, which is a small protocol-buffers message: a tile holds
 * layers, a layer holds features and the shared lists of attribute names and values they refer to, and a
 * feature's shape is a compact list of move-to, line-to and close-path commands.
 */
final class VectorTileDecoder {
    private static final int VARINT = 0;
    private static final int FIXED64 = 1;
    private static final int BYTES = 2;
    private static final int FIXED32 = 5;
    private static final int MOVE_TO = 1;
    private static final int LINE_TO = 2;

    private VectorTileDecoder() { }

    static VectorTile decode(byte[] bytes) throws IOException {
        try {
            Map<String, VectorTile.Layer> layers = new HashMap<>();
            Reader tile = new Reader(bytes, 0, bytes.length);
            while (tile.more()) {
                int key = tile.key();
                if (key >>> 3 == 3 && (key & 7) == BYTES) {
                    readLayer(tile.message(), layers);
                } else {
                    tile.skip(key & 7);
                }
            }
            return new VectorTile(layers);
        } catch (IndexOutOfBoundsException | IllegalArgumentException damaged) {
            throw new IOException("The map data could not be read.", damaged);
        }
    }

    private static void readLayer(Reader layer, Map<String, VectorTile.Layer> layers) {
        String name = "";
        int extent = 4096;
        List<String> keys = new ArrayList<>();
        List<Object> values = new ArrayList<>();
        List<Reader> features = new ArrayList<>();
        while (layer.more()) {
            int key = layer.key();
            switch (key >>> 3) {
                case 1:
                    name = layer.string();
                    break;
                case 2:
                    features.add(layer.message());
                    break;
                case 3:
                    keys.add(layer.string());
                    break;
                case 4:
                    values.add(readValue(layer.message()));
                    break;
                case 5:
                    extent = (int) layer.varint();
                    break;
                default: layer.skip(key & 7);
            }
        }
        // Features refer to the names and values by position, and those lists may follow the features.
        List<VectorTile.Feature> decoded = new ArrayList<>(features.size());
        for (Reader feature : features) {
            decoded.add(readFeature(feature, keys, values));
        }
        layers.put(name, new VectorTile.Layer(extent, decoded));
    }

    private static Object readValue(Reader value) {
        Object result = "";
        while (value.more()) {
            int key = value.key();
            switch (key >>> 3) {
                case 1:
                    result = value.string();
                    break;
                case 2:
                    result = Float.intBitsToFloat((int) value.fixed(4));
                    break;
                case 3:
                    result = Double.longBitsToDouble(value.fixed(8));
                    break;
                case 4:
                case 5:
                    result = value.varint();
                    break;
                case 6:
                    result = unzigzag(value.varint());
                    break;
                case 7:
                    result = value.varint() != 0;
                    break;
                default: value.skip(key & 7);
            }
        }
        return result;
    }

    private static VectorTile.Feature readFeature(Reader feature, List<String> keys, List<Object> values) {
        int type = 0;
        Map<String, Object> tags = new HashMap<>();
        int[][] parts = new int[0][];
        Reader shape = null;
        while (feature.more()) {
            int key = feature.key();
            switch (key >>> 3) {
                case 2:
                    Reader pairs = feature.message();
                    while (pairs.more()) {
                        int name = (int) pairs.varint();
                        int value = (int) pairs.varint();
                        if (name < keys.size() && value < values.size()) {
                            tags.put(keys.get(name), values.get(value));
                        }
                    }
                    break;
                case 3:
                    type = (int) feature.varint();
                    break;
                case 4:
                    shape = feature.message();
                    break;
                default: feature.skip(key & 7);
            }
        }
        if (shape != null) {
            parts = readShape(shape, type);
        }
        return new VectorTile.Feature(type, tags, parts);
    }

    /**
     * Turns the drawing commands into runs of points. The cursor carries on from one command to the next, and
     * every coordinate is stored as its change from the one before.
     */
    private static int[][] readShape(Reader shape, int type) {
        List<int[]> parts = new ArrayList<>();
        int[] run = new int[16];
        int length = 0;
        int x = 0;
        int y = 0;
        while (shape.more()) {
            int command = (int) shape.varint();
            int count = command >>> 3;
            int kind = command & 7;
            if (kind != MOVE_TO && kind != LINE_TO) {
                continue;
            }
            for (int index = 0; index < count; index++) {
                // Each move starts a new line or ring. The points of a point set stay together in one run.
                if (kind == MOVE_TO && type != VectorTile.POINT && length > 0) {
                    parts.add(Arrays.copyOf(run, length));
                    length = 0;
                }
                x += (int) unzigzag(shape.varint());
                y += (int) unzigzag(shape.varint());
                if (length + 2 > run.length) {
                    run = Arrays.copyOf(run, run.length * 2);
                }
                run[length++] = x;
                run[length++] = y;
            }
        }
        if (length > 0) {
            parts.add(Arrays.copyOf(run, length));
        }
        return parts.toArray(new int[0][]);
    }

    private static long unzigzag(long encoded) {
        return (encoded >>> 1) ^ -(encoded & 1);
    }

    /** A cursor over one message. */
    private static final class Reader {
        private final byte[] bytes;
        private final int end;
        private int position;

        Reader(byte[] bytes, int start, int end) {
            this.bytes = bytes;
            this.position = start;
            this.end = end;
        }

        boolean more() {
            return position < end;
        }

        int key() {
            return (int) varint();
        }

        long varint() {
            long value = 0;
            for (int shift = 0; shift < 64; shift += 7) {
                if (position >= end) {
                    throw new IndexOutOfBoundsException("Number cut short.");
                }
                byte next = bytes[position++];
                value |= (long) (next & 0x7F) << shift;
                if (next >= 0) {
                    return value;
                }
            }
            throw new IllegalArgumentException("Number too long.");
        }

        long fixed(int size) {
            if (position + size > end) {
                throw new IndexOutOfBoundsException("Number cut short.");
            }
            long value = 0;
            for (int index = 0; index < size; index++) {
                value |= (long) (bytes[position++] & 0xFF) << (8 * index);
            }
            return value;
        }

        /** The nested message that starts here. */
        Reader message() {
            int length = (int) varint();
            if (length < 0 || position + length > end) {
                throw new IndexOutOfBoundsException("Message cut short.");
            }
            Reader inner = new Reader(bytes, position, position + length);
            position += length;
            return inner;
        }

        String string() {
            Reader text = message();
            return new String(bytes, text.position, text.end - text.position, StandardCharsets.UTF_8);
        }

        void skip(int wireType) {
            switch (wireType) {
                case VARINT:
                    varint();
                    break;
                case FIXED64:
                    fixed(8);
                    break;
                case BYTES:
                    message();
                    break;
                case FIXED32:
                    fixed(4);
                    break;
                default: throw new IllegalArgumentException("Unknown field type.");
            }
        }
    }
}
