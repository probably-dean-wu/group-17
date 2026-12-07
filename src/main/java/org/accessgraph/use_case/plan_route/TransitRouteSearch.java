package org.accessgraph.use_case.plan_route;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.accessgraph.entity.AccessibilityProfile;
import org.accessgraph.entity.Route;
import org.accessgraph.entity.Station;
import org.accessgraph.entity.TransitNetwork;

/** Applies the same station and accessibility checks for planned and saved trips. */
public final class TransitRouteSearch {
    private final RouteFinder routeFinder;

    /** Uses the given strategy to search the network once the endpoints have been checked. */
    public TransitRouteSearch(RouteFinder routeFinder) {
        this.routeFinder = routeFinder;
    }

    /** Searches using the network and profile supplied for this request. */
    public Result find(TransitNetwork network, AccessibilityProfile profile, PlanRouteInputData request) {
        String originId = request.getOriginId();
        String destinationId = request.getDestinationId();
        if (originId == null || destinationId == null) {
            return Result.failure("Choose both a starting station and a destination.");
        }
        if (!network.hasStation(originId) || !network.hasStation(destinationId)) {
            return Result.failure("That station is not supported yet.");
        }
        if (originId.equals(destinationId)) {
            return Result.failure("The starting station and destination are the same.");
        }
        Station origin = network.getStation(originId);
        Station destination = network.getStation(destinationId);
        for (Station station : List.of(origin, destination)) {
            if (!profile.canUse(station)) {
                return Result.failure(station.getName() + " is not confirmed as accessible by the TTC, "
                        + "so it cannot be used with a step-free profile.");
            }
        }

        Optional<Route> route = routeFinder.findRoute(network, originId, destinationId, profile);
        if (route.isEmpty()) {
            return Result.failure("No route between " + origin.getName() + " and " + destination.getName()
                    + " meets your accessibility profile.");
        }
        return new Result(route.get(), profile.isStepFreeRequired(), null);
    }

    /** A search outcome that can be compared with a snapshot and sent to the planner. */
    public static final class Result {
        private final Route route;
        private final boolean stepFreeProfile;
        private final String error;

        private Result(Route route, boolean stepFreeProfile, String error) {
            this.route = route;
            this.stepFreeProfile = stepFreeProfile;
            this.error = error;
        }

        private static Result failure(String error) {
            return new Result(null, false, error);
        }

        /** Returns the feasible route, when the search found one. */
        public Optional<Route> getRoute() {
            return Optional.ofNullable(route);
        }

        /** Publishes the existing outcome to the route planner. */
        public void presentTo(PlanRouteOutputBoundary presenter) {
            if (route == null) {
                presenter.prepareFailView(error);
                return;
            }

            List<String> names = new ArrayList<>();
            List<Double> latitudes = new ArrayList<>();
            List<Double> longitudes = new ArrayList<>();
            for (Station station : route.getStations()) {
                names.add(station.getName());
                latitudes.add(station.getLatitude());
                longitudes.add(station.getLongitude());
            }
            presenter.prepareSuccessView(new PlanRouteOutputData(names, route.getLegLines(), route.getTotalMinutes(),
                    route.getTransfers(), stepFreeProfile, latitudes, longitudes));
        }
    }
}
