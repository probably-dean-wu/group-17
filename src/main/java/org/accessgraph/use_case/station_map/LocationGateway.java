package org.accessgraph.use_case.station_map;

import java.io.IOException;
import java.net.URI;
import org.accessgraph.entity.GeoPosition;

/**
 * The device's position, as the operating system's own location service reports it. Whether an application
 * may know the position is the user's choice in the system's settings. Callbacks may arrive off the Swing
 * thread.
 */
public interface LocationGateway {
    /**
     * Why no position is coming: the system's settings forbid it, the system has none to give for now, or the
     * location service ended by itself.
     */
    enum Failure { PERMISSION_DENIED, UNAVAILABLE, TIMEOUT, STOPPED }

    /** Told about each new device position, or why there is none. */
    interface Listener {
        void onPosition(GeoPosition position);

        void onFailure(Failure failure);
    }

    /** Starts asking the operating system for the device's position, until {@link #stop()} is called. */
    void start(Listener listener) throws IOException;

    void stop();

    /** The page of the system's settings where location is turned on for applications, or null if unknown. */
    default URI settings() {
        return null;
    }
}
