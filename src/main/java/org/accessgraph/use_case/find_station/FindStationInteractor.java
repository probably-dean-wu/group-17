package org.accessgraph.use_case.find_station;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import org.accessgraph.entity.Station;

/**
 * Finds stations by name. A name that starts with what was typed comes before one where a later word starts
 * with it, and that before one that merely contains it, so the likeliest station is at the top after a letter
 * or two.
 */
public final class FindStationInteractor implements FindStationInputBoundary {
    /** A short list is quicker to read than a long one, and another letter narrows it further. */
    public static final int MOST_MATCHES = 6;
    private final StationDirectory directory;
    private final FindStationOutputBoundary presenter;

    public FindStationInteractor(StationDirectory directory, FindStationOutputBoundary presenter) {
        this.directory = directory;
        this.presenter = presenter;
    }

    @Override
    public void search(String query) {
        String wanted = plain(query);
        if (wanted.isEmpty()) {
            presenter.presentNothing();
            return;
        }
        List<Station> stations;
        try {
            stations = directory.stations();
        } catch (IOException exception) {
            presenter.presentFailure("The station list could not be read.");
            return;
        }
        List<Station> found = new ArrayList<>();
        for (Station station : stations) {
            if (closeness(plain(station.getName()), wanted) < 3) {
                found.add(station);
            }
        }
        found.sort(Comparator.comparingInt((Station station) -> closeness(plain(station.getName()), wanted))
                .thenComparing(Station::getName));
        if (found.isEmpty()) {
            presenter.presentFailure("No station has a name like that.");
            return;
        }
        List<FindStationOutputData> matches = new ArrayList<>();
        for (Station station : found.subList(0, Math.min(MOST_MATCHES, found.size()))) {
            matches.add(describe(station));
        }
        presenter.presentMatches(matches);
    }

    @Override
    public void choose(String stationId) {
        try {
            for (Station station : directory.stations()) {
                if (station.getId().equals(stationId)) {
                    presenter.presentStation(describe(station));
                    return;
                }
            }
            presenter.presentFailure("That station is not in the station list.");
        } catch (IOException exception) {
            presenter.presentFailure("The station list could not be read.");
        }
    }

    @Override
    public void dismiss() {
        presenter.presentNothing();
    }

    /** 0 when the name starts with what is wanted, 1 when one of its later words does, 2 when it only contains it. */
    private static int closeness(String name, String wanted) {
        if (name.startsWith(wanted)) {
            return 0;
        }
        if (name.contains(" " + wanted)) {
            return 1;
        }
        return name.contains(wanted) ? 2 : 3;
    }

    /** Lower case, with punctuation dropped and spaces evened out, so "st. clair" finds "St Clair". */
    private static String plain(String text) {
        if (text == null) {
            return "";
        }
        return text.toLowerCase(Locale.ROOT).replaceAll("[.'’]", "").replaceAll("[^\\p{L}\\p{N}]+", " ").trim();
    }

    private static FindStationOutputData describe(Station station) {
        FindStationOutputData.Listing listing;
        switch (station.getAccessibility()) {
            case CONFIRMED:
                listing = FindStationOutputData.Listing.ACCESSIBLE;
                break;
            case LIMITED:
                listing = FindStationOutputData.Listing.LIMITED;
                break;
            default: listing = FindStationOutputData.Listing.UNCONFIRMED;
        }
        return new FindStationOutputData(station.getId(), station.getName(), station.getLatitude(),
                station.getLongitude(), listing, station.getSource(), station.getCheckedOn());
    }
}
