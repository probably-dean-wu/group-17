package org.accessgraph.use_case.street_route;

import java.io.IOException;
import org.accessgraph.entity.StreetRoute;

/** Finds a way along streets between two places. Implementations may block and are called off the UI thread. */
public interface StreetRouteGateway {
    StreetRoute route(TravelMode mode, double fromLatitude, double fromLongitude, double toLatitude,
                      double toLongitude) throws IOException, InterruptedException;
}
