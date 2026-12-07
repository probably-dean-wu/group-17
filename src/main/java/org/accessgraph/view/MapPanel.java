package org.accessgraph.view;

import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.Insets;
import java.awt.LayoutManager;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.net.URI;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;
import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import org.accessgraph.interface_adapter.BrowserGateway;
import org.accessgraph.interface_adapter.LocationController;
import org.accessgraph.interface_adapter.find_station.FindStationState;
import org.accessgraph.interface_adapter.plan_route.PlanRouteState;
import org.accessgraph.interface_adapter.plan_route.PlanRouteViewModel;
import org.accessgraph.use_case.station_map.LocationGateway;
import org.accessgraph.use_case.station_map.MapSession;
import org.accessgraph.use_case.station_map.MapViewport;

/**
 * The map fills the whole window. Its controls are separate pieces of glass floating above it, and the
 * journey panel, when there is one, floats along the leading edge with the map continuing underneath.
 */
final class MapPanel extends JPanel implements Glass.Backdrop {
    /**
     * How firmly the map is drawn toward its zoom target, as the natural frequency of a spring with just
     * enough damping never to overshoot. Higher is quicker; at this value a zoom settles in about 0.3 seconds.
     */
    private static final double SPRING = 18;
    /** Frames of a glide follow one another directly, but never closer together than this. */
    private static final int FRAME_MILLIS = 6;
    /** How far ahead of the map its zoom target may run, which sets the top speed of a fast spin of the wheel. */
    private static final double MAX_LEAD = 1.5;
    /** How long the map takes to travel to a new view, such as one that frames a journey. */
    private static final double FLIGHT_MILLIS = 650;
    /** A journey is never framed closer than this, however short it is. */
    private static final double CLOSEST_FRAMING = 16;
    /** The gap between the window's edge and the controls floating over the map, and between those controls. */
    private static final int EDGE = 12;
    private static final int GAP = 8;
    private final MapSession session;
    private final BrowserGateway browser;
    private final Clock clock;
    private final LocationController location;
    private final URI locationSettingsPage;
    private final MapTiles source;
    /** Draws the map from raw data; null when the map is made of ready-made tile pictures instead. */
    private final DrawnTiles drawn;
    private final TileLoader tiles;
    private final MapCanvas canvas;
    private final GlassButton zoomIn = new GlassButton("+", GlassButton.Kind.BARE);
    private final GlassButton zoomOut = new GlassButton("−", GlassButton.Kind.BARE);
    private final GlassButton locate = new GlassButton("My location", GlassButton.Kind.BARE).symbol(Glyphs.arrow());
    private final GlassButton modes = new GlassButton("Map mode", GlassButton.Kind.BARE).symbol(Glyphs.map());
    /** The map-mode and location buttons share one capsule of glass at the edge of the map. */
    private final GlassSurface tools = new GlassSurface(null, 21, 10, 0.74f, 0.52f);
    private final Compass compass = new Compass(this::turnBy, this::faceNorth);
    private final MapModeMenu modeMenu = new MapModeMenu(this::showMapMode, this::chooseAppearance);
    /** Told when the passenger chooses an appearance in the map-mode menu. */
    private IntConsumer appearanceChoice = choice -> { };
    private final GlassButton stopSharing = new GlassButton("Stop sharing", GlassButton.Kind.GLASS);
    /** Offered when the system's settings keep the position from applications; opens those settings. */
    private final GlassButton locationSettings = new GlassButton("Location settings", GlassButton.Kind.GLASS);
    private final GlassButton exit = new GlassButton("Sign out", GlassButton.Kind.GLASS);
    private final GlassButton retry = new GlassButton("Retry map", GlassButton.Kind.PLAIN).height(22).padding(2);
    private final GlassButton attribution = new GlassButton("", GlassButton.Kind.GLASS).height(24);
    private final GlassSurface zoomGroup = new GlassSurface(null, 21, 10, 0.74f, 0.52f);
    /** Shows how far things are on the map, while the zoom is changing and for a moment after. */
    private final ScaleBar scale = new ScaleBar();
    private final GlassSurface statusPill = new GlassSurface(new StatusLine(), 17, 10, 0.78f, 0.58f);
    private final JLabel status = Ui.label("Location off", 12, false);
    private final JLabel mapStatus = Ui.label("", 12, false);
    private final Timer expiry = new Timer(1000, event -> expireLocation());
    private final Timer nextFrame = new Timer(FRAME_MILLIS, event -> glideFrame());
    /** The map says it is loading only once loading has gone on this long; most tiles arrive sooner. */
    private final Timer slowLoad = new Timer(600, event -> showSlowLoad());
    private JComponent sidebar;
    /** What the journey panel shrinks to when it is put away; null if there is no panel that can be. */
    private SideRail rail;
    private GlassButton railSearch;
    private boolean collapsed;
    private StationSearch search;
    /** The zoom level the map is gliding toward. Scrolling moves this target and the map follows it. */
    private double zoomTarget;
    private double zoomSpeed;
    private boolean gliding;
    private boolean framePending;
    private boolean tilePending;
    private long lastFrame;
    private double shownZoom;
    /** A flight carries the map from one view to another, moving and zooming together. */
    private MapViewport flightFrom;
    private MapViewport flightTo;
    private long flightStart;
    private boolean flying;
    private boolean flightPending;
    /** Where the open map begins, to the right of the journey panel. */
    private int clearLeft = EDGE;
    private double anchorX = 0.5;
    private double anchorY = 0.5;
    private boolean active;

