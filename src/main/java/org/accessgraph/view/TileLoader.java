package org.accessgraph.view;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.LinkedBlockingDeque;
import org.accessgraph.interface_adapter.TileGateway;

/**
 * Keeps recently shown tiles in memory as pictures and prepares missing ones in the background, newest view
 * first. Call every method except the constructors on the Swing event dispatch thread.
 */
final class TileLoader {
    /** Downloads or draws the picture of one tile. It is called off the UI thread and may block. */
    interface Source {
        BufferedImage tile(int zoom, int x, int y) throws IOException, InterruptedException;
    }

    private static final int CAPACITY = 320;
    /** The OpenStreetMap tile policy allows at most two simultaneous downloads. */
    private static final int THREADS = 2;
    /** How a tile's colours are calmed: the share of colour kept, and how far each value is lifted to white. */
    private static final int COLOUR_KEPT = 50;
    private static final int LIFT = 32;
    private static final int PAPER = 250;
    private final Source source;
    private final int capacity;
    private final Executor dispatch;
    private final Runnable changed;
    private final Map<Long, BufferedImage> memory = new LinkedHashMap<>(CAPACITY, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<Long, BufferedImage> eldest) {
            return size() > capacity;
        }
    };
    private final Set<Long> failed = new HashSet<>();
    private final Set<Long> queued = ConcurrentHashMap.newKeySet();
    private final LinkedBlockingDeque<Long> pending = new LinkedBlockingDeque<>();
    private volatile Set<Long> wanted = Set.of();
    /** Goes up each time the pictures are thrown away, so that one made for the old look is not kept. */
    private volatile int look;

    /** Shows ready-made tile pictures from a tile server. */
    TileLoader(TileGateway gateway, Executor dispatch, Runnable changed) {
        this((zoom, x, y) -> opaque(gateway.tile(zoom, x, y)), THREADS, CAPACITY, dispatch, changed);
    }

    TileLoader(Source source, int threads, int capacity, Executor dispatch, Runnable changed) {
        this.source = source;
        this.capacity = capacity;
        this.dispatch = dispatch;
        this.changed = changed;
        for (int index = 0; index < threads; index++) {
            Thread worker = new Thread(this::work, "accessgraph-tiles-" + index);
            worker.setDaemon(true);
            // Preparing tiles must not take the processor from the thread that is drawing a zoom in progress.
            worker.setPriority(Thread.NORM_PRIORITY - 2);
            worker.start();
        }
    }

    static long key(int zoom, int x, int y) {
        return (long) zoom << 40 | (long) x << 20 | y;
    }

    BufferedImage get(int zoom, int x, int y) {
        return memory.get(key(zoom, x, y));
    }

    /** Replaces the tiles on screen, most important first. Tiles that scrolled away are not prepared. */
    void want(List<Long> keys) {
        wanted = Set.copyOf(keys);
        for (int index = keys.size() - 1; index >= 0; index--) {
            long key = keys.get(index);
            if (!memory.containsKey(key) && !failed.contains(key) && queued.add(key)) {
                pending.offerFirst(key);
            }
        }
    }

    boolean isLoading() {
        return queued.stream().anyMatch(wanted::contains);
    }

    boolean hasFailures() {
        return failed.stream().anyMatch(wanted::contains);
    }

    void retry() {
        failed.clear();
    }

    void cancel() {
        wanted = Set.of();
        pending.clear();
    }

    /** Throws every picture away, for when the source would now draw them differently. */
    void reset() {
        look++;
        memory.clear();
        failed.clear();
    }

    private void work() {
        while (true) {
            long key;
            try {
                key = pending.takeFirst();
            } catch (InterruptedException exception) {
                return;
            }
            if (!wanted.contains(key)) {
                queued.remove(key);
                continue;
            }
            int madeFor = look;
            BufferedImage image = null;
            try {
                image = source.tile((int) (key >>> 40), (int) (key >>> 20 & 0xFFFFF), (int) (key & 0xFFFFF));
            } catch (IOException | RuntimeException exception) {
                image = null;
            } catch (InterruptedException exception) {
                return;
            }
            BufferedImage loaded = image;
            dispatch.execute(() -> {
                if (madeFor != look) {
                    // The look changed while this was being made. Make it again.
                    pending.offerFirst(key);
                    return;
                }
                if (loaded != null) {
                    memory.put(key, loaded);
                } else {
                    failed.add(key);
                }
                queued.remove(key);
                changed.run();
            });
        }
    }

    /**
     * Prepares a downloaded tile for drawing, once and off the UI thread. PNG tiles decode as indexed images,
     * which Java 2D scales slowly, so the tile is copied to plain RGB, and its colours are calmed on the way.
     */
    private static BufferedImage opaque(BufferedImage image) {
        int width = image.getWidth();
        int height = image.getHeight();
        int[] pixels = image.getRGB(0, 0, width, height, null, 0, width);
        for (int index = 0; index < pixels.length; index++) {
            pixels[index] = calm(pixels[index]);
        }
        // The pixels go in through setRGB, which leaves the copy eligible for fast drawing.
        BufferedImage copy = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        copy.setRGB(0, 0, width, height, pixels, 0, width);
        return copy;
    }

    /**
     * Tones one map colour down. The standard OpenStreetMap tiles carry every shop, label and building
     * outline at full strength, which competes with the stations drawn on top. Keeping about half the colour
     * and lifting everything toward white lets the base map recede while its streets and names stay readable.
     */
    static int calm(int rgb) {
        int red = (rgb >> 16) & 255;
        int green = (rgb >> 8) & 255;
        int blue = rgb & 255;
        int grey = (red * 54 + green * 183 + blue * 19) >> 8;
        return (calm(red, grey) << 16) | (calm(green, grey) << 8) | calm(blue, grey);
    }

    private static int calm(int channel, int grey) {
        int muted = grey + (channel - grey) * COLOUR_KEPT / 100;
        return muted + (PAPER - muted) * LIFT / 100;
    }
}
