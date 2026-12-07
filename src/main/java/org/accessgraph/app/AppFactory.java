package org.accessgraph.app;

import org.accessgraph.data_access.BundledStationRepository;
import org.accessgraph.data_access.DemoAccount;
import org.accessgraph.data_access.DesktopBrowser;
import org.accessgraph.data_access.DisruptionAwareNetworkDataAccess;
import org.accessgraph.data_access.FileProfileDataAccess;
import org.accessgraph.data_access.FileTransitNetworkDataAccess;
import org.accessgraph.data_access.InMemoryDisruptionDataAccess;
import org.accessgraph.data_access.TtcAlertGateway;
import org.accessgraph.entity.AccessibilityProfile;
import org.accessgraph.data_access.OpenFreeMapGateway;
import org.accessgraph.data_access.OpenStreetMapGateway;
import org.accessgraph.data_access.OsrmStreetRouteGateway;
import org.accessgraph.data_access.SystemLocationGateway;
import org.accessgraph.entity.Connection;
import org.accessgraph.entity.Disruption;
import org.accessgraph.entity.Station;
import org.accessgraph.entity.TransitNetwork;
import org.accessgraph.interface_adapter.find_station.FindStationController;
import org.accessgraph.interface_adapter.find_station.FindStationPresenter;
import org.accessgraph.interface_adapter.find_station.FindStationViewModel;
import org.accessgraph.interface_adapter.BrowserGateway;
import org.accessgraph.interface_adapter.manage_profile.ManageProfileController;
import org.accessgraph.interface_adapter.manage_profile.ManageProfilePresenter;
import org.accessgraph.interface_adapter.manage_profile.ManageProfileViewModel;
import org.accessgraph.interface_adapter.plan_route.PlanRouteController;
import org.accessgraph.interface_adapter.plan_route.PlanRoutePresenter;
import org.accessgraph.interface_adapter.plan_route.PlanRouteViewModel;
import org.accessgraph.interface_adapter.reroute.JourneyRecorder;
import org.accessgraph.interface_adapter.reroute.LiveAlertsController;
import org.accessgraph.interface_adapter.reroute.LiveAlertsPresenter;
import org.accessgraph.interface_adapter.reroute.RerouteController;
import org.accessgraph.interface_adapter.reroute.ReroutePresenter;
import org.accessgraph.interface_adapter.reroute.RerouteViewModel;
import org.accessgraph.use_case.find_station.FindStationInteractor;
import org.accessgraph.use_case.live_alerts.LiveAlertsInteractor;
import org.accessgraph.use_case.manage_profile.ManageProfileInteractor;
import org.accessgraph.use_case.plan_route.DijkstraRouteFinder;
import org.accessgraph.use_case.plan_route.PlanRouteInteractor;
import org.accessgraph.use_case.reroute.RerouteInteractor;
import org.accessgraph.use_case.sign_in.SignIn;
import org.accessgraph.interface_adapter.street_route.StreetRouteController;
import org.accessgraph.interface_adapter.street_route.StreetRoutePresenter;
import org.accessgraph.use_case.street_route.StreetRouteInteractor;
import org.accessgraph.use_case.station_map.MapSession;
import org.accessgraph.view.AccessGraphPanel;
import org.accessgraph.view.DisruptionPanel;
import org.accessgraph.view.JourneyTabs;
import org.accessgraph.view.MapTiles;
import org.accessgraph.view.PlanRoutePanel;
import org.accessgraph.view.ProfilePanel;
import org.accessgraph.view.StationSearch;
import org.accessgraph.view.TransitLine;

import javax.swing.JComponent;
import javax.swing.SwingUtilities;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.io.IOException;
import java.net.http.HttpClient;
import java.time.Clock;
import java.time.Duration;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;


import org.accessgraph.data_access.FileSavedTripDataAccess;

