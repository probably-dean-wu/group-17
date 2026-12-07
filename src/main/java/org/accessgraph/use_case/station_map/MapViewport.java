package org.accessgraph.use_case.station_map;

/**
 * A viewport in Web Mercator world pixels. Zoom, drag, and resize preserve the requested anchor. The view can
 * be turned about its middle so that a direction other than north is at the top.
 */
public final class MapViewport {
    public static final int TILE_SIZE = 256;
    public static final int MAX_ZOOM = 19;
    /** The length of the equator, which is what the whole map is wide at any zoom. */
    private static final double EQUATOR_METRES = 40_075_016.686;
    private final double zoom;
    private final int width;
    private final int height;
    private final double left;
    private final double top;
    /** The compass direction at the top of the view, in degrees clockwise from north. */
    private final double bearing;

    private MapViewport(double zoom, int width, int height, double left, double top, double bearing) {
        final double world = worldSize(zoom);
        this.zoom = zoom;
        this.width = width;
        this.height = height;
        this.left = left % world;
        this.top = world < height ? (world - height) / 2.0 : Math.max(0, Math.min(world - height, top));
        this.bearing = bearing;
    }

    public static MapViewport centered(double latitude, double longitude, int zoom, int width, int height) {
        return centered(latitude, longitude, (double) zoom, width, height);
    }

    /** As above, at a zoom level that need not be a whole number. */
    public static MapViewport centered(double latitude, double longitude, double zoom, int width, int height) {
        if (!(zoom >= 0 && zoom <= MAX_ZOOM) || width < 1 || height < 1) {
            throw new IllegalArgumentException("Invalid map dimensions or zoom.");
        }
        Pixel center = project(latitude, longitude, zoom);
        return new MapViewport(zoom, width, height, center.x - width / 2.0, center.y - height / 2.0, 0);
    }

    /**
     * A view of the same size and turned the same way that shows everything between two corners, as large as
     * it will go without passing {@code closest}. The box is centered in the part of the view left clear by
     * the margins, which is where it can be seen when panels cover the edges of the map.
     */
    public MapViewport framing(double south, double west, double north, double east, int leftMargin,
                               int topMargin, int rightMargin, int bottomMargin, double closest) {
        int clearWidth = Math.max(40, width - leftMargin - rightMargin);
        int clearHeight = Math.max(40, height - topMargin - bottomMargin);
        // Measured at zoom 0, where the whole world is one tile across.
        Pixel first = project(north, west, 0);
        Pixel second = project(south, east, 0);
        double spanX = Math.max(1e-9, Math.abs(second.x - first.x));
        double spanY = Math.max(1e-9, Math.abs(second.y - first.y));
        // On a turned view the box lies at a slant, and takes up more room across and less down, or the reverse.
        double cos = Math.abs(Math.cos(Math.toRadians(bearing)));
        double sin = Math.abs(Math.sin(Math.toRadians(bearing)));
        double acrossScreen = spanX * cos + spanY * sin;
        double downScreen = spanX * sin + spanY * cos;
        // The view rests on a quarter of a zoom level, a little further out than the tightest fit.
        double fitting = Math.floor(Math.log(Math.min(clearWidth / acrossScreen, clearHeight / downScreen))
                / Math.log(2) * 4) / 4;
        double level = Math.max(0, Math.min(Math.min(MAX_ZOOM, closest), fitting));
        double scale = Math.pow(2, level);
        double middleX = (first.x + second.x) / 2 * scale;
        double middleY = (first.y + second.y) / 2 * scale;
        // Where the middle of the clear space lies on the map as it would be drawn without the turn.
        double[] target = unturned(leftMargin + clearWidth / 2.0, topMargin + clearHeight / 2.0);
        return new MapViewport(level, width, height, middleX - target[0], middleY - target[1], bearing);
    }

    /**
     * The view part of the way from this one to {@code target}: 0 is this view and 1 is the target. The place
     * at the center of the view, the zoom level and the direction at the top all move steadily, which is what
     * a glide between two views looks like. The view turns the shorter way round.
     */
    public MapViewport toward(MapViewport target, double progress) {
        if (progress <= 0) {
            return this;
        }
        if (progress >= 1) {
            return target;
        }
        double level = zoom + (target.zoom - zoom) * progress;
        double fromX = (left + width / 2.0) / worldSize(zoom);
        double fromY = (top + height / 2.0) / worldSize(zoom);
        double toX = (target.left + target.width / 2.0) / worldSize(target.zoom);
        double toY = (target.top + target.height / 2.0) / worldSize(target.zoom);
        double world = worldSize(level);
        double turn = ((target.bearing - bearing + 540) % 360) - 180;
        return new MapViewport(level, width, height, (fromX + (toX - fromX) * progress) * world - width / 2.0,
                (fromY + (toY - fromY) * progress) * world - height / 2.0, compass(bearing + turn * progress));
    }

    /** The same view turned about its middle so that {@code degrees}, clockwise from north, is at the top. */
    public MapViewport turned(double degrees) {
        double direction = compass(degrees);
        return direction == bearing ? this : new MapViewport(zoom, width, height, left, top, direction);
    }

    public double getZoom() {
        return zoom;
    }

    public int getWidth() {
        return width;
    }

    public int getHeight() {
        return height;
    }

    /** The compass direction at the top of the view, in degrees clockwise from north; 0 when north is up. */
    public double getBearing() {
        return bearing;
    }

    /**
     * Where the view's left edge would be on the map if the view were not turned. The turn is about the
     * middle of the view, so this and {@link #getTop()} also say where the map lies before it is turned.
     */
    public double getLeft() {
        return left;
    }

