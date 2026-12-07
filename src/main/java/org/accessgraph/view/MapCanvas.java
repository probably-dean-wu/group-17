package org.accessgraph.view;

import static org.accessgraph.use_case.station_map.MapViewport.MAX_ZOOM;
import static org.accessgraph.use_case.station_map.MapViewport.TILE_SIZE;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.event.ActionEvent;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Consumer;
import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.JPanel;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.border.Border;
import org.accessgraph.entity.GeoPosition;
import org.accessgraph.entity.Station;
import org.accessgraph.interface_adapter.plan_route.PlanRouteState;
import org.accessgraph.use_case.station_map.MapViewport;

/** Paints map tiles straight from memory so panning and zooming never wait for the network. */
final class MapCanvas extends JPanel {
    interface Gestures {
        void zoom(double steps, double xFraction, double yFraction);

        void zoomStep(int direction);

        void pan(double xFraction, double yFraction);

        /** Turns the map clockwise by this many degrees; turning is optional, so the default does nothing. */
        default void turn(double degrees) { }
    }

    private static final Color DEVICE = new Color(0x246BD5);
    /** The pill behind a station's name in the dark appearance; in the light one it is white. */
    private static final Color TAG_DARK = new Color(0x2B2D32);
    /** A journey is drawn as a blue line with a darker edge, lifted off the map by a pale surround. */
    private static final Color TRAIL = new Color(0x1A82F7);
    private static final Color TRAIL_EDGE = new Color(0x0C5FC4);
    private static final Color TRAIL_SURROUND = new Color(255, 255, 255, 215);
    private static final double PULSE_SECONDS = 2.4;
    /** How far the map turns for each pixel the pointer is dragged with the secondary button held down. */
    private static final double TURN_PER_PIXEL = 0.4;
    /** How far one notch of the wheel moves the zoom. Trackpads report small fractions of a notch. */
    private static final double ZOOM_PER_NOTCH = 0.3;
    private static final int ANCESTOR_LEVELS = 6;
    private static final int DESCENDANT_LEVELS = 2;
    /** How long one frame may spend turning the map's names into pictures: at rest, and during a zoom. */
    private static final long MAKING_NANOS = 4_000_000L;
    private static final long HURRIED_MAKING_NANOS = 1_000_000L;
    /** Station names fade in between these zoom levels, once the map is close enough to separate them. */
    private static final double LABEL_ZOOM_START = 14.5;
    private static final double LABEL_ZOOM_FULL = 15;
    private static final Font LABEL_FONT = Ui.font(13, true);
    private static final int LABEL_PADDING_X = 9;
    private static final int LABEL_PADDING_Y = 4;
    private static final int LEADER_X = 12;
    private static final int LEADER_Y = 12;
    private static final int[][] LABEL_DIRECTIONS = {{1, -1}, {-1, -1}, {1, 1}, {-1, 1}};
    private final TileLoader tiles;
    /** Names and landmarks drawn over a map that this application draws itself; null over tile pictures. */
    private MapLabels labels;
    private MapViewport viewport;
    private MapViewport heading;
    private GeoPosition position;
    private List<Station> stations = List.of();
    /** The journey to draw over the map, from start to finish; empty when there is none. */
    private List<PlanRouteState.Point> trail = List.of();
    /** The parts of the map hidden under floating controls, which names are kept out of. */
    private List<Rectangle> covered = List.of();
    /** The transit lines, station to station, and whether they are being shown. */
    private List<TransitLine> tracks = List.of();
    private boolean transit;
    /** The station singled out by a search or a click, marked and named whatever the zoom; null for none. */
    private PlanRouteState.Point chosen;
    private Color chosenTone = Ui.STATION;
    private Consumer<Station> picked = station -> { };
    private Point last;
    /** Where the pointer was last seen during a drag that turns the map. */
    private Point turning;
    private final Timer pulse = Anim.loop(40, this::beat);
    private BufferedImage frosted;
    private boolean frostedStale = true;
    private boolean quiet;
    private Runnable namesWaiting = () -> { };