    MapPanel(MapSession session, MapTiles source, LocationGateway locations, BrowserGateway browser,
             Clock clock, Runnable signOut) {
        super(null);
        this.session = session;
        this.source = source;
        this.browser = browser;
        this.clock = clock;
        if (source.data != null) {
            drawn = new DrawnTiles(source.data, DrawnTiles.pixelsForDisplay());
            // Drawing is the slow part, not downloading, so it is spread over the processor's cores.
            int workers = Math.max(2, Math.min(4, Runtime.getRuntime().availableProcessors() - 1));
            tiles = new TileLoader(drawn, workers, drawn.capacity(), SwingUtilities::invokeLater, this::tilesChanged);
        } else {
            drawn = null;
            tiles = new TileLoader(source.images, SwingUtilities::invokeLater, this::tilesChanged);
        }
        canvas = new MapCanvas(tiles, new MapCanvas.Gestures() {
            @Override public void zoom(double steps, double xFraction, double yFraction) {
                flying = false;
                double current = session.getViewport().getZoom();
                double from = gliding ? zoomTarget : current;
                glideTo(Math.max(current - MAX_LEAD, Math.min(current + MAX_LEAD, from + steps)), xFraction,
                        yFraction);
            }

            @Override public void zoomStep(int direction) {
                step(direction);
            }

            @Override public void pan(double xFraction, double yFraction) {
                flying = false;
                MapViewport viewport = session.getViewport();
                session.pan(xFraction * viewport.getWidth(), yFraction * viewport.getHeight());
                present(true);
            }

            @Override public void turn(double degrees) {
                turnBy(degrees);
            }
        });
        canvas.setStations(session.getStations());
        if (drawn != null) {
            drawn.setStyle(Ui.dark() ? MapStyle.DARK : MapStyle.LIGHT);
            drawn.onNames(SwingUtilities::invokeLater, this::tilesChanged);
            canvas.setLabels(new MapLabels(drawn), this::tilesChanged);
            canvas.setGround(drawn.style().land);
        }
        location = new LocationController(session, locations, clock, SwingUtilities::invokeLater,
                this::located, this::showLocationStatus);
        locationSettingsPage = locations.settings();

        nextFrame.setRepeats(false);
        slowLoad.setRepeats(false);
        canvas.addComponentListener(new ComponentAdapter() {
            @Override public void componentResized(ComponentEvent event) {
                resizeViewport();
            }
        });
        addControls(signOut);
        add(canvas);
    }