import org.accessgraph.interface_adapter.savedtrip.SavedTripsController;
import org.accessgraph.interface_adapter.savedtrip.SavedTripsPresenter;
import org.accessgraph.interface_adapter.savedtrip.SavedTripsViewModel;

import org.accessgraph.use_case.savedtrip.SavedTripsInteractor;

import org.accessgraph.view.SavedTripsPanel;

import java.nio.file.Path;
import java.nio.file.Paths;


/** The composition root connects the use cases and their desktop adapters. */
public final class AppFactory {
    private AppFactory() { }

    public static AccessGraphPanel createPanel() {
        HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build();
        PlanRouteViewModel routes = new PlanRouteViewModel();
        DesktopBrowser browser = new DesktopBrowser();
        Journeys journeys = createJourneys(http, routes, browser);
        List<Station> catalogue = loadCatalogue();
        AccessGraphPanel panel = new AccessGraphPanel(new SignIn(new DemoAccount()), DemoAccount.USERNAME,
                DemoAccount.PASSWORD, new MapSession(accessible(catalogue)), mapTiles(http),
                new SystemLocationGateway(), browser, Clock.systemUTC(), journeys.tabs);
        // The map and the planner share one view model, so a journey found in the panel is drawn on the map.
        panel.followRoutes(routes);
        panel.setTransitLines(journeys.lines);

        // Station search: view -> controller -> interactor -> presenter -> view model, over every station.
        FindStationViewModel found = new FindStationViewModel();
        FindStationController finder = new FindStationController(
                new FindStationInteractor(() -> catalogue, new FindStationPresenter(found)));
        panel.setStationSearch(new StationSearch(finder, found, browser, journeys.ends));
        return panel;
    }

    /** The panel that floats over the map, and the way for other views to start or end a journey in it. */
    private static final class Journeys {
        private final JComponent tabs;
        private final StationSearch.Ends ends;
        /** The transit lines, station to station, for the map's transit mode. */
        private final List<TransitLine> lines;

        Journeys(JComponent tabs, List<TransitLine> lines, StationSearch.Ends ends) {
            this.tabs = tabs;
            this.ends = ends;
            this.lines = lines;
        }
    }

    /**
     * The application draws its own map from OpenStreetMap data unless it is started with
     * {@code -Daccessgraph.map=osm}, which shows the standard OpenStreetMap tile pictures instead.
     */
    private static MapTiles mapTiles(HttpClient http) {
        return "osm".equalsIgnoreCase(System.getProperty("accessgraph.map"))
                ? MapTiles.images(new OpenStreetMapGateway(http))
                : MapTiles.drawn(new OpenFreeMapGateway(http));
    }

