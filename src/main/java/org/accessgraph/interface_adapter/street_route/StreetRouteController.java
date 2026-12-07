package org.accessgraph.interface_adapter.street_route;

import java.util.concurrent.Executor;
import org.accessgraph.use_case.street_route.StreetRouteInputBoundary;
import org.accessgraph.use_case.street_route.StreetRouteInputData;
import org.accessgraph.use_case.street_route.TravelMode;

/**
 * Starts the search for a walking or driving route. The search asks a service on the network, so it is
 * handed to {@code background} instead of being run on the thread that draws the window.
 */
public final class StreetRouteController {
    private final StreetRouteInputBoundary interactor;
    private final Executor background;

    public StreetRouteController(StreetRouteInputBoundary interactor, Executor background) {
        this.interactor = interactor;
        this.background = background;
    }

    public void walk(String originId, String destinationId) {
        execute(originId, destinationId, TravelMode.WALK);
    }

    public void drive(String originId, String destinationId) {
        execute(originId, destinationId, TravelMode.DRIVE);
    }

    public void execute(String originId, String destinationId, TravelMode mode) {
        background.execute(() -> interactor.execute(new StreetRouteInputData(originId, destinationId, mode)));
    }
}
