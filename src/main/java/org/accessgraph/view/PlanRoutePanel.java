package org.accessgraph.view;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import javax.accessibility.AccessibleContext;
import javax.accessibility.AccessibleRole;
import javax.swing.BorderFactory;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextArea;
import org.accessgraph.interface_adapter.BrowserGateway;
import org.accessgraph.interface_adapter.manage_profile.ManageProfileViewModel;
import org.accessgraph.interface_adapter.plan_route.PlanRouteController;
import org.accessgraph.interface_adapter.plan_route.PlanRouteState;
import org.accessgraph.interface_adapter.plan_route.PlanRouteViewModel;
import org.accessgraph.interface_adapter.street_route.StreetRouteController;

/** Lets the passenger pick two stations and shows the planned route. */
public final class PlanRoutePanel extends JPanel {
    private final JComboBox<StationChoice> origin;
    private final JComboBox<StationChoice> destination;
    private final JLabel activeProfile = Ui.label("", 14, true);
    private final GlassButton editProfile = new GlassButton("Edit profile", GlassButton.Kind.PLAIN);
    private final JLabel time = Ui.label(" ", 24, true);
    private final JLabel summary = Ui.label(" ", 13, false);
    private final JTextArea error = Ui.prose();
    private final Steps steps = new Steps();
    private final JTextArea notes = Ui.prose();
    private final Card result = new Card();
    private final GlassButton link = new GlassButton("", GlassButton.Kind.PLAIN).height(24).padding(2);
    private final PlanRouteController controller;
    /** Finds walking and driving routes; null when only transit journeys can be planned. */
    private final StreetRouteController streets;
    private static final int TRANSIT = 0;
    private static final int WALK = 1;
    /** How to travel: by transit, on foot or by car, in the order of the control that chooses between them. */
    private int mode = TRANSIT;

    /** A station shown in the drop-downs: the id is sent to the controller, the name is displayed. */
    public static final class StationChoice {
        private final String id;
        private final String name;

        public StationChoice(String id, String name) {
            this.id = id;
            this.name = name;
        }

        @Override
        public String toString() {
            return name;
        }
    }

    public PlanRoutePanel(List<StationChoice> stations, PlanRouteController controller,
                          PlanRouteViewModel viewModel) {
        this(stations, controller, viewModel, null, null);
    }

    /**
     * Same as above, with a choice between travelling by transit, on foot and by car.
     *
     * @param streets finds the walking and driving routes
     * @param browser opens a link offered with a result, such as where to report a mistake in the street map
     */
    public PlanRoutePanel(List<StationChoice> stations, PlanRouteController controller,
                          PlanRouteViewModel viewModel, StreetRouteController streets, BrowserGateway browser) {
        super(new BorderLayout());
        this.controller = controller;
        this.streets = streets;
        setOpaque(false);
        origin = GlassCombo.wide(new JComboBox<>(stations.toArray(new StationChoice[0])));
        destination = GlassCombo.wide(new JComboBox<>(stations.toArray(new StationChoice[0])));
        GlassButton search = new GlassButton("Find route", GlassButton.Kind.TINT);
        search.addActionListener(event -> find());

        Card places = new Card();
        places.add(Ui.row("From", origin, 40));
        places.add(Ui.hairline());
        places.add(Ui.row("To", destination, 40));

        time.setFont(Ui.display(24));
        time.setBorder(BorderFactory.createEmptyBorder(14, 14, 0, 14));
        summary.setForeground(Ui.MUTED);
        summary.setBorder(BorderFactory.createEmptyBorder(2, 14, 12, 14));
        error.setForeground(Ui.ERROR);
        error.setBorder(BorderFactory.createEmptyBorder(0, 14, 0, 14));
        error.getAccessibleContext().setAccessibleName("Route planning problem");
        error.setVisible(false);
        result.add(time);
        result.add(summary);
        result.add(Ui.hairline());
        result.add(steps);
        result.add(Ui.hairline());
        result.add(notes);
        link.setFont(Ui.font(12, false));
        link.setVisible(false);
        link.addActionListener(event -> {
            try {
                if (browser != null && viewModel.getState().getLink() != null) {
                    browser.open(viewModel.getState().getLink());
                }
            } catch (IOException exception) {
                error.setText("The link could not be opened.");
                error.setVisible(true);
            }
        });
        Row links = new Row(0);
        links.add(link);
        Stack below = new Stack(0, 0, 10, 12, 10);
        below.add(links);
        result.add(below);
        result.setVisible(false);

        Stack content = new Stack(14, 18, 16, 22, 16);
        content.add(Ui.title("Plan an accessible route"));
        if (streets != null) {
            // Changing how to travel finds the new route straight away once a journey is on show.
            Segmented modes = new Segmented(chosen -> {
                mode = chosen;
                if (result.isVisible()) {
                    find();
                }
            });
            modes.addSegment("Transit");
            modes.addSegment("Walk");
            modes.addSegment("Drive");
            modes.getAccessibleContext().setAccessibleName("How to travel");
            content.add(modes);
        }
        content.add(places);
        activeProfile.setVisible(false);
        editProfile.setVisible(false);
        content.add(activeProfile);
        content.add(editProfile);
        content.add(search);
        content.add(error);
        content.add(result);
        add(Ui.scroll(content), BorderLayout.CENTER);

        viewModel.addPropertyChangeListener(event -> show(viewModel.getState()));
    }

