package org.accessgraph.use_case.street_route;

import java.util.List;

/** A found street route, as plain data the presenter can word and the map can draw. */
public final class StreetRouteOutputData {
    private final TravelMode mode;
    private final String originName;
    private final String destinationName;
    private final double metres;
    private final double seconds;
    private final List<Double> latitudes;
    private final List<Double> longitudes;

    /** Creates a street route as the presenter needs it, with the stations' names. */
    public StreetRouteOutputData(TravelMode mode, String originName, String destinationName, double metres,
                                 double seconds, List<Double> latitudes, List<Double> longitudes) {
        this.mode = mode;
        this.originName = originName;
        this.destinationName = destinationName;
        this.metres = metres;
        this.seconds = seconds;
        this.latitudes = List.copyOf(latitudes);
        this.longitudes = List.copyOf(longitudes);
    }

    public TravelMode getMode() {
        return mode;
    }

    public String getOriginName() {
        return originName;
    }

    public String getDestinationName() {
        return destinationName;
    }

    public double getMetres() {
        return metres;
    }

    public double getSeconds() {
        return seconds;
    }

    /** The course of the route, point by point; the longitudes run alongside. */
    public List<Double> getLatitudes() {
        return latitudes;
    }

    public List<Double> getLongitudes() {
        return longitudes;
    }
}