    /** Controls are added before the map, so they are painted over it. */
    private void addControls(Runnable signOut) {
        locate.addActionListener(event -> location.locate());
        stopSharing.addActionListener(event -> location.stop());
        stopSharing.setVisible(false);
        locationSettings.setToolTipText("Open the system settings where location is turned on for apps");
        locationSettings.addActionListener(event -> {
            try {
                browser.open(locationSettingsPage);
            } catch (IOException exception) {
                status.setText("Could not open the system's location settings.");
            }
        });
        locationSettings.setVisible(false);
        add(locationSettings);
        exit.addActionListener(event -> signOut.run());
        add(stopSharing);
        add(exit);

        modeMenu.setVisible(false);
        add(modeMenu);
        modes.addActionListener(event -> showModeMenu(!modeMenu.isVisible()));
        tools.setLayout(new BoxLayout(tools, BoxLayout.Y_AXIS));
        tools.add(modes);
        tools.add(locate);
        add(tools);
        add(compass);
        // A press on the map puts the menu away, as a press outside a menu does.
        canvas.addMouseListener(new MouseAdapter() {
            @Override public void mousePressed(MouseEvent event) {
                showModeMenu(false);
            }
        });

        zoomIn.getAccessibleContext().setAccessibleName("Zoom in");
        zoomIn.setToolTipText("Zoom in");
        zoomIn.addActionListener(event -> step(1));
        zoomOut.getAccessibleContext().setAccessibleName("Zoom out");
        zoomOut.setToolTipText("Zoom out");
        zoomOut.addActionListener(event -> step(-1));
        zoomGroup.setLayout(new BoxLayout(zoomGroup, BoxLayout.Y_AXIS));
        zoomGroup.add(zoomIn);
        zoomGroup.add(zoomOut);
        add(zoomGroup);

        status.getAccessibleContext().setAccessibleName("Location status");
        status.setIcon(Ui.dot(Ui.OFF));
        status.setIconTextGap(6);
        mapStatus.setForeground(Ui.MUTED);
        retry.setFont(Ui.font(12, false));
        retry.setVisible(false);
        retry.setToolTipText("Some map tiles could not load. Try again.");
        retry.addActionListener(event -> {
            if (drawn != null) {
                drawn.retryNames();
            }
            canvas.reloadTiles();
            updateMapStatus();
        });
        statusPill.setBorder(BorderFactory.createEmptyBorder(19, 28, 19, 28));
        statusPill.add(status);
        statusPill.add(mapStatus);
        statusPill.add(retry);
        if (!session.getStations().isEmpty()) {
            JLabel legend = Ui.label("Accessible TTC stations", 12, false);
            legend.setIcon(Ui.dot(Ui.STATION));
            legend.setIconTextGap(6);
            statusPill.add(legend);
        }
        mapStatus.setVisible(false);
        add(statusPill);
        add(scale);

        attribution.setText(source.credit);
        attribution.setFont(Ui.font(11, false));
        attribution.setToolTipText("Open the map data licence");
        attribution.addActionListener(event -> {
            try {
                browser.open(source.creditLink);
            } catch (IOException exception) {
                showMapStatus("Could not open the map licence.");
            }
        });
        add(attribution);
    }

    /** Draws the journeys this view model holds over the map, and moves the map to show each new one whole. */
    void followRoutes(PlanRouteViewModel routes) {
        routes.addPropertyChangeListener(event -> showTrail(routes.getState().getPath()));
    }

    private void showTrail(List<PlanRouteState.Point> path) {
        canvas.setTrail(path);
        if (!active || path.size() < 2) {
            return;
        }
        double south = 90;
        double north = -90;
        double west = 180;
        double east = -180;
        for (PlanRouteState.Point point : path) {
            south = Math.min(south, point.getLatitude());
            north = Math.max(north, point.getLatitude());
            west = Math.min(west, point.getLongitude());
            east = Math.max(east, point.getLongitude());
        }
        // The journey is framed in the open part of the map, clear of the panel and the controls.
        flyTo(session.getViewport().framing(south, west, north, east, clearLeft + 56, 104, 96, 112,
                CLOSEST_FRAMING));
    }

    /** Opens or closes the sheet beside the map-mode button. */
    private void showModeMenu(boolean open) {
        if (open == modeMenu.isVisible()) {
            return;
        }
        modeMenu.setVisible(open);
        if (open) {
            modeMenu.enter(0, 14, 0);
        }
        revalidate();
        doLayout();
        repaint();
    }

