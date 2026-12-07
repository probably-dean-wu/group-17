package org.accessgraph.use_case.savedtrip;

import org.accessgraph.entity.AccessibilityProfile;
import org.accessgraph.entity.Connection;
import org.accessgraph.entity.Disruption;
import org.accessgraph.entity.RouteSnapshot;
import org.accessgraph.entity.SavedTrip;
import org.accessgraph.entity.Station;
import org.accessgraph.entity.TransitNetwork;
import org.accessgraph.use_case.plan_route.DijkstraRouteFinder;
import org.accessgraph.use_case.plan_route.RouteFinder;
import org.junit.jupiter.api.Test;

import java.net.URI;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

class SavedTripsInteractorTest {
    private static final List<Station> STATIONS = List.of(
            station("origin", "Origin"), station("transfer", "Transfer"), station("destination", "Destination"));

    private final InMemoryTrips trips = new InMemoryTrips();
    private final RecordingPresenter presenter = new RecordingPresenter();
    private final RouteFinder routeFinder = new DijkstraRouteFinder();
    private TransitNetwork network = new TransitNetwork(STATIONS, List.of(
            new Connection("origin", "transfer", "Line 1", 2),
            new Connection("transfer", "destination", "Line 2", 2),
            new Connection("origin", "destination", "Line 1", 15)));
    private AccessibilityProfile profile = new AccessibilityProfile(true, 2);
    private int searches;
    private final SavedTripsInteractor interactor = new SavedTripsInteractor(
            trips, () -> network, () -> profile, (currentNetwork, origin, destination, currentProfile) -> {
                searches++;
                return routeFinder.findRoute(currentNetwork, origin, destination, currentProfile);
            }, presenter);

    @Test
    void saveSearchesOnceAndPresentsTheSavedSnapshot() {
        interactor.save("Commute", "origin", "destination");

        assertEquals(1, searches);
        SavedTrip saved = trips.findAll().get(0);
        assertEquals(saved.getId(), presenter.output.getSelected().getId());
        assertSame(saved.getPreviousRoute(), presenter.output.getCurrentRoute());
        assertEquals(List.of("Origin", "Transfer", "Destination"), presenter.output.getCurrentStationNames());
        assertTrue(presenter.output.isPreviousFeasible());
    }

    @Test
    void loadSearchesTheDisruptedNetworkAndKeepsTheSavedSnapshot() {
        interactor.save("Commute", "origin", "destination");
        SavedTrip saved = trips.findAll().get(0);
        RouteSnapshot snapshot = saved.getPreviousRoute();
        network = network.without(List.of(new Disruption(Disruption.Type.OUTAGE, "Line 2", "transfer", "destination"),
                new Disruption(Disruption.Type.OUTAGE, "Line 1", "origin", "destination")));
        int searchesBeforeLoad = searches;

        interactor.load(saved.getId());

        assertEquals(searchesBeforeLoad + 1, searches);
        assertSame(snapshot, presenter.output.getSelected().getPreviousRoute());
        assertEquals(List.of("Origin", "Transfer", "Destination"), presenter.output.getPreviousStationNames());
        assertNull(presenter.output.getCurrentRoute());
        assertFalse(presenter.output.isPreviousFeasible());
    }

    @Test
    void refreshUsesTheUpdatedProfile() {
        interactor.save("Commute", "origin", "destination");
        profile = new AccessibilityProfile(true, 0);

        interactor.refreshLoadedTrip();

        assertEquals(1, presenter.output.getSelected().getPreviousRoute().getTransfers());
        assertFalse(presenter.output.isPreviousFeasible());
        assertEquals(0, presenter.output.getCurrentRoute().getTransfers());
        assertEquals(15, presenter.output.getCurrentRoute().getTotalMinutes());
    }

    @Test
    void saveWithoutAFeasibleRouteStoresTheTripWithoutASnapshot() {
        network = new TransitNetwork(STATIONS, List.of());

        interactor.save("Commute", "origin", "destination");

        assertEquals(1, searches);
        assertNull(trips.findAll().get(0).getPreviousRoute());
        assertNull(presenter.output.getCurrentRoute());
        assertFalse(presenter.output.isPreviousFeasible());
    }

    private static Station station(String id, String name) {
        return new Station(id, name, 43.6, -79.4, Station.Accessibility.CONFIRMED,
                URI.create("https://www.ttc.ca/subway-stations/" + id), LocalDate.of(2026, 11, 9));
    }

    private static final class InMemoryTrips implements SavedTripDataAccessInterface {
        private final Map<String, SavedTrip> saved = new LinkedHashMap<>();

        @Override
        public List<SavedTrip> findAll() {
            return List.copyOf(saved.values());
        }

        @Override
        public void save(SavedTrip trip) {
            saved.put(trip.getId(), trip);
        }

        @Override
        public void delete(String tripId) {
            saved.remove(tripId);
        }
    }

    private static final class RecordingPresenter implements SavedTripsOutputBoundary {
        private SavedTripsOutputData output;

        @Override
        public void prepareSuccessView(SavedTripsOutputData data) {
            output = data;
        }

        @Override
        public void prepareFailView(String message) {
            fail(message);
        }
    }
}