    /**
     * Builds the panel that floats over the map. Each use case is wired as
     * view -> controller -> interactor -> presenter -> view model. Route planning and rerouting share one
     * network, one profile and one set of active disruptions, so a simulated disruption or a live alert
     * changes what the planner can find.
     */
    private static Journeys createJourneys(HttpClient http, PlanRouteViewModel viewModel, BrowserGateway browser) {
        try {
            FileTransitNetworkDataAccess networkAccess =
                    new FileTransitNetworkDataAccess(new BundledStationRepository().load());
            FileProfileDataAccess profileAccess = new FileProfileDataAccess(AccessibilityProfile.strictest());
            InMemoryDisruptionDataAccess disruptionAccess = new InMemoryDisruptionDataAccess();
            DijkstraRouteFinder routeFinder = new DijkstraRouteFinder();

            PlanRoutePresenter presenter = new PlanRoutePresenter(viewModel);

            DisruptionAwareNetworkDataAccess currentNetwork =
                    new DisruptionAwareNetworkDataAccess(
                            networkAccess, disruptionAccess);

            PlanRouteInteractor interactor =
                    new PlanRouteInteractor(
                            currentNetwork,
                            profileAccess,
                            routeFinder,
                            presenter);

            JourneyRecorder journeys = new JourneyRecorder(interactor);
            List<PlanRoutePanel.StationChoice> choices = new ArrayList<>();
            for (Station station : networkAccess.getNetwork().getConnectedStations()) {
                choices.add(new PlanRoutePanel.StationChoice(station.getId(), station.getName()));
            }

            PlanRouteController routeController =
                    new PlanRouteController(journeys);

            // Walking and driving routes are asked of a service on the network, so they are found on a
            // thread of their own and shown through the same view model as a transit journey.
            Executor background = Executors.newSingleThreadExecutor(work -> {
                Thread thread = new Thread(work, "accessgraph-street-routes");
                thread.setDaemon(true);
                return thread;
            });
            StreetRouteController streetController = new StreetRouteController(
                    new StreetRouteInteractor(networkAccess, new OsrmStreetRouteGateway(http),
                            new StreetRoutePresenter(viewModel, SwingUtilities::invokeLater)), background);

            PlanRoutePanel routePlanner =
                    new PlanRoutePanel(
                            choices, routeController, viewModel, streetController, browser);


            RerouteViewModel rerouteViewModel = new RerouteViewModel();
            RerouteInteractor reroute = new RerouteInteractor(networkAccess, profileAccess, disruptionAccess,
                    routeFinder, new ReroutePresenter(rerouteViewModel));
            LiveAlertsInteractor liveAlerts = new LiveAlertsInteractor(networkAccess, profileAccess,
                    new TtcAlertGateway(http), disruptionAccess, routeFinder,
                    new LiveAlertsPresenter(rerouteViewModel, ZoneId.systemDefault()));
            DisruptionPanel disruptions = new DisruptionPanel(connectionChoices(networkAccess.getNetwork()),
                    typeChoices(), new RerouteController(reroute, journeys),
                    new LiveAlertsController(liveAlerts, journeys, Clock.systemUTC()), rerouteViewModel);

            Path savedTripsFile = Paths.get(
                    System.getProperty("user.home"),
                    ".accessgraph",
                    "saved-trips.properties");

            SavedTripsViewModel savedViewModel =
                    new SavedTripsViewModel();
            SavedTripsPresenter savedPresenter = new SavedTripsPresenter(savedViewModel, (journey, result) -> {
                if (routePlanner.selectStations(journey.getOriginId(), journey.getDestinationId())) {
                    journeys.remember(journey);
                    result.presentTo(presenter);
                }
            });

            SavedTripsInteractor savedInteractor =
                    new SavedTripsInteractor(
                            new FileSavedTripDataAccess(savedTripsFile),
                            currentNetwork,
                            profileAccess,
                            routeFinder,
                            savedPresenter);

            SavedTripsController savedController =
                    new SavedTripsController(savedInteractor);

            SavedTripsPanel savedTripsPanel =
                    new SavedTripsPanel(
                            savedController,
                            savedViewModel,
                            routePlanner);

            rerouteViewModel.addPropertyChangeListener(
                    event -> savedController.refreshLoadedTrip());

            JourneyTabs tabs = new JourneyTabs(
                    routePlanner,
                    disruptions,
                    savedTripsPanel,
                    rerouteViewModel);

            ManageProfileViewModel profileViewModel = new ManageProfileViewModel();
            ManageProfileController profileController = new ManageProfileController(
                    new ManageProfileInteractor(profileAccess, new ManageProfilePresenter(profileViewModel)));
            profileViewModel.addSavedListener(journeys::searchAgain);
            profileViewModel.addSavedListener(savedController::refreshLoadedTrip);
            ProfilePanel profile = new ProfilePanel(profileController, profileViewModel, AccessibilityProfile.MAX_TRANSFERS);
            tabs.addProfileTab(profile, profileViewModel);
            routePlanner.bindProfile(profileViewModel, () -> {
                tabs.setSelectedComponent(profile);
                profile.focusFirstSetting();
            });
            // Restore the saved profile before the first search. If there is none, the Profile tab opens.

            profileController.load();

            profileViewModel.addPropertyChangeListener(event -> {
                if (profileViewModel.getState().getError().isEmpty()) {
                    savedController.refreshLoadedTrip();
                }
            });

            TransitNetwork network = networkAccess.getNetwork();
            return new Journeys(tabs, transitLines(network), new StationSearch.Ends() {
                @Override public boolean reaches(String stationId) { return network.hasStation(stationId); }

                @Override public void startAt(String stationId) {
                    routePlanner.selectStations(stationId, routePlanner.getSelectedDestinationId());
                    tabs.setSelectedComponent(routePlanner);
                }

                @Override public void endAt(String stationId) {
                    routePlanner.selectStations(routePlanner.getSelectedOriginId(), stationId);
                    tabs.setSelectedComponent(routePlanner);
                }
            });

        } catch (IOException exception) {
            System.err.println("The route planner could not load its network: " + exception.getMessage());
            return new Journeys(null, List.of(), null);
        }
    }

