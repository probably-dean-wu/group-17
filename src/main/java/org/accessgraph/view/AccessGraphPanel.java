package org.accessgraph.view;

import java.awt.CardLayout;
import java.time.Clock;
import java.util.List;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import org.accessgraph.interface_adapter.AppearanceGateway;
import org.accessgraph.interface_adapter.BrowserGateway;
import org.accessgraph.interface_adapter.TileGateway;
import org.accessgraph.interface_adapter.plan_route.PlanRouteViewModel;
import org.accessgraph.use_case.sign_in.SignIn;
import org.accessgraph.use_case.station_map.LocationGateway;
import org.accessgraph.use_case.station_map.MapSession;

/** Navigation for the desktop demo. A valid sign-in opens a new map session. */
public final class AccessGraphPanel extends JPanel implements AutoCloseable {
    private static final String LOGIN = "login";
    private static final String MAP = "map";
    private final CardLayout cards = new CardLayout();
    private final LoginPanel login;
    private final MapPanel map;
    private AppearanceGateway system;
    private int appearance = MapModeMenu.AUTOMATIC;

    public AccessGraphPanel(SignIn signIn, String demoUsername, String demoPassword, MapSession session,
                            TileGateway tiles, LocationGateway locations, BrowserGateway browser, Clock clock) {
        this(signIn, demoUsername, demoPassword, session, tiles, locations, browser, clock, null);
    }

    /** Same as above, with an optional route planner floating over the map after sign-in. */
    public AccessGraphPanel(SignIn signIn, String demoUsername, String demoPassword, MapSession session,
                            TileGateway tiles, LocationGateway locations, BrowserGateway browser, Clock clock,
                            JComponent routePlanner) {
        this(signIn, demoUsername, demoPassword, session, MapTiles.images(tiles), locations, browser, clock,
                routePlanner);
    }

    /** Same as above, with the map coming from whichever source {@code tiles} names. */
    public AccessGraphPanel(SignIn signIn, String demoUsername, String demoPassword, MapSession session,
                            MapTiles tiles, LocationGateway locations, BrowserGateway browser, Clock clock,
                            JComponent routePlanner) {
        setLayout(cards);
        map = new MapPanel(session, tiles, locations, browser, clock, this::signOut);
        map.onAppearanceChoice(this::chooseAppearance);
        login = new LoginPanel(demoUsername, demoPassword, (name, password) -> {
            if (!signIn.authenticate(name, password)) {
                return false;
            }
            cards.show(this, MAP);
            map.activate();
            return true;
        });
        add(login, LOGIN);
        if (routePlanner != null) {
            map.setSidebar(routePlanner);
        }
        add(map, MAP);
    }

    /** Has the map draw each journey this view model comes to hold, and move to show it whole. */
    public void followRoutes(PlanRouteViewModel routes) {
        map.followRoutes(routes);
    }

    /** Floats a station search over the map. Stations picked in it, or clicked on the map, open as cards. */
    public void setStationSearch(StationSearch search) {
        map.setSearch(search);
    }

    /** Gives the map the transit lines to draw when its transit mode is chosen. */
    public void setTransitLines(List<TransitLine> lines) {
        map.setTransitLines(lines);
    }

    /**
     * Has the panel take the system's light or dark appearance for as long as "Automatic" is the choice in
     * the map-mode menu, which it is to begin with.
     */
    public void followSystemAppearance(AppearanceGateway system) {
        this.system = system;
    }

    /** The system's appearance may have changed, as when the window comes back to the front. */
    public void systemAppearanceMayHaveChanged() {
        if (appearance == MapModeMenu.AUTOMATIC) {
            askSystem();
        }
    }

    /** Light or dark as the passenger picks, or whatever the system is set to. */
    void chooseAppearance(int choice) {
        appearance = choice;
        if (choice == MapModeMenu.AUTOMATIC) {
            askSystem();
        } else {
            apply(choice == MapModeMenu.DARK);
        }
    }

    private void askSystem() {
        AppearanceGateway asked = system;
        if (asked == null) {
            return;
        }
        // Asking the system can take a moment, so it is not done on the thread that paints.
        Thread asking = new Thread(() -> {
            boolean dark = asked.prefersDark();
            SwingUtilities.invokeLater(() -> {
                if (appearance == MapModeMenu.AUTOMATIC) {
                    apply(dark);
                }
            });
        }, "accessgraph-appearance");
        asking.setDaemon(true);
        asking.start();
    }

    private void apply(boolean dark) {
        if (Ui.setDark(dark)) {
            appearanceChanged();
        }
    }

    /** Brings every part of the panel over to the light or dark appearance now in force. */
    void appearanceChanged() {
        Ui.retheme(this);
        map.appearanceChanged();
    }

    private void signOut() {
        map.deactivate();
        cards.show(this, LOGIN);
        SwingUtilities.invokeLater(login::focusUsername);
    }

    void focusSignIn() {
        login.focusUsername();
    }

    @Override public void close() {
        map.deactivate();
    }
}