    /** Shows the ordinary map, or the transit lines drawn over it. */
    private void showMapMode(int mode) {
        canvas.setTransit(mode == MapModeMenu.TRANSIT);
        refresh();
    }

    private void chooseAppearance(int choice) {
        appearanceChoice.accept(choice);
    }

    /** Has {@code choice} told which appearance is picked in the map-mode menu: automatic, light or dark. */
    void onAppearanceChoice(IntConsumer choice) {
        appearanceChoice = choice;
    }

    /** The transit lines, station to station, which the transit map mode draws. */
    void setTransitLines(List<TransitLine> lines) {
        canvas.setTracks(lines);
    }

    /** Turns the map about the middle of the view, clockwise by this many degrees. */
    private void turnBy(double degrees) {
        if (!active) {
            return;
        }
        stopGlide();
        session.turn(session.getViewport().getBearing() + degrees);
        present(true);
    }

    /** Glides the map round until north is at the top again. */
    private void faceNorth() {
        if (active && session.getViewport().getBearing() != 0) {
            flyTo(session.getViewport().turned(0));
        }
    }

    /** Carries the map to another view. Any zoom in progress gives way, and a gesture ends the flight. */
    private void flyTo(MapViewport target) {
        stopGlide();
        if (!Anim.enabled()) {
            session.show(target);
            refresh();
            return;
        }
        flightFrom = session.getViewport();
        flightTo = target;
        flightStart = System.nanoTime();
        flying = true;
        if (!flightPending) {
            flightPending = true;
            SwingUtilities.invokeLater(this::flyFrame);
        }
    }

    private void flyFrame() {
        flightPending = false;
        if (!flying || !active) {
            return;
        }
        long now = System.nanoTime();
        double progress = Math.min(1, (now - flightStart) / (FLIGHT_MILLIS * 1e6));
        flying = progress < 1;
        session.show(flightFrom.toward(flightTo, Anim.SMOOTH.at(progress)));
        present(true);
        if (flying) {
            flightPending = true;
            SwingUtilities.invokeLater(this::flyFrame);
        }
    }

    /**
     * Floats the station search over the map. A station picked in it, or clicked on the map, is marked on the
     * map, and the map travels to it.
     */
    void setSearch(StationSearch stationSearch) {
        search = stationSearch;
        if (railSearch != null) {
            railSearch.setVisible(true);
        }
        add(stationSearch, 0);
        canvas.onPick(station -> stationSearch.choose(station.getId()));
        stationSearch.viewModel().addPropertyChangeListener(
                event -> showChosen(stationSearch.viewModel().getState().getCard()));
    }

    private void showChosen(FindStationState.Card card) {
        if (card == null) {
            canvas.clearChosen();
            return;
        }
        canvas.setChosen(card.getName(), card.getLatitude(), card.getLongitude(),
                StationSearch.tone(card.getStanding()));
        if (!active) {
            return;
        }
        // The station is brought to the lower middle of the open map, below the card that describes it.
        MapViewport view = session.getViewport();
        flyTo(view.framing(card.getLatitude(), card.getLongitude(), card.getLatitude(), card.getLongitude(),
                clearLeft, (int) (view.getHeight() * 0.45), EDGE, EDGE + 60, Math.max(15.5, view.getZoom())));
    }

    /** The appearance changed between light and dark: the map is drawn again in the matching colours. */
    void appearanceChanged() {
        if (drawn != null) {
            drawn.setStyle(Ui.dark() ? MapStyle.DARK : MapStyle.LIGHT);
            tiles.reset();
            canvas.setGround(drawn.style().land);
        }
        refresh();
        repaint();
    }

