package org.accessgraph.interface_adapter.find_station;

import java.beans.PropertyChangeListener;
import java.beans.PropertyChangeSupport;

/** Holds the state for the station search and notifies its views of changes (Observer pattern). */
public final class FindStationViewModel {
    public static final String STATE_PROPERTY = "state";
    private final PropertyChangeSupport support = new PropertyChangeSupport(this);
    private FindStationState state = FindStationState.empty();

    public FindStationState getState() {
        return state;
    }

    public void setState(FindStationState state) {
        this.state = state;
    }

    public void firePropertyChanged() {
        support.firePropertyChange(STATE_PROPERTY, null, state);
    }

    public void addPropertyChangeListener(PropertyChangeListener listener) {
        support.addPropertyChangeListener(listener);
    }
}