    MapCanvas(TileLoader tiles, Gestures gestures) {
        this.tiles = tiles;
        setOpaque(true);
        setBackground(new Color(0xECEAE5));
        setFocusable(true);
        getAccessibleContext().setAccessibleName("TTC station map");
        getAccessibleContext().setAccessibleDescription(
                "Scroll or press plus and minus to zoom. Drag or use the arrow keys to move the map.");
        MouseAdapter mouse = new MouseAdapter() {
            @Override public void mousePressed(MouseEvent event) {
                if (viewport != null && SwingUtilities.isLeftMouseButton(event)) {
                    requestFocusInWindow(FocusEvent.Cause.MOUSE_EVENT);
                    last = event.getPoint();
                } else if (viewport != null && SwingUtilities.isRightMouseButton(event)) {
                    turning = event.getPoint();
                }
            }

            @Override public void mouseDragged(MouseEvent event) {
                if (turning != null) {
                    // Dragging sideways with the secondary button turns the map about its middle.
                    int across = event.getX() - turning.x;
                    turning = event.getPoint();
                    if (across != 0) {
                        gestures.turn(across * TURN_PER_PIXEL);
                    }
                    return;
                }
                if (last == null) {
                    return;
                }
                int dx = event.getX() - last.x;
                int dy = event.getY() - last.y;
                last = event.getPoint();
                if (dx != 0 || dy != 0) {
                    gestures.pan(dx / (double) getWidth(), dy / (double) getHeight());
                }
            }

            @Override public void mouseReleased(MouseEvent event) {
                last = null;
                turning = null;
            }

            /** A click on a station picks it; a double-click zooms in one level on the place clicked. */
            @Override public void mouseClicked(MouseEvent event) {
                if (viewport == null || !SwingUtilities.isLeftMouseButton(event)) {
                    return;
                }
                Station under = stationAt(event.getX(), event.getY());
                if (event.getClickCount() == 1 && under != null) {
                    picked.accept(under);
                } else if (event.getClickCount() == 2) {
                    gestures.zoom(1, event.getX() / (double) getWidth(), event.getY() / (double) getHeight());
                }
            }

            /** The pointer turns into a hand over a station, to show that it can be picked. */
            @Override public void mouseMoved(MouseEvent event) {
                boolean over = viewport != null && stationAt(event.getX(), event.getY()) != null;
                setCursor(over ? Cursor.getPredefinedCursor(Cursor.HAND_CURSOR) : Cursor.getDefaultCursor());
            }

            @Override public void mouseWheelMoved(MouseWheelEvent event) {
                if (viewport == null || last != null) {
                    return;
                }
                event.consume();
                double steps = -event.getPreciseWheelRotation() * ZOOM_PER_NOTCH;
                if (steps != 0) {
                    gestures.zoom(steps, event.getX() / (double) getWidth(), event.getY() / (double) getHeight());
                }
            }
        };
        addMouseListener(mouse);
        addMouseMotionListener(mouse);
        addMouseWheelListener(mouse);
        bind("LEFT", () -> gestures.pan(0.15, 0));
        bind("RIGHT", () -> gestures.pan(-0.15, 0));
        bind("UP", () -> gestures.pan(0, 0.15));
        bind("DOWN", () -> gestures.pan(0, -0.15));
        for (String key : new String[]{"EQUALS", "shift EQUALS", "PLUS", "ADD"}) {
            bind(key, () -> gestures.zoomStep(1));
        }
        for (String key : new String[]{"MINUS", "SUBTRACT"}) {
            bind(key, () -> gestures.zoomStep(-1));
        }
        Border focus = BorderFactory.createLineBorder(Ui.ACCENT, 2);
        addFocusListener(new FocusAdapter() {
            @Override public void focusGained(FocusEvent event) {
                if (Ui.fromKeyboard(event)) {
                    setBorder(focus);
                }
            }

            @Override public void focusLost(FocusEvent event) {
                setBorder(null);
            }
        });
    }

    private void bind(String key, Runnable action) {
        getInputMap(WHEN_FOCUSED).put(KeyStroke.getKeyStroke(key), key);
        getActionMap().put(key, new AbstractAction() {
            @Override public void actionPerformed(ActionEvent event) {
                if (viewport != null) {
                    action.run();
                }
            }
        });
    }

    void setStations(List<Station> stations) {
        this.stations = List.copyOf(stations);
    }

