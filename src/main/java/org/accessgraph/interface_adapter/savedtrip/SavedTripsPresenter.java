
package org.accessgraph.interface_adapter.savedtrip;

import org.accessgraph.entity.RouteSnapshot;
import org.accessgraph.entity.SavedTrip;
import org.accessgraph.use_case.plan_route.PlanRouteInputData;
import org.accessgraph.use_case.plan_route.TransitRouteSearch;
import org.accessgraph.use_case.savedtrip.SavedTripsOutputBoundary;
import org.accessgraph.use_case.savedtrip.SavedTripsOutputData;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;

/** Translates route-comparison results to plain Swing text. */
public final class SavedTripsPresenter implements SavedTripsOutputBoundary {
    private final SavedTripsViewModel viewModel;
    private final BiConsumer<PlanRouteInputData, TransitRouteSearch.Result> showLoadedRoute;

    /** Connects the comparison view and the planner output for an explicit load. */
    public SavedTripsPresenter(SavedTripsViewModel viewModel,
                               BiConsumer<PlanRouteInputData, TransitRouteSearch.Result> showLoadedRoute) {
        this.viewModel = viewModel;
        this.showLoadedRoute = showLoadedRoute;
    }

    @Override
    public void prepareLoadedView(SavedTripsOutputData data, TransitRouteSearch.Result route) {
        prepareSuccessView(data);
        SavedTrip trip = data.getSelected();
        showLoadedRoute.accept(new PlanRouteInputData(trip.getOriginId(), trip.getDestinationId()), route);
    }

    @Override
    public void prepareSuccessView(SavedTripsOutputData data) {
        List<SavedTripsState.TripChoice> choices = new ArrayList<>();

        for (SavedTrip trip : data.getTrips()) {
            choices.add(new SavedTripsState.TripChoice(
                    trip.getId(),
                    trip.getName() + " ("
                            + trip.getOriginId() + " → "
                            + trip.getDestinationId() + ")"));
        }

        SavedTrip selected = data.getSelected();

        String details = selected == null
                ? "Select a trip, then choose Load / compare."
                : formatComparison(data);

        viewModel.setState(new SavedTripsState(
                choices,
                selected == null ? null : selected.getId(),
                details,
                data.getNotice(),
                ""));

        viewModel.firePropertyChanged();
    }

    @Override
    public void prepareFailView(String message) {
        viewModel.setState(
                viewModel.getState().withError(message));

        viewModel.firePropertyChanged();
    }

    private static String formatComparison(SavedTripsOutputData data) {
        RouteSnapshot old =
                data.getSelected().getPreviousRoute();

        RouteSnapshot now = data.getCurrentRoute();

        List<String> details = new ArrayList<>();

        details.add("Trip: " + data.getSelected().getName());
        details.add("");

        // Display the route originally saved by the passenger.
        if (old == null) {
            details.add(
                    "SAVED ROUTE: No route was available when this trip was saved.");
        } else {
            details.add("SAVED ROUTE (at time of saving) — "
                    + (data.isPreviousFeasible()
                    ? "STILL FEASIBLE"
                    : "NO LONGER FEASIBLE"));

            details.add(routeSummary(
                    old, data.getPreviousStationNames()));
        }

        details.add("");

        // Display the newly calculated route.
        details.add("CURRENT ROUTE — recalculated now");

        if (now == null) {
            details.add(
                    "No feasible route with the current profile and disruptions.");
        } else {
            details.add("FEASIBLE under current conditions");

            details.add(routeSummary(
                    now, data.getCurrentStationNames()));
        }

        // Compare both routes when both exist.
        if (old != null && now != null) {
            details.add("");

            int delta =
                    now.getTotalMinutes() - old.getTotalMinutes();

            int transferDelta =
                    now.getTransfers() - old.getTransfers();

            details.add("COMPARISON (current minus saved)");

            details.add("Travel time: " + signed(delta) + " min"
                    + (delta == 0
                    ? " (unchanged)"
                    : delta > 0 ? " (slower)" : " (faster)"));

            details.add("Transfers: " + signed(transferDelta)
                    + (transferDelta == 0
                    ? " (unchanged)"
                    : transferDelta > 0 ? " (more)" : " (fewer)"));

            boolean same =
                    old.getStationIds().equals(now.getStationIds())
                            && old.getLegLines().equals(now.getLegLines());

            details.add(same
                    ? "Station sequence and lines are unchanged."
                    : "Station sequence or lines have changed.");

        } else {
            details.add("");

            details.add(
                    "COMPARISON: Travel time and transfer differences require both routes.");
        }

        return String.join("\n", details);
    }

    private static String routeSummary(
            RouteSnapshot route, List<String> names) {

        return "About " + route.getTotalMinutes() + " min · "
                + route.getTransfers()
                + (route.getTransfers() == 1
                ? " transfer" : " transfers")
                + "\nStations: " + String.join(" → ", names)
                + "\nLines: " + String.join(" → ", route.getLegLines());
    }

    private static String signed(int amount) {
        return amount > 0
                ? "+" + amount
                : Integer.toString(amount);
    }
}
