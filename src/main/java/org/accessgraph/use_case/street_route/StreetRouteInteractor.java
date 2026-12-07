package org.accessgraph.use_case.street_route;

import java.io.IOException;
import org.accessgraph.entity.Station;
import org.accessgraph.entity.StreetRoute;
import org.accessgraph.entity.TransitNetwork;
import org.accessgraph.use_case.plan_route.TransitNetworkDataAccessInterface;

/**
 * Finds the way between two stations on foot or by car, for comparing with the journey by transit. The
 * route comes from a street-routing service, so this use case waits on the network and is run off the UI
 * thread. A street route knows nothing of stairs or curbs; saying so is left to the presenter.
 */
public final class StreetRouteInteractor implements StreetRouteInputBoundary {
    private final TransitNetworkDataAccessInterface networkAccess;
    private final StreetRouteGateway gateway;
    private final StreetRouteOutputBoundary presenter;

    /** Creates the interactor that asks the routing service for walking and driving routes. */
    public StreetRouteInteractor(TransitNetworkDataAccessInterface networkAccess, StreetRouteGateway gateway,
                                 StreetRouteOutputBoundary presenter) {
        this.networkAccess = networkAccess;
        this.gateway = gateway;
        this.presenter = presenter;
    }

    @Override
    public void execute(StreetRouteInputData inputData) {
        String originId = inputData.getOriginId();
        String destinationId = inputData.getDestinationId();
        TransitNetwork network = networkAccess.getNetwork();
        if (originId == null || destinationId == null) {
            presenter.prepareFailView("Choose both a starting station and a destination.");
            return;
        }
        if (!network.hasStation(originId) || !network.hasStation(destinationId)) {
            presenter.prepareFailView("That station is not supported yet.");
            return;
        }
        if (originId.equals(destinationId)) {
            presenter.prepareFailView("The starting station and destination are the same.");
            return;
        }
        Station origin = network.getStation(originId);
        Station destination = network.getStation(destinationId);
        presenter.prepareWaitingView(inputData.getMode());
        try {
            StreetRoute route = gateway.route(inputData.getMode(), origin.getLatitude(), origin.getLongitude(),
                    destination.getLatitude(), destination.getLongitude());
            presenter.prepareSuccessView(new StreetRouteOutputData(inputData.getMode(), origin.getName(),
                    destination.getName(), route.getMetres(), route.getSeconds(), route.getLatitudes(),
                    route.getLongitudes()));
        } catch (IOException exception) {
            presenter.prepareFailView(exception.getMessage() == null || exception.getMessage().isBlank()
                    ? "The street route could not be found. Try again later." : exception.getMessage());
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            presenter.prepareFailView("The search for a street route was stopped.");
        }
    }
}
