package org.accessgraph.interface_adapter.find_station;

import org.accessgraph.use_case.find_station.FindStationInputBoundary;

/** Passes what the passenger types and picks in the station search on to the use case. */
public final class FindStationController {
    private final FindStationInputBoundary findStation;

    public FindStationController(FindStationInputBoundary findStation) {
        this.findStation = findStation;
    }

    public void search(String query) {
        findStation.search(query);
    }

    public void choose(String stationId) {
        findStation.choose(stationId);
    }

    public void dismiss() {
        findStation.dismiss();
    }
}
