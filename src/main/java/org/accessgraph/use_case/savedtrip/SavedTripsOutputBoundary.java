package org.accessgraph.use_case.savedtrip;

import org.accessgraph.use_case.plan_route.TransitRouteSearch;

/** Sends use-case results to a presenter, never directly to Swing. */
public interface SavedTripsOutputBoundary {
    void prepareSuccessView(SavedTripsOutputData data);
    void prepareFailView(String message);

    /** Publishes an explicit load and its planner result. */
    default void prepareLoadedView(SavedTripsOutputData data, TransitRouteSearch.Result route) {
        prepareSuccessView(data);
    }
}
