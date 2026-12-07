package org.accessgraph.use_case.find_station;

import java.util.List;

/** Receives the results of a station search for display. */
public interface FindStationOutputBoundary {
    /** The stations matching a search, best match first; empty when nothing matches. */
    void presentMatches(List<FindStationOutputData> matches);

    void presentStation(FindStationOutputData station);

    /** Nothing is being searched for and no station is open. */
    void presentNothing();

    void presentFailure(String message);
}