    /** Every stretch of line between two neighbouring stations, once, for drawing the lines on the map. */
    private static List<TransitLine> transitLines(TransitNetwork network) {
        List<TransitLine> lines = new ArrayList<>();
        Set<String> drawn = new HashSet<>();
        for (Station station : network.getConnectedStations()) {
            for (Connection connection : network.connectionsFrom(station.getId())) {
                String line = connection.getLine();
                if (drawn.add(line + "|" + connection.getFromId() + "|" + connection.getToId())) {
                    drawn.add(line + "|" + connection.getToId() + "|" + connection.getFromId());
                    Station next = network.getStation(connection.getToId());
                    lines.add(new TransitLine(line, station.getLatitude(), station.getLongitude(),
                            next.getLatitude(), next.getLongitude()));
                }
            }
        }
        return lines;
    }

    /** Lists every connection once, whichever direction it is travelled in, sorted by line and then name. */
    private static List<DisruptionPanel.ConnectionChoice> connectionChoices(TransitNetwork network) {
        List<DisruptionPanel.ConnectionChoice> choices = new ArrayList<>();
        Set<String> listed = new HashSet<>();
        for (Station station : network.getConnectedStations()) {
            for (Connection connection : network.connectionsFrom(station.getId())) {
                String line = connection.getLine();
                if (listed.add(line + "|" + connection.getFromId() + "|" + connection.getToId())) {
                    listed.add(line + "|" + connection.getToId() + "|" + connection.getFromId());
                    choices.add(new DisruptionPanel.ConnectionChoice(line, connection.getFromId(),
                            connection.getToId(), station.getName() + " ↔ "
                            + network.getStation(connection.getToId()).getName()));
                }
            }
        }
        choices.sort(Comparator.comparing(DisruptionPanel.ConnectionChoice::getLine)
                .thenComparing(DisruptionPanel.ConnectionChoice::toString));
        return choices;
    }

    private static List<DisruptionPanel.TypeChoice> typeChoices() {
        List<DisruptionPanel.TypeChoice> choices = new ArrayList<>();
        for (Disruption.Type type : Disruption.Type.values()) {
            choices.add(new DisruptionPanel.TypeChoice(type.name(), type.getLabel()));
        }
        return choices;
    }

    /** Every station in the bundled catalogue, whatever its accessibility. */
    private static List<Station> loadCatalogue() {
        try {
            return new BundledStationRepository().load();
        } catch (IOException exception) {
            System.err.println("The bundled TTC catalogue could not be read: " + exception.getMessage());
            return List.of();
        }
    }

    /** The stations drawn on the map: those the TTC confirms as accessible. */
    private static List<Station> accessible(List<Station> catalogue) {
        return catalogue.stream().filter(station -> station.getAccessibility() == Station.Accessibility.CONFIRMED)
                .collect(Collectors.toList());
    }
}
