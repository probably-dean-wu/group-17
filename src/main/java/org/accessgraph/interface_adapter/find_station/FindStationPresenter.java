package org.accessgraph.interface_adapter.find_station;

import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.accessgraph.use_case.find_station.FindStationOutputBoundary;
import org.accessgraph.use_case.find_station.FindStationOutputData;

/** Words what is known about stations for the search list and the station card. */
public final class FindStationPresenter implements FindStationOutputBoundary {
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("MMMM d, uuuu", Locale.CANADA);
    private final FindStationViewModel viewModel;

    public FindStationPresenter(FindStationViewModel viewModel) {
        this.viewModel = viewModel;
    }

    @Override
    public void presentMatches(List<FindStationOutputData> matches) {
        List<FindStationState.Match> lines = new ArrayList<>();
        for (FindStationOutputData match : matches) {
            lines.add(new FindStationState.Match(match.getId(), match.getName(), note(match.getListing()),
                    standing(match.getListing())));
        }
        show(new FindStationState(lines, null, ""));
    }

    @Override
    public void presentStation(FindStationOutputData station) {
        String detail = "From the TTC's station listing, checked " + DAY.format(station.getCheckedOn()) + ". "
                + "A listing describes the station as a whole. It does not promise that every entrance is "
                + "step-free or that an elevator is working today.";
        show(new FindStationState(List.of(), new FindStationState.Card(station.getId(), station.getName(),
                standing(station.getListing()), status(station.getListing()), detail, station.getSource(),
                station.getLatitude(), station.getLongitude()), ""));
    }

    @Override
    public void presentNothing() {
        show(FindStationState.empty());
    }

    @Override
    public void presentFailure(String message) {
        show(new FindStationState(List.of(), null, message));
    }

    private void show(FindStationState state) {
        viewModel.setState(state);
        viewModel.firePropertyChanged();
    }

    private static FindStationState.Standing standing(FindStationOutputData.Listing listing) {
        switch (listing) {
            case ACCESSIBLE: return FindStationState.Standing.ACCESSIBLE;
            case LIMITED: return FindStationState.Standing.LIMITED;
            default: return FindStationState.Standing.UNCONFIRMED;
        }
    }

    private static String note(FindStationOutputData.Listing listing) {
        switch (listing) {
            case ACCESSIBLE: return "Accessible";
            case LIMITED: return "Limited access";
            default: return "Not confirmed";
        }
    }

    private static String status(FindStationOutputData.Listing listing) {
        switch (listing) {
            case ACCESSIBLE: return "Listed as accessible";
            case LIMITED: return "Listed with limited accessibility";
            default: return "Accessibility not confirmed";
        }
    }
}