    /**
     * Sets the names drawn over the map.
     *
     * @param waiting run when a frame had to leave some names out for lack of time, so that the owner can
     *                paint another frame
     */
    void setLabels(MapLabels labels, Runnable waiting) {
        this.labels = labels;
        this.namesWaiting = waiting;
    }

    /** Draws a journey over the map as a line through its points, marking its stops and naming its two ends. */
    void setTrail(List<PlanRouteState.Point> trail) {
        this.trail = List.copyOf(trail);
        repaint();
    }

    /** Has {@code picked} run with the station whenever one is clicked on the map. */
    void onPick(Consumer<Station> picked) {
        this.picked = picked;
    }

    /** Singles a place out with a larger marker in {@code tone} and its name, at every zoom. */
    void setChosen(String name, double latitude, double longitude, Color tone) {
        chosen = new PlanRouteState.Point(latitude, longitude, name);
        chosenTone = tone;
        repaint();
    }

    void clearChosen() {
        if (chosen == null) {
            return;
        }
        chosen = null;
        repaint();
    }

    /** The station whose dot is under a point of the map, or null. */
    private Station stationAt(int x, int y) {
        Station nearest = null;
        double best = 11;
        for (Station station : stations) {
            MapViewport.Pixel point = viewport.screenPoint(station.getLatitude(), station.getLongitude());
            double distance = Math.hypot(point.x - x, point.y - y);
            if (distance < best) {
                best = distance;
                nearest = station;
            }
        }
        return nearest;
    }

    void setTracks(List<TransitLine> tracks) {
        this.tracks = List.copyOf(tracks);
    }

    /** Draws the transit lines over the map and leaves the landmarks out, or goes back to the ordinary map. */
    void setTransit(boolean shown) {
        transit = shown;
        if (labels != null) {
            labels.setLandmarks(!shown);
        }
        repaint();
    }

    boolean showsTransit() {
        return transit;
    }

    /** The colour a line is known by, from the TTC's own map. */
    static Color lineColour(String line) {
        switch (line) {
            case "Line 1": return new Color(0xF2B600);
            case "Line 2": return new Color(0x00A650);
            case "Line 4": return new Color(0xB5367E);
            default: return new Color(0x7A7F87);
        }
    }

    void setCovered(List<Rectangle> covered) {
        if (covered.equals(this.covered)) {
            return;
        }
        this.covered = List.copyOf(covered);
        repaint();
    }

    /** The colour shown where no map has been drawn yet, which should match the map's land. */
    void setGround(Color ground) {
        setBackground(ground);
        repaint();
    }

    void setViewport(MapViewport viewport) {
        setViewport(viewport, viewport);
    }

    /**
     * Shows {@code viewport} now. {@code heading} is the view a zoom in progress will come to rest on. Tiles
     * are requested for that view, so none are downloaded for the levels passed through on the way there.
     */
    void setViewport(MapViewport viewport, MapViewport heading) {
        prepare(viewport, heading);
        repaint();
    }

    /** As {@link #setViewport(MapViewport, MapViewport)}, for a caller that paints the frame itself at once. */
    void prepare(MapViewport viewport, MapViewport heading) {
        this.viewport = viewport;
        this.heading = heading;
        frostedStale = true;
        if (heading != null) {
            double centerX = heading.getWidth() / 2.0;
            double centerY = heading.getHeight() / 2.0;
            List<Tile> visible = visibleTiles(heading);
            visible.sort(Comparator.comparingDouble(tile -> tile.distanceSquared(centerX, centerY)));
            List<Long> keys = new ArrayList<>(visible.size());
            for (Tile tile : visible) {
                keys.add(TileLoader.key(tile.zoom, tile.x, tile.y));
            }
            tiles.want(keys);
        }
    }

    void reloadTiles() {
        tiles.retry();
        setViewport(viewport, heading);
    }

    void setPosition(GeoPosition position) {
        if (position == this.position) {
            return;
        }
        this.position = position;
        if (position == null) {
            pulse.stop();
        } else {
            pulse.start();
        }
        repaint();
    }

    void clear() {
        viewport = null;
        heading = null;
        position = null;
        last = null;
        pulse.stop();
        tiles.cancel();
        repaint();
    }

