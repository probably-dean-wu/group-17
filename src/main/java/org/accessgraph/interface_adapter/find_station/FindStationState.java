package org.accessgraph.interface_adapter.find_station;

import java.net.URI;
import java.util.List;

/** What the station search shows: the stations matching what was typed, and the station opened, if any. */
public final class FindStationState {
    /** How a station stands with the TTC's accessibility listing, which decides the colour it is shown in. */
    public enum Standing { ACCESSIBLE, LIMITED, UNCONFIRMED }

    /** One line of the list of matches. */
    public static final class Match {
        private final String id;
        private final String name;
        private final String note;
        private final Standing standing;

        /** Creates one station found by a search. */
        public Match(String id, String name, String note, Standing standing) {
            this.id = id;
            this.name = name;
            this.note = note;
            this.standing = standing;
        }

        public String getId() {
            return id;
        }

        public String getName() {
            return name;
        }

        /** A few words on the station's accessibility. */
        public String getNote() {
            return note;
        }

        public Standing getStanding() {
            return standing;
        }
    }

    /** Everything shown about the station that is open. */
    public static final class Card {
        private final String id;
        private final String name;
        private final Standing standing;
        private final String status;
        private final String detail;
        private final URI source;
        private final double latitude;
        private final double longitude;

        /** Creates the card that describes one station and its accessibility. */
        public Card(String id, String name, Standing standing, String status, String detail, URI source,
                    double latitude, double longitude) {
            this.id = id;
            this.name = name;
            this.standing = standing;
            this.status = status;
            this.detail = detail;
            this.source = source;
            this.latitude = latitude;
            this.longitude = longitude;
        }

        public String getId() {
            return id;
        }

        public String getName() {
            return name;
        }

        public Standing getStanding() {
            return standing;
        }

        /** The station's accessibility in a few words. */
        public String getStatus() {
            return status;
        }

        /** Where that comes from, when it was checked, and what it does not promise. */
        public String getDetail() {
            return detail;
        }

        /** The TTC's own page for the station. */
        public URI getSource() {
            return source;
        }

        public double getLatitude() {
            return latitude;
        }

        public double getLongitude() {
            return longitude;
        }
    }

    private final List<Match> matches;
    private final Card card;
    private final String message;

    /** Creates the state with the stations found, the open card and any message. */
    public FindStationState(List<Match> matches, Card card, String message) {
        this.matches = List.copyOf(matches);
        this.card = card;
        this.message = message;
    }

    public static FindStationState empty() {
        return new FindStationState(List.of(), null, "");
    }

    public List<Match> getMatches() {
        return matches;
    }

    /** The open station, or null when none is open. */
    public Card getCard() {
        return card;
    }

    /** Something to tell the passenger, such as that nothing matched; empty when there is nothing to say. */
    public String getMessage() {
        return message;
    }
}
