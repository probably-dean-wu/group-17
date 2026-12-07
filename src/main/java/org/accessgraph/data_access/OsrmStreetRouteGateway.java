package org.accessgraph.data_access;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.accessgraph.entity.StreetRoute;
import org.accessgraph.use_case.street_route.StreetRouteGateway;
import org.accessgraph.use_case.street_route.TravelMode;

/**
 * Asks the FOSSGIS routing service, which runs the OSRM routing engine over OpenStreetMap data, for a walking
 * or driving route. The service is free to use within its policy: an identified client, at most one request a
 * second and no bulk use, with credit to OpenStreetMap and a way to report map errors shown to the user.
 */
public final class OsrmStreetRouteGateway implements StreetRouteGateway {
    private static final String USER_AGENT = "AccessGraph/1.0 (+https://github.com/probably-dean-wu/group-17)";
    private static final String DEFAULT_SERVICE = "https://routing.openstreetmap.de";
    private static final long MILLIS_BETWEEN_REQUESTS = 1000;
    private static final Pattern CODE = Pattern.compile("\"code\"\\s*:\\s*\"([^\"]*)\"");
    private static final Pattern GEOMETRY = Pattern.compile("\"geometry\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"");
    private static final Pattern DURATION = Pattern.compile("\"duration\"\\s*:\\s*([0-9.eE+-]+)");
    private static final Pattern DISTANCE = Pattern.compile("\"distance\"\\s*:\\s*([0-9.eE+-]+)");
    private final HttpClient client;
    private final URI service;
    private final long millisBetweenRequests;
    private long lastRequest;

    public OsrmStreetRouteGateway(HttpClient client) {
        this(client, URI.create(System.getProperty("accessgraph.routing.url", DEFAULT_SERVICE)),
                MILLIS_BETWEEN_REQUESTS);
    }

    OsrmStreetRouteGateway(HttpClient client, URI service, long millisBetweenRequests) {
        this.client = client;
        this.service = service;
        this.millisBetweenRequests = millisBetweenRequests;
    }

    @Override
    public synchronized StreetRoute route(TravelMode mode, double fromLatitude, double fromLongitude,
                                          double toLatitude, double toLongitude)
            throws IOException, InterruptedException {
        // The service serves each way of travelling from its own address, with its own name for it.
        String profile = mode == TravelMode.WALK ? "routed-foot/route/v1/foot/" : "routed-car/route/v1/driving/";
        String places = String.format(Locale.ROOT, "%.6f,%.6f;%.6f,%.6f", fromLongitude, fromLatitude, toLongitude,
                toLatitude);
        URI uri = URI.create(service.toString().replaceAll("/+$", "") + "/" + profile + places
                + "?overview=full&geometries=polyline6&steps=false&alternatives=false");
        long wait = lastRequest + millisBetweenRequests - System.currentTimeMillis();
        if (wait > 0) {
            Thread.sleep(wait);
        }
        lastRequest = System.currentTimeMillis();
        HttpResponse<String> response;
        try {
            response = client.send(HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(12))
                    .header("User-Agent", USER_AGENT).header("Accept", "application/json").build(),
                    HttpResponse.BodyHandlers.ofString());
        } catch (IOException exception) {
            throw new IOException("The street-routing service could not be reached. "
                    + "Check your connection and try again.", exception);
        }
        String body = response.body();
        Matcher code = CODE.matcher(body);
        String answer = code.find() ? code.group(1) : "";
        if (answer.equals("NoRoute") || answer.equals("NoSegment")) {
            throw new IOException("There is no street route between those stations.");
        }
        if (response.statusCode() != 200 || !answer.equals("Ok")) {
            throw new IOException("The street-routing service returned HTTP " + response.statusCode()
                    + ". Try again later.");
        }
        Matcher geometry = GEOMETRY.matcher(body);
        Matcher duration = DURATION.matcher(body);
        Matcher distance = DISTANCE.matcher(body);
        if (!geometry.find() || !duration.find() || !distance.find()) {
            throw new IOException("The street-routing service sent a route that could not be read.");
        }
        List<Double> latitudes = new ArrayList<>();
        List<Double> longitudes = new ArrayList<>();
        decode(unescape(geometry.group(1)), latitudes, longitudes);
        try {
            return new StreetRoute(Double.parseDouble(distance.group(1)), Double.parseDouble(duration.group(1)),
                    latitudes, longitudes);
        } catch (IllegalArgumentException damaged) {
            throw new IOException("The street-routing service sent a route that could not be read.");
        }
    }

    /**
     * Unpacks a route's course from the compact text the service sends it as. Each coordinate is stored as its
     * change from the one before, in millionths of a degree, five bits to a character.
     */
    static void decode(String packed, List<Double> latitudes, List<Double> longitudes) {
        int index = 0;
        long latitude = 0;
        long longitude = 0;
        while (index < packed.length()) {
            long[] change = new long[2];
            for (int axis = 0; axis < 2; axis++) {
                long value = 0;
                int shift = 0;
                int piece;
                do {
                    if (index >= packed.length()) {
                        return;
                    }
                    piece = packed.charAt(index++) - 63;
                    value |= (long) (piece & 0x1F) << shift;
                    shift += 5;
                } while (piece >= 0x20);
                change[axis] = (value & 1) != 0 ? ~(value >> 1) : value >> 1;
            }
            latitude += change[0];
            longitude += change[1];
            latitudes.add(latitude / 1e6);
            longitudes.add(longitude / 1e6);
        }
    }

    /** Undoes the escaping of a piece of text taken from between quotes in JSON. */
    private static String unescape(String text) {
        if (text.indexOf('\\') < 0) {
            return text;
        }
        StringBuilder plain = new StringBuilder();
        for (int index = 0; index < text.length(); index++) {
            char letter = text.charAt(index);
            if (letter != '\\' || index + 1 >= text.length()) {
                plain.append(letter);
                continue;
            }
            char next = text.charAt(++index);
            if (next == 'u' && index + 4 < text.length()) {
                plain.append((char) Integer.parseInt(text.substring(index + 1, index + 5), 16));
                index += 4;
            } else {
                plain.append(next);
            }
        }
        return plain.toString();
    }
}
