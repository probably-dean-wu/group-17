package org.accessgraph.view;

/** One stretch of a transit line between two neighbouring stations, for drawing the lines on the map. */
public final class TransitLine {
    final String line;
    final double fromLatitude;
    final double fromLongitude;
    final double toLatitude;
    final double toLongitude;

    /**
     * Creates the stretch of a line between two stations, for drawing on the map.
     *
     * @param line the line's name, such as "Line 1", which decides the colour it is drawn in
     */
    public TransitLine(String line, double fromLatitude, double fromLongitude, double toLatitude,
                       double toLongitude) {
        this.line = line;
        this.fromLatitude = fromLatitude;
        this.fromLongitude = fromLongitude;
        this.toLatitude = toLatitude;
        this.toLongitude = toLongitude;
    }
}
