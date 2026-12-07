package org.accessgraph.use_case.street_route;

/** Receives a walking or driving route, or why none could be found. */
public interface StreetRouteOutputBoundary {
    /** A route is being looked for, which takes a moment because it is asked of a service on the network. */
    void prepareWaitingView(TravelMode mode);

    void prepareSuccessView(StreetRouteOutputData outputData);

    void prepareFailView(String errorMessage);
}
