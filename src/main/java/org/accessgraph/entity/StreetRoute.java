package org.accessgraph.entity;

import java.util.List;

/** A way along streets from one place to another: how far, about how long, and the course it takes. */
public final class StreetRoute {
    private final double metres;
    private final double seconds;
    private final List<Double> latitudes;
    private final List<Double> longitudes;

    /** Creates a walking or driving route with its length, duration and course over the map. */
    public StreetRoute(double metres, double seconds, List<Double> latitudes, List<Double> longitudes) {
        if (!(metres >= 0) || !(seconds >= 0) || latitudes.size() < 2 || latitudes.size() != longitudes.size()) {
            throw new IllegalArgumentException("A street route needs a length, a duration and a course of points.");
        }
        this.metres = metres;
        this.seconds = seconds;
        this.latitudes = List.copyOf(latitudes);
        this.longitudes = List.copyOf(longitudes);
    }

    public double getMetres() {
        return metres;
    }

    public double getSeconds() {
        return seconds;
    }

    /** The course, point by point from start to finish; the longitudes run alongside. */
    public List<Double> getLatitudes() {
        return latitudes;
    }

    public List<Double> getLongitudes() {
        return longitudes;
    }
}
