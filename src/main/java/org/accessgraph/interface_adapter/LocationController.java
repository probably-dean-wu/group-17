package org.accessgraph.interface_adapter;

import java.io.IOException;
import java.time.Clock;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
import org.accessgraph.entity.GeoPosition;
import org.accessgraph.use_case.station_map.LocationGateway;
import org.accessgraph.use_case.station_map.MapSession;

/** Translates what the system's location service reports into map-session updates. Call on the UI thread. */
public final class LocationController {
    /**
     * OFF: not asked for. WAITING: asked, no position yet. SHARING: a position is shown. DENIED: the system's
     * settings do not let applications know the position. UNAVAILABLE: the system has no fresh position.
     * ERROR: the system's location service could not be used at all.
     */
    public enum Status { OFF, WAITING, SHARING, DENIED, UNAVAILABLE, ERROR }

    private final MapSession session;
    private final LocationGateway locations;
    private final Clock clock;
    private final Executor dispatch;
    private final Runnable mapChanged;
    private final Consumer<Status> showStatus;
    private boolean started;
    private long generation;

    /** Creates the controller that keeps the map's device position up to date. */
    public LocationController(MapSession session, LocationGateway locations, Clock clock, Executor dispatch,
                              Runnable mapChanged, Consumer<Status> showStatus) {
        this.session = session;
        this.locations = locations;
        this.clock = clock;
        this.dispatch = dispatch;
        this.mapChanged = mapChanged;
        this.showStatus = showStatus;
    }

    /** Centers the map on the device. With no fresh position to hand, the system is asked for one. */
    public void locate() {
        if (session.recenter(clock.instant())) {
            mapChanged.run();
            return;
        }
        session.centerOnNextFix();
        // Asking again from scratch makes the system look for the device afresh.
        if (started) {
            locations.stop();
        }
        long current = ++generation;
        started = true;
        try {
            locations.start(new LocationGateway.Listener() {
                @Override public void onPosition(GeoPosition fix) {
                    dispatch.execute(() -> {
                        if (current != generation || !fix.isRecent(clock.instant())) {
                            return;
                        }
                        if (session.accept(fix, clock.instant())) {
                            mapChanged.run();
                        }
                        showStatus.accept(Status.SHARING);
                    });
                }

                @Override public void onFailure(LocationGateway.Failure failure) {
                    dispatch.execute(() -> {
                        if (current == generation) {
                            fail(failure);
                        }
                    });
                }
            });
            showStatus.accept(Status.WAITING);
        } catch (IOException exception) {
            stop(Status.ERROR);
        }
    }

    /** Forgets the device position once it is too old to show, and says so. */
    public void expire() {
        if (session.expire(clock.instant())) {
            mapChanged.run();
            showStatus.accept(Status.UNAVAILABLE);
        }
    }

    public void stop() {
        stop(Status.OFF);
    }

    private void fail(LocationGateway.Failure failure) {
        switch (failure) {
            case PERMISSION_DENIED:
                stop(Status.DENIED);
                break;
            case STOPPED:
                stop(Status.ERROR);
                break;
            default:
                if (session.clearPosition()) {
                    mapChanged.run();
                }
                showStatus.accept(Status.UNAVAILABLE);
        }
    }

    private void stop(Status status) {
        generation++;
        if (started) {
            started = false;
            locations.stop();
        }
        if (session.clearPosition()) {
            mapChanged.run();
        }
        showStatus.accept(status);
    }
}
