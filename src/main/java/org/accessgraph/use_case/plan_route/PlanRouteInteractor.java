package org.accessgraph.use_case.plan_route;

import org.accessgraph.entity.AccessibilityProfile;
import org.accessgraph.entity.TransitNetwork;

/** Finds a route between two stations that satisfies the passenger's accessibility profile. */
public final class PlanRouteInteractor implements PlanRouteInputBoundary {
    private final TransitNetworkDataAccessInterface networkAccess;
    private final ProfileDataAccessInterface profileAccess;
    private final TransitRouteSearch search;
    private final PlanRouteOutputBoundary presenter;

    /**
     * Creates the interactor that plans accessible routes.
     *
     * @param networkAccess where the transit network is read from
     * @param profileAccess where the passenger's accessibility profile is read from
     * @param routeFinder   the search used to find a route through the network
     * @param presenter     receives the route found, or the reason none was found
     */
    public PlanRouteInteractor(TransitNetworkDataAccessInterface networkAccess,
                               ProfileDataAccessInterface profileAccess,
                               RouteFinder routeFinder,
                               PlanRouteOutputBoundary presenter) {
        this.networkAccess = networkAccess;
        this.profileAccess = profileAccess;
        this.search = new TransitRouteSearch(routeFinder);
        this.presenter = presenter;
    }

    @Override
    public void execute(PlanRouteInputData inputData) {
        TransitNetwork network = networkAccess.getNetwork();
        AccessibilityProfile profile = profileAccess.getProfile();
        search.find(network, profile, inputData).presentTo(presenter);
    }
}
