package org.accessgraph.view;

import java.net.URI;
import org.accessgraph.interface_adapter.TileGateway;
import org.accessgraph.interface_adapter.VectorTileGateway;

/**
 * Where the map comes from. It is either drawn by this application from raw map data, or shown from
 * ready-made tile pictures.
 */
public final class MapTiles {
    private static final URI LICENCE = URI.create("https://www.openstreetmap.org/copyright");
    final TileGateway images;
    final VectorTileGateway data;
    /** The credit the map's licence asks to be shown with it. */
    final String credit;
    final URI creditLink;

    private MapTiles(TileGateway images, VectorTileGateway data, String credit) {
        this.images = images;
        this.data = data;
        this.credit = credit;
        this.creditLink = LICENCE;
    }

    /** A map drawn here from raw map data, in this application's own quiet style. */
    public static MapTiles drawn(VectorTileGateway data) {
        return new MapTiles(null, data, "OpenFreeMap © OpenMapTiles Data from OpenStreetMap");
    }

    /** A map made of the standard OpenStreetMap tile pictures. */
    public static MapTiles images(TileGateway images) {
        return new MapTiles(images, null, "© OpenStreetMap contributors");
    }
}