    /** Everything that changes the map asks for a repaint, which is also when its blurred copy goes stale. */
    @Override public void repaint(long time, int x, int y, int width, int height) {
        if (!quiet) {
            frostedStale = true;
        }
        super.repaint(time, x, y, width, height);
    }

    /** Redraws just the ring around the device position, so that it appears to pulse. */
    private void beat() {
        if (position == null || viewport == null) {
            return;
        }
        MapViewport.Pixel point = viewport.screenPoint(position.getLatitude(), position.getLongitude());
        quiet = true;
        repaint((int) point.x - 42, (int) point.y - 42, 84, 84);
        quiet = false;
    }

    /** A small, blurred copy of the map for glass controls to show through; null until there is a map. */
    BufferedImage frosted() {
        if (viewport == null || getWidth() < 1 || getHeight() < 1) {
            return null;
        }
        BufferedImage buffer = Glass.snapshot(frosted, getWidth(), getHeight());
        if (buffer != frosted || frostedStale) {
            frosted = buffer;
            frostedStale = false;
            Graphics2D g = buffer.createGraphics();
            try {
                g.scale(buffer.getWidth() / (double) getWidth(), buffer.getHeight() / (double) getHeight());
                paintScene(g, false);
            } finally {
                g.dispose();
            }
            Glass.frost(buffer);
        }
        return frosted;
    }

    @Override protected void paintComponent(Graphics graphics) {
        Graphics2D g = (Graphics2D) graphics.create();
        try {
            paintScene(g, true);
        } finally {
            g.dispose();
        }
    }

    /** Paints the map. Without {@code detail} the labels and the device position are left out. */
    private void paintScene(Graphics2D g, boolean detail) {
        g.setColor(getBackground());
        g.fillRect(0, 0, getWidth(), getHeight());
        if (viewport == null) {
            return;
        }
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        // The ground is laid out north up and then turned about the middle of the view. Everything drawn
        // over it afterwards is placed where the turned map puts it, and stays upright.
        Graphics2D ground = (Graphics2D) g.create();
        if (viewport.getBearing() != 0) {
            ground.rotate(-Math.toRadians(viewport.getBearing()), getWidth() / 2.0, getHeight() / 2.0);
        }
        for (Tile tile : visibleTiles(viewport)) {
            BufferedImage image = tiles.get(tile.zoom, tile.x, tile.y);
            if (image != null) {
                ground.drawImage(image, tile.left, tile.top, tile.right - tile.left, tile.bottom - tile.top, null);
            } else {
                // Until the exact tile arrives, show what is already in memory: a coarser parent tile,
                // then any sharper child tiles on top (these are what the map just showed when zooming out).
                drawAncestor(ground, tile);
                drawDescendants(ground, tile.zoom, tile.x, tile.y, tile.left, tile.top, tile.right, tile.bottom,
                        DESCENDANT_LEVELS);
            }
        }
        ground.dispose();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        drawTracks(g);
        drawTrail(g);
        // Seen from far away the stations crowd together, so their dots shrink to keep them apart.
        double dot = Math.max(2.5, Math.min(5, 5 - (13 - viewport.getZoom()) * 0.8));
        List<Pin> pins = new ArrayList<>();
        for (Station station : stations) {
            MapViewport.Pixel point = viewport.screenPoint(station.getLatitude(), station.getLongitude());
            if (point.x > -10 && point.y > -10 && point.x < getWidth() + 10 && point.y < getHeight() + 10) {
                Pin pin = new Pin(station.getName(), (int) Math.round(point.x), (int) Math.round(point.y));
                pins.add(pin);
                drawDot(g, pin.x, pin.y, dot);
            }
        }
        if (chosen != null) {
            MapViewport.Pixel point = viewport.screenPoint(chosen.getLatitude(), chosen.getLongitude());
            disc(g, point, 17, new Color(chosenTone.getRed(), chosenTone.getGreen(), chosenTone.getBlue(), 56));
            disc(g, point, 10.5, Color.WHITE);
            disc(g, point, 7.5, chosenTone);
        }
        if (!detail) {
            return;
        }
        List<Rectangle> taken = new ArrayList<>(covered);
        int reach = (int) Math.ceil(dot) + 3;
        for (Pin pin : pins) {
            taken.add(new Rectangle(pin.x - reach, pin.y - reach, 2 * reach, 2 * reach));
        }
        drawTrailStops(g);
        List<Tag> ends = placeEnds(g, taken);
        List<Tag> tags = placeTags(g, pins, taken, ends);
        // A moving map gets little time for making names into pictures, so that it keeps moving smoothly.
        long making = viewport == heading ? MAKING_NANOS : HURRIED_MAKING_NANOS;
        // Names not ready in time for this frame are brought in by another frame.
        if (labels != null && labels.paint(g, viewport, taken, making)) {
            namesWaiting.run();
        }
        drawTags(g, tags, tagOpacity());
        drawTags(g, ends, 1);
        if (position == null) {
            return;
        }
        MapViewport.Pixel point = viewport.screenPoint(position.getLatitude(), position.getLongitude());
        int x = (int) Math.round(point.x);
        int y = (int) Math.round(point.y);
        // The ring swells and fades every couple of seconds; with motion reduced it stays put.
        double beat = pulse.isRunning() ? System.nanoTime() / 1e9 % PULSE_SECONDS / PULSE_SECONDS : 0.35;
        double radius = 12 + 26 * beat;
        g.setColor(new Color(36, 107, 213, (int) Math.round(110 * (1 - beat))));
        g.fill(new Ellipse2D.Double(x - radius, y - radius, 2 * radius, 2 * radius));
        g.setColor(new Color(0, 0, 0, 36));
        g.fillOval(x - 12, y - 11, 24, 24);
        g.setColor(Color.WHITE);
        g.fillOval(x - 11, y - 11, 22, 22);
        g.setColor(DEVICE);
        g.fillOval(x - 8, y - 8, 16, 16);
    }

