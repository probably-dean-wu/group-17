package org.accessgraph.use_case.plan_route;

import java.util.List;

/** The result of a successful search, as plain data the presenter can format. */
public final class PlanRouteOutputData {
    private final List<String> stationNames;
    private final List<String> legLines;
    private final int totalMinutes;
    private final int transfers;
    private final boolean stepFreeProfile;
    private final List<Double> latitudes;
    private final List<Double> longitudes;

    public PlanRouteOutputData(List<String> stationNames, List<String> legLines, int totalMinutes,
                               int transfers, boolean stepFreeProfile) {
        this(stationNames, legLines, totalMinutes, transfers, stepFreeProfile, List.of(), List.of());
    }

    /**
     * Creates the result with each station's position, so the journey can be drawn on a map.
     *
     * @param latitudes  where each station is, in the order of {@code stationNames}, so the journey can be
     *                   drawn on a map; empty when the positions are not known
     * @param longitudes as {@code latitudes}
     */
    public PlanRouteOutputData(List<String> stationNames, List<String> legLines, int totalMinutes,
                               int transfers, boolean stepFreeProfile, List<Double> latitudes,
                               List<Double> longitudes) {
        this.stationNames = List.copyOf(stationNames);
        this.legLines = List.copyOf(legLines);
        this.totalMinutes = totalMinutes;
        this.transfers = transfers;
        this.stepFreeProfile = stepFreeProfile;
        this.latitudes = List.copyOf(latitudes);
        this.longitudes = List.copyOf(longitudes);
    }

    public List<Double> getLatitudes() {
        return latitudes;
    }

    public List<Double> getLongitudes() {
        return longitudes;
    }

    public List<String> getStationNames() {
        return stationNames;
    }

    public List<String> getLegLines() {
        return legLines;
    }

    public int getTotalMinutes() {
        return totalMinutes;
    }

    public int getTransfers() {
        return transfers;
    }

    public boolean isStepFreeProfile() {
        return stepFreeProfile;
    }
}