    /** Floats {@code panel} along the leading edge of the map. */
    void setSidebar(JComponent panel) {
        sidebar = panel;
        add(panel, 0);
        if (!(panel instanceof JourneyTabs)) {
            return;
        }
        // The panel can be put away into a strip of symbols, one for each of its sections, and brought back.
        final JourneyTabs tabs = (JourneyTabs) panel;
        rail = new SideRail();
        rail.add("Expand", Glyphs.sidebar(), () -> setCollapsed(false));
        rail.addSeparator();
        railSearch = rail.add("Search stations", Glyphs.magnifier(), () -> {
            if (search != null) {
                search.focusField();
            }
        });
        railSearch.setVisible(search != null);
        for (int index = 0; index < tabs.getTabCount(); index++) {
            int section = index;
            String title = tabs.getTitleAt(index);
            rail.add(title, Glyphs.forSection(title), () -> {
                tabs.setSelectedIndex(section);
                setCollapsed(false);
            });
        }
        rail.setVisible(false);
        add(rail, 0);
        tabs.onCollapse(() -> setCollapsed(true));
    }

    /** Puts the journey panel away into its strip of symbols, or brings it back. The map gains the room. */
    void setCollapsed(boolean collapse) {
        if (rail == null || collapse == collapsed) {
            return;
        }
        collapsed = collapse;
        sidebar.setVisible(!collapse);
        rail.setVisible(collapse);
        if (collapse) {
            rail.enter(0, -24, 0);
            rail.getComponent(0).requestFocusInWindow();
        } else {
            ((JourneyTabs) sidebar).enter(0, -36, 0);
            ((JourneyTabs) sidebar).focusFold();
        }
        revalidate();
        doLayout();
        repaint();
        refresh();
    }

    boolean isCollapsed() {
        return collapsed;
    }

    /** The map as seen through glass: a blurred copy, lined up behind whichever control asks for it. */
    @Override public boolean paintBehind(Graphics2D g, JComponent over) {
        BufferedImage frosted = canvas.frosted();
        if (frosted == null) {
            return false;
        }
        Point origin = SwingUtilities.convertPoint(canvas, 0, 0, over);
        g.drawImage(frosted, origin.x, origin.y, canvas.getWidth(), canvas.getHeight(), null);
        return true;
    }

    /** Controls overlap the map, so a change to the map must repaint whatever floats above it too. */
    @Override public boolean isOptimizedDrawingEnabled() {
        return false;
    }

    @Override public void doLayout() {
        int width = getWidth();
        int height = getHeight();
        canvas.setBounds(0, 0, width, height);
        int left = EDGE;
        if (collapsed) {
            Dimension strip = box(rail);
            place(rail, EDGE, EDGE, strip.width, Math.min(strip.height, Math.max(0, height - 2 * EDGE)));
            left += strip.width + EDGE;
        } else if (sidebar != null) {
            int wide = Math.max(0, Math.min(JourneyTabs.GLASS_WIDTH, width - 2 * EDGE));
            place(sidebar, EDGE, EDGE, wide, height - 2 * EDGE);
            left += wide + EDGE;
        }
        clearLeft = left;

        int x = width - EDGE;
        for (GlassButton button : new GlassButton[]{exit, stopSharing, locationSettings}) {
            if (!button.isVisible()) {
                continue;
            }
            Dimension size = box(button);
            x -= size.width;
            place(button, x, EDGE, size.width, size.height);
            x -= GAP;
        }

        if (search != null) {
            // The search sits beside the buttons when the window is wide enough, and under them when not.
            int wide = Math.max(0, Math.min(StationSearch.WIDTH, width - left - EDGE));
            int top = left + wide <= x ? EDGE : EDGE + box(exit).height + GAP;
            int pad = Glass.bleed(search);
            search.setSize(wide + 2 * pad, search.getHeight());
            int tall = Math.min(search.getPreferredSize().height - 2 * pad, Math.max(0, height - top - EDGE));
            place(search, left, top, wide, tall);
            search.doLayout();
        }

        // Down the edge under those buttons: map mode and location in one capsule, then the compass.
        Dimension capsule = box(tools);
        int toolsTop = EDGE + box(exit).height + GAP;
        place(tools, width - EDGE - capsule.width, toolsTop, capsule.width, capsule.height);
        Dimension dial = box(compass);
        place(compass, width - EDGE - (capsule.width + dial.width) / 2, toolsTop + capsule.height + GAP, dial.width,
                dial.height);
        if (modeMenu.isVisible()) {
            Dimension menu = box(modeMenu);
            place(modeMenu, Math.max(EDGE, width - EDGE - capsule.width - GAP - menu.width), toolsTop, menu.width,
                    menu.height);
        }

        Dimension credit = box(attribution);
        place(attribution, width - EDGE - credit.width, height - EDGE - credit.height, credit.width, credit.height);
        Dimension zoom = box(zoomGroup);
        place(zoomGroup, width - EDGE - zoom.width, height - EDGE - credit.height - GAP - zoom.height, zoom.width,
                zoom.height);

        // The status sits at the bottom of the open map; if the credit leaves no room beside it, it moves up.
        Dimension pill = box(statusPill);
        boolean beside = left + pill.width + GAP <= width - EDGE - credit.width;
        int room = width - left - EDGE - (beside ? 0 : zoom.width + GAP);
        place(statusPill, left, height - EDGE - pill.height - (beside ? 0 : credit.height + GAP),
                Math.max(0, Math.min(pill.width, room)), pill.height);

        // The scale sits just above the status, at the edge of the open map.
        Dimension bar = scale.getPreferredSize();
        scale.setBounds(left, statusPill.getY() + Glass.bleed(statusPill) - GAP - bar.height, bar.width, bar.height);

        // Names on the map keep out from under whatever floats above it.
        List<Rectangle> covered = new ArrayList<>();
        for (JComponent control : new JComponent[]{sidebar, rail, tools, compass, modeMenu, stopSharing,
                locationSettings, exit, zoomGroup, statusPill, attribution}) {
            if (control == null || !control.isVisible()) {
                continue;
            }
            int pad = Glass.bleed(control);
            covered.add(new Rectangle(control.getX() + pad, control.getY() + pad, control.getWidth() - 2 * pad,
                    control.getHeight() - 2 * pad));
        }
        if (search != null) {
            covered.addAll(search.covering());
        }
        canvas.setCovered(covered);
    }

