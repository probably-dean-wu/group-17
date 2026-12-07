package org.accessgraph.interface_adapter.street_route;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Executor;
import org.accessgraph.interface_adapter.plan_route.PlanRouteState;
import org.accessgraph.interface_adapter.plan_route.PlanRouteViewModel;
import org.accessgraph.use_case.street_route.StreetRouteOutputBoundary;
import org.accessgraph.use_case.street_route.StreetRouteOutputData;
import org.accessgraph.use_case.street_route.TravelMode;

/**
 * Words a walking or driving route for the route planner. It writes to the planner's own view model, so the
 * result appears where a transit journey would, and is drawn on the map the same way. The use case runs off
 * the UI thread, so every change to the view model is passed through {@code ui}.
 */
public final class StreetRoutePresenter implements StreetRouteOutputBoundary {
    /** Where a mistake in the street map can be reported, which the routing service asks to be offered. */
    static final URI FIX_THE_MAP = URI.create("https://www.openstreetmap.org/fixthemap");
    private final PlanRouteViewModel viewModel;
    private final Executor ui;

    public StreetRoutePresenter(PlanRouteViewModel viewModel, Executor ui) {
        this.viewModel = viewModel;
        this.ui = ui;
    }

    @Override
    public void prepareWaitingView(TravelMode mode) {
        show(new PlanRouteState(mode == TravelMode.WALK ? "Finding a walking route…" : "Finding a driving route…",
                List.of(), ""));
    }

    @Override
    public void prepareSuccessView(StreetRouteOutputData data) {
        boolean walking = data.getMode() == TravelMode.WALK;
        long minutes = Math.max(1, Math.round(data.getSeconds() / 60));
        final String summary = "About " + minutes + " min · " + distance(data.getMetres()) + (walking ? " on foot"
                : " by car");
        List<String> steps = new ArrayList<>();
        steps.add((walking ? "Walk from " : "Drive from ") + data.getOriginName());
        steps.add("Arrive at " + data.getDestinationName());
        steps.add("");
        if (walking) {
            steps.add("This route follows streets and paths. It is not checked for stairs, curbs or slopes, so it "
                    + "may not be step-free.");
        } else {
            steps.add("The time is an estimate that takes no account of traffic or parking.");
        }
        steps.add("Street routing by the FOSSGIS routing service, from OpenStreetMap data.");

        List<PlanRouteState.Point> path = new ArrayList<>();
        int last = data.getLatitudes().size() - 1;
        for (int index = 0; index <= last; index++) {
            // Only the two ends are stops; the points between them just give the route its shape.
            String name = index == 0 ? data.getOriginName() : index == last ? data.getDestinationName() : "";
            path.add(new PlanRouteState.Point(data.getLatitudes().get(index), data.getLongitudes().get(index), name));
        }
        show(new PlanRouteState(summary, steps, "", path, "Report a problem with the street map", FIX_THE_MAP));
    }

    @Override
    public void prepareFailView(String errorMessage) {
        show(new PlanRouteState("", List.of(), errorMessage));
    }

    private void show(PlanRouteState state) {
        ui.execute(() -> {
            viewModel.setState(state);
            viewModel.firePropertyChanged();
        });
    }

    /** Short distances in metres to the nearest ten, longer ones in kilometres to one decimal place. */
    private static String distance(double metres) {
        if (metres < 1000) {
            return Math.max(10, Math.round(metres / 10) * 10) + " m";
        }
        return String.format(Locale.ROOT, "%.1f km", metres / 1000);
    }
}
