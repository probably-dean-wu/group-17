package org.accessgraph.use_case.street_route;

/** Asks for a walking or driving route between two stations. */
public interface StreetRouteInputBoundary {
    void execute(StreetRouteInputData inputData);
}