    /** The transit lines, each in its own colour with a surround that lifts it off the streets. */
    private void drawTracks(Graphics2D g) {
        if (!transit || tracks.isEmpty()) {
            return;
        }
        java.util.Map<String, Path2D.Double> lines = new java.util.LinkedHashMap<>();
        for (TransitLine track : tracks) {
            MapViewport.Pixel from = viewport.screenPoint(track.fromLatitude, track.fromLongitude);
            MapViewport.Pixel to = viewport.screenPoint(track.toLatitude, track.toLongitude);
            Path2D.Double path = lines.computeIfAbsent(track.line, name -> new Path2D.Double());
            path.moveTo(from.x, from.y);
            path.lineTo(to.x, to.y);
        }
        Graphics2D pen = (Graphics2D) g.create();
        try {
            pen.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
            float wide = (float) Math.max(2.5, Math.min(5, viewport.getZoom() - 9));
            pen.setColor(Ui.dark() ? new Color(20, 22, 26, 200) : new Color(255, 255, 255, 220));
            pen.setStroke(new BasicStroke(wide + 3, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            for (Path2D.Double path : lines.values()) {
                pen.draw(path);
            }
            pen.setStroke(new BasicStroke(wide, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            for (java.util.Map.Entry<String, Path2D.Double> line : lines.entrySet()) {
                pen.setColor(lineColour(line.getKey()));
                pen.draw(line.getValue());
            }
        } finally {
            pen.dispose();
        }
    }

    /** The line of the journey. It goes under the station dots, so the stations along it stay visible. */
    private void drawTrail(Graphics2D g) {
        if (trail.size() < 2) {
            return;
        }
        Path2D.Double line = new Path2D.Double();
        for (int index = 0; index < trail.size(); index++) {
            MapViewport.Pixel point = viewport.screenPoint(trail.get(index).getLatitude(),
                    trail.get(index).getLongitude());
            if (index == 0) {
                line.moveTo(point.x, point.y);
            } else {
                line.lineTo(point.x, point.y);
            }
        }
        Graphics2D pen = (Graphics2D) g.create();
        try {
            pen.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
            Color[] colours = {TRAIL_SURROUND, TRAIL_EDGE, TRAIL};
            float[] widths = {10.5f, 7.5f, 5f};
            for (int pass = 0; pass < colours.length; pass++) {
                pen.setColor(colours[pass]);
                pen.setStroke(new BasicStroke(widths[pass], BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                pen.draw(line);
            }
        } finally {
            pen.dispose();
        }
    }

    /** Marks where the journey starts, where it stops on the way, and, most boldly, where it ends. */
    private void drawTrailStops(Graphics2D g) {
        if (trail.size() < 2) {
            return;
        }
        for (int index = 0; index < trail.size(); index++) {
            PlanRouteState.Point stop = trail.get(index);
            boolean first = index == 0;
            boolean last = index == trail.size() - 1;
            if (stop.getName().isEmpty() && !first && !last) {
                continue;
            }
            MapViewport.Pixel point = viewport.screenPoint(stop.getLatitude(), stop.getLongitude());
            if (last) {
                disc(g, point, 10.5, Color.WHITE);
                disc(g, point, 8, TRAIL);
                disc(g, point, 3, Color.WHITE);
            } else {
                double size = first ? 7 : Math.max(2.5, Math.min(4, viewport.getZoom() - 9.5));
                disc(g, point, size + (first ? 3 : 1.8), TRAIL_EDGE);
                disc(g, point, size, Color.WHITE);
            }
        }
    }

    private static void disc(Graphics2D g, MapViewport.Pixel center, double radius, Color color) {
        g.setColor(color);
        g.fill(new Ellipse2D.Double(center.x - radius, center.y - radius, 2 * radius, 2 * radius));
    }

    /**
     * Finds room for the names of the journey's two ends. They are placed before any other name and are shown
     * at every zoom, since they are what the passenger asked about.
     */
    private List<Tag> placeEnds(Graphics2D g, List<Rectangle> taken) {
        List<Tag> tags = new ArrayList<>();
        // The station that was picked comes first, then the journey's destination and its start.
        List<PlanRouteState.Point> marked = new ArrayList<>();
        if (chosen != null) {
            marked.add(chosen);
        }
        if (trail.size() >= 2) {
            marked.add(trail.get(trail.size() - 1));
            marked.add(trail.get(0));
        }
        FontMetrics metrics = g.getFontMetrics(LABEL_FONT);
        int height = metrics.getAscent() + metrics.getDescent() + 2 * LABEL_PADDING_Y;
        Rectangle bounds = new Rectangle(0, 0, getWidth(), getHeight());
        for (PlanRouteState.Point end : marked) {
            if (end.getName().isEmpty()) {
                continue;
            }
            if (tags.stream().anyMatch(tag -> tag.pin.name.equals(end.getName()))) {
                continue;
            }
            MapViewport.Pixel point = viewport.screenPoint(end.getLatitude(), end.getLongitude());
            Pin pin = new Pin(end.getName(), (int) Math.round(point.x), (int) Math.round(point.y));
            taken.add(new Rectangle(pin.x - 12, pin.y - 12, 24, 24));
            int width = metrics.stringWidth(pin.name) + 2 * LABEL_PADDING_X;
            for (int[] direction : LABEL_DIRECTIONS) {
                int endX = pin.x + direction[0] * (LEADER_X + 4);
                int endY = pin.y + direction[1] * (LEADER_Y + 4);
                Rectangle label = new Rectangle(direction[0] > 0 ? endX : endX - width, endY - height / 2, width,
                        height);
                if (!bounds.contains(label) || taken.stream().anyMatch(label::intersects)) {
                    continue;
                }
                taken.add(label);
                tags.add(new Tag(pin, label, direction, endX, endY, end == chosen ? chosenTone : TRAIL_EDGE, 9));
                break;
            }
        }
        return tags;
    }

    private void drawAncestor(Graphics2D g, Tile tile) {
        for (int levels = 1; levels <= Math.min(tile.zoom, ANCESTOR_LEVELS); levels++) {
            int parentX = tile.x >> levels;
            int parentY = tile.y >> levels;
            BufferedImage image = tiles.get(tile.zoom - levels, parentX, parentY);
            if (image == null) {
                continue;
            }
            // Tile pictures are larger than a tile's 256 points on a dense display.
            double span = image.getWidth() / (double) (1 << levels);
            int sourceX = (int) Math.round((tile.x - (parentX << levels)) * span);
            int sourceY = (int) Math.round((tile.y - (parentY << levels)) * span);
            g.drawImage(image, tile.left, tile.top, tile.right, tile.bottom, sourceX, sourceY,
                    (int) Math.round(sourceX + span), (int) Math.round(sourceY + span), null);
            return;
        }
    }

    private void drawDescendants(Graphics2D g, int zoom, int x, int y, int left, int top, int right, int bottom,
                                 int depth) {
        if (zoom >= MAX_ZOOM) {
            return;
        }
        int middleX = (left + right) / 2;
        int middleY = (top + bottom) / 2;
        for (int row = 0; row < 2; row++) {
            for (int column = 0; column < 2; column++) {
                int childLeft = column == 0 ? left : middleX;
                int childRight = column == 0 ? middleX : right;
                int childTop = row == 0 ? top : middleY;
                int childBottom = row == 0 ? middleY : bottom;
                BufferedImage image = tiles.get(zoom + 1, 2 * x + column, 2 * y + row);
                if (image != null) {
                    g.drawImage(image, childLeft, childTop, childRight - childLeft, childBottom - childTop, null);
                } else if (depth > 1) {
                    drawDescendants(g, zoom + 1, 2 * x + column, 2 * y + row,
                            childLeft, childTop, childRight, childBottom, depth - 1);
                }
            }
        }
    }

    /** How far the station names have faded in at the current zoom. */
    private double tagOpacity() {
        return Math.max(0, Math.min(1, (viewport.getZoom() - LABEL_ZOOM_START) / (LABEL_ZOOM_FULL - LABEL_ZOOM_START)));
    }

    /**
     * Finds room for each station's name beside its dot. Stations nearest the center are placed first, and a
     * name is left out rather than laid over another name or station. The room each name takes is added to
     * {@code taken}, so that the map's own names keep clear of it.
     */
    private List<Tag> placeTags(Graphics2D g, List<Pin> pins, List<Rectangle> taken, List<Tag> ends) {
        List<Tag> tags = new ArrayList<>();
        if (tagOpacity() == 0 || pins.isEmpty()) {
            return tags;
        }
        FontMetrics metrics = g.getFontMetrics(LABEL_FONT);
        int height = metrics.getAscent() + metrics.getDescent() + 2 * LABEL_PADDING_Y;
        Rectangle bounds = new Rectangle(0, 0, getWidth(), getHeight());
        double centerX = getWidth() / 2.0;
        double centerY = getHeight() / 2.0;
        List<Pin> ordered = new ArrayList<>(pins);
        ordered.sort(Comparator.comparingDouble(pin -> Math.hypot(pin.x - centerX, pin.y - centerY)));
        for (Pin pin : ordered) {
            // A station that is an end of the journey already has its name up.
            if (ends.stream().anyMatch(end -> Math.abs(end.pin.x - pin.x) < 4 && Math.abs(end.pin.y - pin.y) < 4)) {
                continue;
            }
            int width = metrics.stringWidth(pin.name) + 2 * LABEL_PADDING_X;
            for (int[] direction : LABEL_DIRECTIONS) {
                int endX = pin.x + direction[0] * LEADER_X;
                int endY = pin.y + direction[1] * LEADER_Y;
                Rectangle label = new Rectangle(direction[0] > 0 ? endX : endX - width, endY - height / 2,
                        width, height);
                if (!bounds.contains(label) || taken.stream().anyMatch(label::intersects)) {
                    continue;
                }
                taken.add(label);
                tags.add(new Tag(pin, label, direction, endX, endY, Ui.STATION, 6));
                break;
            }
        }
        return tags;
    }

    /** Draws each placed station name in a pill joined to its dot by a short leader line. */
    private void drawTags(Graphics2D graphics, List<Tag> tags, double opacity) {
        if (tags.isEmpty()) {
            return;
        }
        Graphics2D g = (Graphics2D) graphics.create();
        try {
            g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, (float) opacity));
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
            g.setFont(LABEL_FONT);
            FontMetrics metrics = g.getFontMetrics();
            for (Tag tag : tags) {
                Rectangle label = tag.box;
                int height = label.height;
                g.setStroke(new BasicStroke(2, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g.setColor(tag.lead);
                g.drawLine(tag.pin.x + tag.direction[0] * tag.clear, tag.pin.y + tag.direction[1] * tag.clear,
                        tag.endX, tag.endY);
                g.setColor(new Color(0, 0, 0, 30));
                g.fillRoundRect(label.x - 1, label.y, label.width + 2, label.height + 2, height + 2, height + 2);
                g.setColor(Ui.dark() ? TAG_DARK : Color.WHITE);
                g.fillRoundRect(label.x, label.y, label.width, label.height, height, height);
                g.setStroke(new BasicStroke(1f));
                g.setColor(new Color(0, 0, 0, 46));
                g.drawRoundRect(label.x, label.y, label.width, label.height, height, height);
                g.setColor(Ui.INK);
                g.drawString(tag.pin.name, label.x + LABEL_PADDING_X, label.y + LABEL_PADDING_Y + metrics.getAscent());
            }
        } finally {
            g.dispose();
        }
    }

    private static void drawDot(Graphics2D g, int x, int y, double radius) {
        double ring = radius + Math.min(2, radius * 0.4);
        g.setColor(Color.WHITE);
        g.fill(new Ellipse2D.Double(x - ring, y - ring, 2 * ring, 2 * ring));
        g.setColor(Ui.STATION);
        g.fill(new Ellipse2D.Double(x - radius, y - radius, 2 * radius, 2 * radius));
    }

    /**
     * Tiles covering the viewport, at the zoom level nearest the current (possibly fractional) zoom. A turned
     * view reaches further over the map than an upright one, so it needs the tiles under its corners too.
     * Each tile is placed where it lies before the map is turned.
     */
    private static List<Tile> visibleTiles(MapViewport view) {
        int zoom = (int) Math.round(view.getZoom());
        int count = 1 << zoom;
        double size = TILE_SIZE * Math.pow(2, view.getZoom() - zoom);
        double left = view.getLeft();
        double top = view.getTop();
        int firstX = (int) Math.floor(view.getReachLeft() / size);
        int lastX = (int) Math.ceil((view.getReachLeft() + view.getReachWidth()) / size) - 1;
        int firstY = Math.max(0, (int) Math.floor(view.getReachTop() / size));
        int lastY = Math.min(count - 1, (int) Math.ceil((view.getReachTop() + view.getReachHeight()) / size) - 1);
        List<Tile> result = new ArrayList<>();
        for (int y = firstY; y <= lastY; y++) {
            for (int x = firstX; x <= lastX; x++) {
                result.add(new Tile(zoom, Math.floorMod(x, count), y,
                        (int) Math.round(x * size - left), (int) Math.round(y * size - top),
                        (int) Math.round((x + 1) * size - left), (int) Math.round((y + 1) * size - top)));
            }
        }
        return result;
    }

    private static final class Pin {
        final String name;
        final int x;
        final int y;

        Pin(String name, int x, int y) {
            this.name = name;
            this.x = x;
            this.y = y;
        }
    }

    /** A station's name with the room found for it. */
    private static final class Tag {
        final Pin pin;
        final Rectangle box;
        final int[] direction;
        final int endX;
        final int endY;
        /** The colour of the line joining the name to its marker, and how far from the marker it starts. */
        final Color lead;
        final int clear;

        Tag(Pin pin, Rectangle box, int[] direction, int endX, int endY, Color lead, int clear) {
            this.pin = pin;
            this.box = box;
            this.direction = direction;
            this.endX = endX;
            this.endY = endY;
            this.lead = lead;
            this.clear = clear;
        }
    }

    private static final class Tile {
        final int zoom;
        final int x;
        final int y;
        final int left;
        final int top;
        final int right;
        final int bottom;

        Tile(int zoom, int x, int y, int left, int top, int right, int bottom) {
            this.zoom = zoom;
            this.x = x;
            this.y = y;
            this.left = left;
            this.top = top;
            this.right = right;
            this.bottom = bottom;
        }

        double distanceSquared(double centerX, double centerY) {
            double dx = (left + right) / 2.0 - centerX;
            double dy = (top + bottom) / 2.0 - centerY;
            return dx * dx + dy * dy;
        }
    }
}
