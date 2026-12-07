package org.accessgraph.view;

import java.awt.GraphicsEnvironment;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.LinkedBlockingDeque;
import org.accessgraph.interface_adapter.VectorTile;
import org.accessgraph.interface_adapter.VectorTileGateway;

/**
 * Turns raw map data into tile pictures. One square of data serves several tiles: it is drawn one level
 * closer than it was cut for, as such data is meant to be, and enlarged further for views closer than the
 * data goes. The names found in each square are kept aside for {@link MapLabels} to draw over the map.
 */
final class DrawnTiles implements TileLoader.Source {
    /** Decoded squares are large, so only the few in use are kept; their names are small and kept longer. */
    private static final int DATA_KEPT = 20;
    private static final int NAMES_KEPT = 400;
    private static final long PICTURE_BYTES = 120L * 1024 * 1024;
    /** Requests for names alone wait in a short line; when the map moves on, the oldest are given up. */
    private static final int NAMES_QUEUED = 32;
    private static final int NAME_THREADS = 2;
    private final VectorTileGateway gateway;
    private final int pixels;
    private final Map<Long, VectorTile> data = recent(DATA_KEPT);
    private final Map<Long, MapLabels.Sheet> names = recent(NAMES_KEPT);
    private final Map<Long, Object> loading = new ConcurrentHashMap<>();
    private final Set<Long> namesAsked = ConcurrentHashMap.newKeySet();
    private final LinkedBlockingDeque<Long> namesWanted = new LinkedBlockingDeque<>();
    private volatile MapStyle style = MapStyle.LIGHT;
    private Executor dispatch = Runnable::run;
    private Runnable namesArrived = () -> { };
    private boolean namesStarted;

    /**
     * Creates the source of map pictures, drawn from vector tiles.
     *
     * @param pixels the width of a tile picture, which is more than a tile's 256 points on a dense display
     */
    DrawnTiles(VectorTileGateway gateway, int pixels) {
        this.gateway = gateway;
        this.pixels = pixels;
    }

    /** Tile pictures as sharp as the main display, up to twice the usual size. */
    static int pixelsForDisplay() {
        double scale = GraphicsEnvironment.isHeadless() ? 1 : GraphicsEnvironment.getLocalGraphicsEnvironment()
                .getDefaultScreenDevice().getDefaultConfiguration().getDefaultTransform().getScaleX();
        return (int) Math.round(256 * Math.max(1, Math.min(2, scale)));
    }

    /** How many pictures fit in the memory set aside for them. */
    int capacity() {
        return (int) Math.max(96, Math.min(320, PICTURE_BYTES / (4L * pixels * pixels)));
    }

    /** The zoom level of the data that tiles at {@code zoom} are drawn from. */
    static int dataZoom(int zoom) {
        return Math.max(0, Math.min(VectorTile.MAX_ZOOM, zoom - 1));
    }

    MapStyle style() {
        return style;
    }

    void setStyle(MapStyle style) {
        this.style = style;
    }

    @Override public BufferedImage tile(int zoom, int x, int y) throws IOException, InterruptedException {
        int dataZoom = dataZoom(zoom);
        int shift = zoom - dataZoom;
        int dataX = x >> shift;
        int dataY = y >> shift;
        return TilePainter.paint(load(dataZoom, dataX, dataY), dataZoom, dataX, dataY, zoom, x, y, pixels, style);
    }

    /** The names in one square of data, or null if that square is not in memory. */
    MapLabels.Sheet names(int zoom, int x, int y) {
        synchronized (data) {
            return names.get(TileLoader.key(zoom, x, y));
        }
    }

    /** Has {@code arrived} run, by way of {@code dispatch}, whenever names asked for by themselves come in. */
    void onNames(Executor dispatch, Runnable arrived) {
        this.dispatch = dispatch;
        this.namesArrived = arrived;
    }

    /**
     * Fetches the names of a square that no tile is being drawn from. Landmarks and districts are only in the
     * most detailed data, which the map is not drawn from until it is zoomed in a little further; fetching
     * their names early lets them show at the zoom the map opens at. Call on one thread only.
     */
    void fetchNames(int zoom, int x, int y) {
        long key = TileLoader.key(zoom, x, y);
        if (!namesAsked.add(key)) {
            return;
        }
        namesWanted.offerFirst(key);
        while (namesWanted.size() > NAMES_QUEUED) {
            Long dropped = namesWanted.pollLast();
            if (dropped != null) {
                namesAsked.remove(dropped);
            }
        }
        if (!namesStarted) {
            namesStarted = true;
            for (int index = 0; index < NAME_THREADS; index++) {
                Thread worker = new Thread(this::fetchNames, "accessgraph-names-" + index);
                worker.setDaemon(true);
                worker.start();
            }
        }
    }

    private void fetchNames() {
        while (true) {
            try {
                long key = namesWanted.takeFirst();
                int zoom = (int) (key >>> 40);
                int x = (int) (key >>> 20 & 0xFFFFF);
                int y = (int) (key & 0xFFFFF);
                boolean known;
                synchronized (data) {
                    known = names.containsKey(key);
                }
                if (!known) {
                    MapLabels.Sheet sheet = MapLabels.read(gateway.tile(zoom, x, y), zoom, x, y);
                    synchronized (data) {
                        names.put(key, sheet);
                    }
                }
                namesAsked.remove(key);
                dispatch.execute(namesArrived);
            } catch (IOException | RuntimeException exception) {
                // The square stays asked for, so it is not tried again until the map is reloaded.
            } catch (InterruptedException exception) {
                return;
            }
        }
    }

    /** Lets names that could not be fetched be asked for again. */
    void retryNames() {
        if (namesWanted.isEmpty()) {
            namesAsked.clear();
        }
    }

    private VectorTile load(int zoom, int x, int y) throws IOException, InterruptedException {
        long key = TileLoader.key(zoom, x, y);
        // Several tiles are drawn from one square at once; only the first of them fetches it.
        Object turn = loading.computeIfAbsent(key, missing -> new Object());
        try {
            synchronized (turn) {
                VectorTile tile;
                synchronized (data) {
                    tile = data.get(key);
                }
                if (tile == null) {
                    tile = gateway.tile(zoom, x, y);
                    boolean named;
                    synchronized (data) {
                        named = names.containsKey(key);
                    }
                    // Names already read from this square are kept, along with the pictures made of them.
                    MapLabels.Sheet sheet = named ? null : MapLabels.read(tile, zoom, x, y);
                    synchronized (data) {
                        data.put(key, tile);
                        if (sheet != null) {
                            names.putIfAbsent(key, sheet);
                        }
                    }
                }
                return tile;
            }
        } finally {
            loading.remove(key, turn);
        }
    }

    private static <V> Map<Long, V> recent(int kept) {
        return new LinkedHashMap<>(kept, 0.75f, true) {
            @Override protected boolean removeEldestEntry(Map.Entry<Long, V> eldest) {
                return size() > kept;
            }
        };
    }
}