    /** Looks for a route between the chosen stations, by whichever way of travelling is selected. */
    private void find() {
        if (mode == TRANSIT || streets == null) {
            controller.execute(selectedId(origin), selectedId(destination));
        } else if (mode == WALK) {
            streets.walk(selectedId(origin), selectedId(destination));
        } else {
            streets.drive(selectedId(origin), selectedId(destination));
        }
    }

    /** Shows the active accessibility profile above Find route, and opens it for editing on request. */
    public void bindProfile(ManageProfileViewModel model, Runnable openProfile) {
        Runnable refresh = () -> {
            activeProfile.setText(model.getState().getSummary());
            activeProfile.getAccessibleContext().setAccessibleDescription(
                    String.join(" ", model.getState().getDetails()));
        };
        model.addPropertyChangeListener(event -> refresh.run());
        refresh.run();
        editProfile.addActionListener(event -> openProfile.run());
        activeProfile.setVisible(true);
        editProfile.setVisible(true);
    }

    private void show(PlanRouteState state) {
        final boolean found = !state.getSummary().isEmpty();
        link.setText(state.getLinkText());
        link.setVisible(state.getLink() != null && !state.getLinkText().isEmpty());
        error.setText(state.getError());
        error.setVisible(!state.getError().isEmpty());
        result.setVisible(found);
        if (!found) {
            return;
        }

        // The summary leads with the travel time; whatever follows it is set smaller underneath.
        int split = state.getSummary().indexOf(" · ");
        time.setText(split < 0 ? state.getSummary() : state.getSummary().substring(0, split));
        summary.setText(split < 0 ? " " : state.getSummary().substring(split + 3));

        // The steps up to the first blank line are the instructions; the rest are notes about the route.
        List<String> lines = state.getSteps();
        int blank = lines.indexOf("");
        steps.show(blank < 0 ? lines : lines.subList(0, blank));
        List<String> rest = blank < 0 ? List.of() : lines.subList(blank + 1, lines.size());
        notes.setText(String.join("\n", rest));
        notes.setCaretPosition(0);
        notes.setVisible(!rest.isEmpty());
        result.appear();
        revalidate();
    }


    /** Returns the currently selected origin station ID. */
    public String getSelectedOriginId() {
        return selectedId(origin);
    }

    /** Returns the currently selected destination station ID. */
    public String getSelectedDestinationId() {
        return selectedId(destination);
    }