    public double getTop() {
        return top;
    }

    /**
     * The part of the unturned map that can be seen: the view itself when north is up, and otherwise the
     * upright box around the turned view. Given as a left edge, a top edge, a width and a height.
     */
    public double getReachLeft() {
        return left + width / 2.0 - reachAcross();
    }

    public double getReachTop() {
        return top + height / 2.0 - reachDown();
    }

    public double getReachWidth() {
        return 2 * reachAcross();
    }

    public double getReachHeight() {
        return 2 * reachDown();
    }

    private double reachAcross() {
        double turn = Math.toRadians(bearing);
        return (width * Math.abs(Math.cos(turn)) + height * Math.abs(Math.sin(turn))) / 2;
    }

    private double reachDown() {
        double turn = Math.toRadians(bearing);
        return (width * Math.abs(Math.sin(turn)) + height * Math.abs(Math.cos(turn))) / 2;
    }

    /** How many metres of ground one pixel covers at the middle of the view, which shrinks away from the equator. */
    public double metresPerPixel() {
        double world = worldSize(zoom);
        double middle = (top + height / 2.0) / world;
        double latitude = Math.atan(Math.sinh(Math.PI * (1 - 2 * middle)));
        return EQUATOR_METRES * Math.cos(latitude) / world;
    }

    public boolean canZoomIn() {
        return zoom < MAX_ZOOM;
    }

    public boolean canZoomOut() {
        return zoom > 0;
    }

    public MapViewport zoomAt(double steps, double x, double y) {
        return zoomTo(zoom + steps, x, y);
    }

    /** Zooms to an exact level, keeping the world point under (x, y) fixed on screen. */
    public MapViewport zoomTo(double target, double x, double y) {
        double next = Math.max(0, Math.min(MAX_ZOOM, target));
        if (next == zoom) {
            return this;
        }
        double scale = Math.pow(2, next - zoom);
        double[] anchor = unturned(x, y);
        return new MapViewport(next, width, height, (left + anchor[0]) * scale - anchor[0],
                (top + anchor[1]) * scale - anchor[1], bearing);
    }

    /** Moves the map by a drag across the screen, whichever way the view is turned. */
    public MapViewport pan(double dx, double dy) {
        double turn = Math.toRadians(bearing);
        double mapX = bearing == 0 ? dx : dx * Math.cos(turn) - dy * Math.sin(turn);
        double mapY = bearing == 0 ? dy : dx * Math.sin(turn) + dy * Math.cos(turn);
        return new MapViewport(zoom, width, height, left - mapX, top - mapY, bearing);
    }

    /** Resizes the view, keeping the same place in its middle. */
    public MapViewport resize(int newWidth, int newHeight) {
        if (newWidth == width && newHeight == height) {
            return this;
        }
        return new MapViewport(zoom, newWidth, newHeight, left + (width - newWidth) / 2.0,
                top + (height - newHeight) / 2.0, bearing);
    }

    /** Where a place on Earth falls on screen. */
    public Pixel screenPoint(double latitude, double longitude) {
        Pixel point = project(latitude, longitude, zoom);
        double world = worldSize(zoom);
        double x = point.x - left;
        x += Math.rint((width / 2.0 - x) / world) * world;
        return place(x, point.y - top);
    }

    /**
     * Where a point of the map falls on screen. The point is given in pixels across and down from
     * {@link #getLeft()} and {@link #getTop()}, which is where it would be drawn if the view were not turned.
     */
    public Pixel place(double mapX, double mapY) {
        if (bearing == 0) {
            return new Pixel(mapX, mapY);
        }
        double turn = Math.toRadians(bearing);
        double dx = mapX - width / 2.0;
        double dy = mapY - height / 2.0;
        return new Pixel(width / 2.0 + dx * Math.cos(turn) + dy * Math.sin(turn),
                height / 2.0 - dx * Math.sin(turn) + dy * Math.cos(turn));
    }

    /** The reverse of {@link #place}: where a point of the screen lies on the map before it is turned. */
    private double[] unturned(double x, double y) {
        if (bearing == 0) {
            return new double[]{x, y};
        }
        double turn = Math.toRadians(bearing);
        double dx = x - width / 2.0;
        double dy = y - height / 2.0;
        return new double[]{width / 2.0 + dx * Math.cos(turn) - dy * Math.sin(turn),
                height / 2.0 + dx * Math.sin(turn) + dy * Math.cos(turn)};
    }

    /** A direction brought into the range from 0 up to, but not including, 360 degrees. */
    private static double compass(double degrees) {
        double direction = degrees % 360;
        if (direction < 0) {
            direction += 360;
        }
        // The last sliver before a full turn is north itself, not almost north.
        return direction >= 360 - 1e-9 || direction < 1e-9 ? 0 : direction;
    }

    private static double worldSize(double zoom) {
        return TILE_SIZE * Math.pow(2, zoom);
    }

    private static Pixel project(double latitude, double longitude, double zoom) {
        double world = worldSize(zoom);
        double limitedLatitude = Math.max(-85.05112878, Math.min(85.05112878, latitude));
        double sin = Math.sin(Math.toRadians(limitedLatitude));
        return new Pixel((longitude + 180) / 360 * world,
                (0.5 - Math.log((1 + sin) / (1 - sin)) / (4 * Math.PI)) * world);
    }

    /** A point on screen, in pixels from the view's top-left corner. */
    public static final class Pixel {
        public final double x;
        public final double y;

        private Pixel(double x, double y) {
            this.x = x;
            this.y = y;
        }
    }
}
