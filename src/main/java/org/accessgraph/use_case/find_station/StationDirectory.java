package org.accessgraph.use_case.find_station;

import java.io.IOException;
import java.util.List;
import org.accessgraph.entity.Station;

/** Every station the application knows about, accessible or not. */
public interface StationDirectory {
    List<Station> stations() throws IOException;
}
