package org.accessgraph.use_case.find_station;

import java.net.URI;
import java.time.LocalDate;

/** What is known about one station, as plain data the presenter can word. */
public final class FindStationOutputData {
    /** How the TTC lists the station: as accessible, as accessible only in part, or not clearly either way. */
    public enum Listing { ACCESSIBLE, LIMITED, UNCONFIRMED }

    private final String id;
    private final String name;
    private final double latitude;
    private final double longitude;
    private final Listing listing;
    private final URI source;
    private final LocalDate checkedOn;

    /** Creates the details of one station found, with where its accessibility listing comes from. */
    public FindStationOutputData(String id, String name, double latitude, double longitude, Listing listing,
                                 URI source, LocalDate checkedOn) {
        this.id = id;
        this.name = name;
        this.latitude = latitude;
        this.longitude = longitude;
        this.listing = listing;
        this.source = source;
        this.checkedOn = checkedOn;
    }

    public String getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public double getLatitude() {
        return latitude;
    }

    public double getLongitude() {
        return longitude;
    }

    public Listing getListing() {
        return listing;
    }

    /** The TTC page the listing was read from. */
    public URI getSource() {
        return source;
    }

    /** The day the listing was last checked against that page. */
    public LocalDate getCheckedOn() {
        return checkedOn;
    }
}
