package org.accessgraph.use_case.street_route;

/** The two stations to travel between, and whether to walk or drive. */
public final class StreetRouteInputData {
    private final String originId;
    private final String destinationId;
    private final TravelMode mode;

    /** Creates a request for a route between two stations by the given way of travelling. */
    public StreetRouteInputData(String originId, String destinationId, TravelMode mode) {
        this.originId = originId;
        this.destinationId = destinationId;
        this.mode = mode;
    }

    public String getOriginId() {
        return originId;
    }

    public String getDestinationId() {
        return destinationId;
    }

    public TravelMode getMode() {
        return mode;
    }
}