    /** Updates the existing selectors to display a saved trip. */
    public boolean selectStations(String originId, String destinationId) {
        StationChoice from = findChoice(origin, originId);
        StationChoice to = findChoice(destination, destinationId);

        if (from == null || to == null) {
            return false;
        }

        origin.setSelectedItem(from);
        destination.setSelectedItem(to);
        return true;
    }

    /** Finds the station choice with the matching station ID. */
    private static StationChoice findChoice(
            JComboBox<StationChoice> box, String id) {

        for (int i = 0; i < box.getItemCount(); i++) {
            StationChoice choice = box.getItemAt(i);

            if (choice.id.equals(id)) {
                return choice;
            }
        }

        return null;
    }


    private static String selectedId(JComboBox<StationChoice> box) {
        StationChoice choice = (StationChoice) box.getSelectedItem();
        return choice == null ? null : choice.id;
    }

    /** The instructions of a route as a numbered list, each step arriving a moment after the one before. */
    private static final class Steps extends JComponent {
        private static final int ROW = 28;
        private static final int STAGGER_MILLIS = 80;
        private static final int RISE_MILLIS = 420;
        private List<String> lines = List.of();
        private double elapsed = -1;
        private Anim running;

        /** The steps are painted, not built from labels, so they are described to assistive technology here. */
        @Override public AccessibleContext getAccessibleContext() {
            if (accessibleContext == null) {
                accessibleContext = new AccessibleJComponent() {
                    @Override public AccessibleRole getAccessibleRole() {
                        return AccessibleRole.LIST;
                    }
                };
                accessibleContext.setAccessibleName("Route steps");
            }
            return accessibleContext;
        }

        void show(List<String> steps) {
            lines = new ArrayList<>(steps);
            getAccessibleContext().setAccessibleDescription(String.join(". ", lines));
            if (running != null) {
                running.stop();
            }
            int total = 120 + RISE_MILLIS + STAGGER_MILLIS * Math.max(0, lines.size() - 1);
            running = Anim.run(0, total, Anim.LINEAR, progress -> {
                elapsed = progress >= 1 ? -1 : progress * total;
                repaint();
            });
            revalidate();
        }

        @Override public Dimension getPreferredSize() {
            return new Dimension(0, lines.size() * ROW + 16);
        }

        @Override protected void paintComponent(Graphics graphics) {
            Graphics2D g = Ui.smooth(graphics);
            try {
                for (int index = 0; index < lines.size(); index++) {
                    double arrived = elapsed < 0 ? 1
                            : Anim.SETTLE.at(Math.max(0, Math.min(1,
                            (elapsed - 120 - index * STAGGER_MILLIS) / RISE_MILLIS)));
                    if (arrived <= 0) {
                        continue;
                    }
                    int middle = 8 + index * ROW + ROW / 2 + (int) Math.round((1 - arrived) * 10);
                    int alpha = (int) Math.round(255 * arrived);
                    g.setColor(new Color(Ui.ACCENT.getRed(), Ui.ACCENT.getGreen(), Ui.ACCENT.getBlue(), alpha));
                    g.fillOval(14, middle - 11, 22, 22);
                    g.setFont(Ui.font(12, true));
                    FontMetrics digits = g.getFontMetrics();
                    String number = Integer.toString(index + 1);
                    g.setColor(new Color(255, 255, 255, alpha));
                    g.drawString(number, 25 - digits.stringWidth(number) / 2f,
                            middle + (digits.getAscent() - digits.getDescent()) / 2f);
                    g.setFont(Ui.font(14, false));
                    FontMetrics text = g.getFontMetrics();
                    g.setColor(new Color(Ui.INK.getRed(), Ui.INK.getGreen(), Ui.INK.getBlue(), alpha));
                    g.drawString(lines.get(index), 46, middle + (text.getAscent() - text.getDescent()) / 2f);
                }
            } finally {
                g.dispose();
            }
        }
    }
}