    /** A control's visible size, without the room it keeps around itself for its shadow. */
    private static Dimension box(JComponent control) {
        Dimension size = control.getPreferredSize();
        int pad = Glass.bleed(control);
        return new Dimension(size.width - 2 * pad, size.height - 2 * pad);
    }

    /** Puts a control's visible shape at the given place; its bounds extend past it for the shadow. */
    private static void place(JComponent control, int x, int y, int width, int height) {
        int pad = Glass.bleed(control);
        control.setBounds(x - pad, y - pad, width + 2 * pad, height + 2 * pad);
    }

    void activate() {
        active = true;
        session.reset(900, 540);
        resizeViewport();
        refresh();
        expiry.start();
        location.locate();
        arrive();
    }

    /** The panel springs in from the side, then the controls drop into place one after another. */
    private void arrive() {
        if (collapsed) {
            rail.enter(120, -24, 0);
        } else if (sidebar instanceof GlassSurface) {
            ((GlassSurface) sidebar).enter(120, -36, 0);
        }
        tools.enter(350, 0, -18);
        stopSharing.enter(430, 0, -18);
        exit.enter(510, 0, -18);
        statusPill.enter(600, 0, 18);
        zoomGroup.enter(680, 0, 18);
        attribution.enter(680, 0, 18);
    }

    void deactivate() {
        active = false;
        stopGlide();
        if (search != null) {
            search.reset();
        }
        scale.clear();
        slowLoad.stop();
        expiry.stop();
        canvas.clear();
        location.stop();
        showMapStatus("");
        retry.setVisible(false);
    }

    private void expireLocation() {
        location.expire();
    }

    private void resizeViewport() {
        int width = canvas.getWidth();
        int height = canvas.getHeight();
        if (!active || width < 1 || height < 1) {
            return;
        }
        if (session.resize(width, height)) {
            refresh();
        }
    }

    /** Buttons and keys move to the next whole zoom level, around the map's center. */
    private void step(int direction) {
        double base = gliding ? zoomTarget : session.getViewport().getZoom();
        glideTo(direction > 0 ? Math.ceil(base + 0.5 - 1e-9) : Math.floor(base - 0.5 + 1e-9), 0.5, 0.5);
    }

