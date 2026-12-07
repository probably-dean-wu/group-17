package org.accessgraph.interface_adapter.plan_route;

import java.net.URI;
import java.util.List;

/** What the plan-route view shows: either a summary with steps, or an error. */
public final class PlanRouteState {
    private final String summary;
    private final List<String> steps;
    private final String error;
    private final List<Point> path;
    private final String linkText;
    private final URI link;

    /** One point of a journey's course over the map. A point with a name is a stop; the rest only shape it. */
    public static final class Point {
        private final double latitude;
        private final double longitude;
        private final String name;

        /**
         * Creates one point of a journey's course.
         *
         * @param latitude  the point's latitude, in degrees
         * @param longitude the point's longitude, in degrees
         * @param name      the stop's name, or an empty string where the journey only passes
         */
        public Point(double latitude, double longitude, String name) {
            this.latitude = latitude;
            this.longitude = longitude;
            this.name = name;
        }

        public double getLatitude() {
            return latitude;
        }

        public double getLongitude() {
            return longitude;
        }

        /** The name of the stop here, or an empty string where the journey only passes. */
        public String getName() {
            return name;
        }
    }

    public PlanRouteState(String summary, List<String> steps, String error) {
        this(summary, steps, error, List.of());
    }

    /**
     * Creates a state that also carries the journey's course, so it can be drawn on a map.
     *
     * @param path the journey's course from start to finish, for drawing on a map; empty when there is no
     *             journey or its course is not known
     */
    public PlanRouteState(String summary, List<String> steps, String error, List<Point> path) {
        this(summary, steps, error, path, "", null);
    }

    /**
     * Creates a state that also offers a link with the result.
     *
     * @param linkText what a link offered with the result says, or an empty string for no link
     * @param link     where that link leads, or null
     */
    public PlanRouteState(String summary, List<String> steps, String error, List<Point> path, String linkText,
                          URI link) {
        this.summary = summary;
        this.steps = List.copyOf(steps);
        this.error = error;
        this.path = List.copyOf(path);
        this.linkText = linkText;
        this.link = link;
    }

    /** What the link offered with the result says; empty when there is none. */
    public String getLinkText() {
        return linkText;
    }

    /** Where the link offered with the result leads, or null when there is none. */
    public URI getLink() {
        return link;
    }

    public List<Point> getPath() {
        return path;
    }

    public static PlanRouteState empty() {
        return new PlanRouteState("", List.of(), "");
    }

    public String getSummary() {
        return summary;
    }

    public List<String> getSteps() {
        return steps;
    }

    public String getError() {
        return error;
    }
}
