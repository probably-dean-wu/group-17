package org.accessgraph.interface_adapter;

import java.io.IOException;
import java.net.URI;

/** Opens a link outside the app, such as a station's TTC page. */
@FunctionalInterface
public interface BrowserGateway {
    void open(URI uri) throws IOException;
}
