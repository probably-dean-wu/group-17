package org.accessgraph.data_access;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.GZIPInputStream;
import org.accessgraph.interface_adapter.VectorTile;
import org.accessgraph.interface_adapter.VectorTileGateway;

/**
 * Downloads raw map data from OpenFreeMap, which publishes OpenStreetMap data as vector tiles in the
 * OpenMapTiles layout, and keeps it in a disk cache. The service's index names the address of the current
 * weekly data set, so the index is read once before the first tile.
 */
public final class OpenFreeMapGateway implements VectorTileGateway {
    private static final String USER_AGENT = "AccessGraph/1.0 (+https://github.com/probably-dean-wu/group-17)";
    private static final String DEFAULT_INDEX = "https://tiles.openfreemap.org/planet";
    private static final Pattern TILE_ADDRESS = Pattern.compile("\"tiles\"\\s*:\\s*\\[\\s*\"([^\"]+)\"");
    /** A tile of a dense city centre is about half a megabyte; anything far larger is not a tile. */
    private static final int MAX_BYTES = 4 * 1024 * 1024;
    /** The data set is rebuilt weekly, so a saved tile is checked again after two weeks at most. */
    private static final long REFRESH_SECONDS = TimeUnit.DAYS.toSeconds(14);
    private final HttpClient client;
    private final URI index;
    private final MapTileCache cache;
    private String address;

    public OpenFreeMapGateway(HttpClient client) {
        this(client, URI.create(System.getProperty("accessgraph.map.url", DEFAULT_INDEX)),
                Path.of(System.getProperty("user.home"), ".accessgraph", "map"));
    }

    OpenFreeMapGateway(HttpClient client, URI index, Path cacheDirectory) {
        this.client = client;
        this.index = index;
        this.cache = new MapTileCache(cacheDirectory.resolve(UUID.nameUUIDFromBytes(
                index.toString().getBytes(StandardCharsets.UTF_8)).toString()), MAX_BYTES, REFRESH_SECONDS);
    }

    @Override
    public VectorTile tile(int zoom, int x, int y) throws IOException, InterruptedException {
        if (zoom < 0 || zoom > VectorTile.MAX_ZOOM || x < 0 || y < 0 || x >= 1 << zoom || y >= 1 << zoom) {
            throw new IllegalArgumentException("Tile outside the map.");
        }
        String cacheKey = zoom + "-" + x + "-" + y + ".tile";
        MapTileCache.Entry saved = cache.read(cacheKey);
        VectorTile savedTile = null;
        if (saved != null) {
            try {
                savedTile = decode(saved.image);
                if (saved.isFresh()) {
                    return savedTile;
                }
            } catch (IOException ignored) {
                saved = null;
            }
        }
        try {
            URI uri = URI.create(address().replace("{z}", Integer.toString(zoom))
                    .replace("{x}", Integer.toString(x)).replace("{y}", Integer.toString(y)));
            HttpRequest.Builder request = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(10))
                    .header("User-Agent", USER_AGENT).header("Accept-Encoding", "gzip");
            if (saved != null) {
                if (!saved.etag.isEmpty()) {
                    request.header("If-None-Match", saved.etag);
                }
                if (!saved.lastModified.isEmpty()) {
                    request.header("If-Modified-Since", saved.lastModified);
                }
            }
            HttpResponse<byte[]> response = download(request.build());
            if (response.statusCode() == 304 && saved != null) {
                cache.store(cacheKey, response.headers(), saved.image, saved);
                return savedTile;
            }
            if (response.statusCode() != 200) {
                throw new IOException("The map service returned HTTP " + response.statusCode() + ". Try again later.");
            }
            VectorTile tile = decode(response.body());
            cache.store(cacheKey, response.headers(), response.body(), null);
            return tile;
        } catch (IOException exception) {
            // Map data from an earlier week is better than a blank square while offline.
            if (savedTile != null) {
                return savedTile;
            }
            throw exception;
        }
    }

    /** The address pattern of the current data set, with {z}, {x} and {y} standing for the tile. */
    private synchronized String address() throws IOException, InterruptedException {
        if (address == null) {
            HttpResponse<byte[]> response = download(HttpRequest.newBuilder(index).timeout(Duration.ofSeconds(10))
                    .header("User-Agent", USER_AGENT).build());
            Matcher found = TILE_ADDRESS.matcher(new String(response.body(), StandardCharsets.UTF_8));
            if (response.statusCode() != 200 || !found.find()) {
                throw new IOException("The map service did not say where its map data is. Try again later.");
            }
            address = found.group(1);
        }
        return address;
    }

    /** Tiles arrive, and are saved, compressed. */
    private static VectorTile decode(byte[] bytes) throws IOException {
        if (bytes.length == 0 || bytes.length > MAX_BYTES) {
            throw new IOException("The map service returned map data with an unexpected size.");
        }
        byte[] plain = bytes;
        if (bytes.length > 2 && (bytes[0] & 0xFF) == 0x1F && (bytes[1] & 0xFF) == 0x8B) {
            try (GZIPInputStream unpacked = new GZIPInputStream(new ByteArrayInputStream(bytes))) {
                plain = unpacked.readNBytes(MAX_BYTES + 1);
            }
            if (plain.length > MAX_BYTES) {
                throw new IOException("The map service returned too much map data.");
            }
        }
        return VectorTileDecoder.decode(plain);
    }

    private HttpResponse<byte[]> download(HttpRequest request) throws IOException, InterruptedException {
        CompletableFuture<HttpResponse<byte[]>> pending = client.sendAsync(request,
                HttpResponse.BodyHandlers.ofByteArray());
        try {
            return pending.get(10, TimeUnit.SECONDS);
        } catch (TimeoutException exception) {
            pending.cancel(true);
            throw new IOException("The map service timed out. Check your connection and try again.");
        } catch (InterruptedException exception) {
            pending.cancel(true);
            throw exception;
        } catch (ExecutionException exception) {
            throw new IOException("The map service could not be reached. Check your connection and try again.",
                    exception.getCause());
        }
    }
}