    /**
     * Sends the map gliding to a zoom level, keeping the place at the given fractions of its width and height
     * still. The map stays wherever the glide ends; it is not pulled back to a whole level.
     */
    private void glideTo(double target, double xFraction, double yFraction) {
        if (!active) {
            return;
        }
        zoomTarget = Math.max(0, Math.min(MapViewport.MAX_ZOOM, target));
        anchorX = xFraction;
        anchorY = yFraction;
        if (!gliding) {
            gliding = true;
            zoomSpeed = 0;
            // Start as if a frame had just passed, so the first frame already moves the map.
            lastFrame = System.nanoTime() - 8_000_000L;
        }
        if (!framePending) {
            framePending = true;
            SwingUtilities.invokeLater(this::glideFrame);
        }
    }

    /**
     * One frame of a glide. The zoom level is pulled toward its target like a weight on a damped spring, so it
     * gathers speed smoothly and eases to a stop, and the result is painted straight away. Frames follow one
     * another as fast as they can be painted. Waiting for a timer between them would cap the map at about
     * thirty frames a second on Windows.
     */
    private void glideFrame() {
        framePending = false;
        if (!gliding || !active) {
            return;
        }
        long now = System.nanoTime();
        // A late frame slows the glide for a moment; it must not make the map lurch to catch up.
        double seconds = Math.min(0.03, (now - lastFrame) / 1e9);
        lastFrame = now;
        MapViewport viewport = session.getViewport();
        double level = viewport.getZoom();
        // Small steps keep the spring steady however long the frame took.
        for (double left = seconds; left > 0; left -= 0.004) {
            double step = Math.min(0.004, left);
            zoomSpeed += (SPRING * SPRING * (zoomTarget - level) - 2 * SPRING * zoomSpeed) * step;
            level += zoomSpeed * step;
        }
        boolean arrived = Math.abs(zoomTarget - level) < 0.002 && Math.abs(zoomSpeed) < 0.05;
        if (arrived) {
            level = zoomTarget;
        }
        gliding = !arrived;
        session.zoomTo(level, anchorX * viewport.getWidth(), anchorY * viewport.getHeight());
        present(true);
        if (gliding) {
            framePending = true;
            // A frame that took almost no time (nothing is on screen to paint) must not spin the processor.
            if (System.nanoTime() - now < FRAME_MILLIS * 1_000_000L) {
                nextFrame.restart();
            } else {
                SwingUtilities.invokeLater(this::glideFrame);
            }
        }
    }

    private void stopGlide() {
        flying = false;
        gliding = false;
        zoomSpeed = 0;
        framePending = false;
        nextFrame.stop();
    }

    /** The location changed. If that moved the map to a new zoom level, a glide in progress is dropped. */
    private void located() {
        if (session.getViewport().getZoom() != shownZoom) {
            stopGlide();
        }
        refresh();
    }

    private void showLocationStatus(LocationController.Status locationStatus) {
        switch (locationStatus) {
            case WAITING:
                status.setText("Finding your location…");
                break;
            case SHARING:
                status.setText("Location on");
                break;
            case DENIED:
                status.setText("Location is turned off for apps in system settings.");
                break;
            case UNAVAILABLE:
                status.setText("Waiting for a fresh location.");
                break;
            case ERROR:
                status.setText("Location is not available on this computer.");
                break;
            default: status.setText("Location off");
        }
        locationSettings.setVisible(locationStatus == LocationController.Status.DENIED
                && locationSettingsPage != null);
        // The arrow turns the accent colour while the map is showing where the device is.
        locate.setForeground(locationStatus == LocationController.Status.SHARING ? Ui.ACCENT : Ui.INK);
        // The light turns blue only while a position is being shared; the words always say the same thing.
        status.setIcon(Ui.dot(locationStatus == LocationController.Status.SHARING ? Ui.ACCENT : Ui.OFF));
        stopSharing.setVisible(locationStatus == LocationController.Status.WAITING
                || locationStatus == LocationController.Status.SHARING
                || locationStatus == LocationController.Status.UNAVAILABLE);
        revalidate();
        repaint();
    }

    private void refresh() {
        present(false);
    }

