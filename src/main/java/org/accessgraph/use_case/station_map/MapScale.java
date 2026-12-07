package org.accessgraph.use_case.station_map;

import java.util.Locale;
import java.util.Set;

/**
 * What a scale bar on the map shows: a round distance, and how long a bar stands for it at the map's current
 * zoom. The distance is the largest round one whose bar still fits in the room given.
 */
public final class MapScale {
    private static final double METRES_PER_FOOT = 0.3048;
    private static final double METRES_PER_MILE = 1609.344;
    /** Below a quarter of a mile, distances are given in feet. */
    private static final double[] MILES = {0.25, 0.5, 1, 2, 5, 10, 20, 50, 100, 200, 500, 1000, 2000, 5000};
    /** The few countries whose road distances are signed in miles. */
    private static final Set<String> MILE_COUNTRIES = Set.of("US", "GB", "LR", "MM");
    private final String label;
    private final double metres;
    private final double pixels;

    private MapScale(String label, double metres, double pixels) {
        this.label = label;
        this.metres = metres;
        this.pixels = pixels;
    }

    /**
     * Chooses a round distance for the scale bar that fits in the given room.
     *
     * @param metresPerPixel how much ground one pixel of the map covers
     * @param longestPixels  the longest the bar may be
     * @param miles          whether to measure in feet and miles instead of metres and kilometres
     */
    public static MapScale fitting(double metresPerPixel, double longestPixels, boolean miles) {
        if (!(metresPerPixel > 0) || !(longestPixels > 0)) {
            throw new IllegalArgumentException("A scale needs a map scale and room for its bar.");
        }
        double most = metresPerPixel * longestPixels;
        if (!miles) {
            double metres = round(most);
            String label = metres < 1000 ? whole(metres) + " m" : whole(metres / 1000) + " km";
            return new MapScale(label, metres, metres / metresPerPixel);
        }
        if (most < MILES[0] * METRES_PER_MILE) {
            double feet = round(most / METRES_PER_FOOT);
            return new MapScale(whole(feet) + " ft", feet * METRES_PER_FOOT, feet * METRES_PER_FOOT / metresPerPixel);
        }
        double chosen = MILES[0];
        for (double candidate : MILES) {
            if (candidate * METRES_PER_MILE <= most) {
                chosen = candidate;
            }
        }
        String label = (chosen < 1 ? String.format(Locale.ROOT, "%s", chosen) : whole(chosen)) + " mi";
        return new MapScale(label, chosen * METRES_PER_MILE, chosen * METRES_PER_MILE / metresPerPixel);
    }

    /** Whether distances are usually given in miles where this locale is from. */
    public static boolean usesMiles(Locale locale) {
        return MILE_COUNTRIES.contains(locale.getCountry());
    }

    /** The distance in words, such as "500 m" or "2 km". */
    public String getLabel() {
        return label;
    }

    public double getMetres() {
        return metres;
    }

    /** The length of the bar that stands for the distance. */
    public double getPixels() {
        return pixels;
    }

    /** The largest of 1, 2 or 5 times a power of ten that is no more than {@code most}, and at least 1. */
    private static double round(double most) {
        double power = Math.pow(10, Math.floor(Math.log10(Math.max(1, most))));
        double leading = most / power;
        return (leading >= 5 ? 5 : leading >= 2 ? 2 : 1) * power;
    }

    private static String whole(double value) {
        return Long.toString(Math.round(value));
    }
}