    /**
     * Brings the canvas and the controls up to date with the session. With {@code now}, the whole map is
     * painted before this returns, instead of waiting its turn with other repaints.
     */
    private void present(boolean now) {
        if (!active) {
            return;
        }
        MapViewport viewport = session.getViewport();
        compass.setBearing(viewport.getBearing());
        canvas.setPosition(session.getPosition(clock.instant()));
        // Tiles are fetched for where a glide is heading, not for each level it passes through.
        MapViewport heading = gliding ? viewport.zoomTo(zoomTarget, anchorX * viewport.getWidth(),
                anchorY * viewport.getHeight()) : flying ? flightTo : viewport;
        scale.show(viewport, now);
        if (now) {
            canvas.prepare(viewport, heading);
            // Only the map has changed, so the journey panel reuses the picture it keeps of its contents.
            GlassSurface panel = sidebar instanceof GlassSurface ? (GlassSurface) sidebar : null;
            if (panel != null) {
                panel.holdContents(true);
            }
            try {
                paintImmediately(0, 0, getWidth(), getHeight());
            } finally {
                if (panel != null) {
                    panel.holdContents(false);
                }
            }
        } else {
            canvas.setViewport(viewport, heading);
        }
        shownZoom = viewport.getZoom();
        zoomIn.setEnabled(viewport.canZoomIn());
        zoomOut.setEnabled(viewport.canZoomOut());
        updateMapStatus();
    }

    /** A tile arrived. During a glide the next frame shows it; otherwise one frame is painted for it. */
    private void tilesChanged() {
        if (!active) {
            return;
        }
        updateMapStatus();
        if (gliding || flying || tilePending) {
            return;
        }
        tilePending = true;
        SwingUtilities.invokeLater(() -> {
            tilePending = false;
            present(true);
        });
    }

    private void showSlowLoad() {
        showMapStatus(tiles.isLoading() ? "Loading map…" : "");
    }

    private void updateMapStatus() {
        if (!active) {
            return;
        }
        boolean failed = tiles.hasFailures();
        if (retry.isVisible() != failed) {
            retry.setVisible(failed);
            revalidate();
        }
        if (failed) {
            slowLoad.stop();
            showMapStatus("Some map tiles could not load.");
        } else if (!tiles.isLoading()) {
            slowLoad.stop();
            showMapStatus("");
        } else if (!slowLoad.isRunning() && !"Loading map…".equals(mapStatus.getText())) {
            showMapStatus("");
            slowLoad.start();
        }
    }

    /**
     * Lays the status items out on one line. When the window is too narrow for all of them, the ones at the
     * end, which matter least, are left out instead of being wrapped or cut in half.
     */
    private static final class StatusLine implements LayoutManager {
        private static final int BETWEEN = 12;

        @Override public void addLayoutComponent(String name, Component component) { }

        @Override public void removeLayoutComponent(Component component) { }

        @Override public Dimension minimumLayoutSize(Container pill) {
            return preferredLayoutSize(pill);
        }

        @Override public Dimension preferredLayoutSize(Container pill) {
            Insets insets = pill.getInsets();
            int width = 0;
            int height = 0;
            for (Component item : pill.getComponents()) {
                if (!item.isVisible()) {
                    continue;
                }
                Dimension size = item.getPreferredSize();
                width += size.width + (width == 0 ? 0 : BETWEEN);
                height = Math.max(height, size.height);
            }
            return new Dimension(width + insets.left + insets.right, height + insets.top + insets.bottom);
        }

        @Override public void layoutContainer(Container pill) {
            Insets insets = pill.getInsets();
            int x = insets.left;
            int end = pill.getWidth() - insets.right;
            int tall = pill.getHeight() - insets.top - insets.bottom;
            for (Component item : pill.getComponents()) {
                if (!item.isVisible()) {
                    continue;
                }
                Dimension size = item.getPreferredSize();
                if (x + size.width > end) {
                    item.setBounds(0, 0, 0, 0);
                    x = end + 1;
                    continue;
                }
                item.setBounds(x, insets.top + (tall - size.height) / 2, size.width, size.height);
                x += size.width + BETWEEN;
            }
        }
    }

    private void showMapStatus(String text) {
        if (text.equals(mapStatus.getText())) {
            return;
        }
        mapStatus.setText(text);
        mapStatus.setVisible(!text.isEmpty());
        revalidate();
        repaint();
    }
}
