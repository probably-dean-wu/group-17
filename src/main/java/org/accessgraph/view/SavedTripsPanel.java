package org.accessgraph.view;

import org.accessgraph.interface_adapter.savedtrip.SavedTripsController;
import org.accessgraph.interface_adapter.savedtrip.SavedTripsState;
import org.accessgraph.interface_adapter.savedtrip.SavedTripsViewModel;
import org.accessgraph.interface_adapter.plan_route.PlanRouteController;

import javax.swing.DefaultListModel;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import java.awt.BorderLayout;
import java.awt.Dimension;

/** Third journey tab: persists a named trip and shows side-by-side-in-time route comparisons. */
public final class SavedTripsPanel extends JPanel {
    private final SavedTripsController controller;
    private final SavedTripsViewModel viewModel;
    private final PlanRoutePanel planner;
    private final PlanRouteController routeController;
    private final JTextField tripName = Fields.text(18);
    private final DefaultListModel<SavedTripsState.TripChoice> choices = new DefaultListModel<>();
    private final JList<SavedTripsState.TripChoice> trips = new GlassList<>(choices);
    private final JLabel notice = Ui.caption(" ");
    private final JLabel error = Ui.caption(" ");
    private final JTextArea comparison = Ui.prose();
    private final Card details = new Card();
    private String shown = "";

    public SavedTripsPanel(SavedTripsController controller, SavedTripsViewModel viewModel,
                           PlanRoutePanel planner, PlanRouteController routeController) {
        super(new BorderLayout());
        this.controller = controller;
        this.viewModel = viewModel;
        this.planner = planner;
        this.routeController = routeController;
        setOpaque(false);

        GlassButton save = new GlassButton("Save current trip", GlassButton.Kind.TINT);
        GlassButton load = new GlassButton("Load / compare", GlassButton.Kind.PLAIN);
        GlassButton delete = new GlassButton("Delete selected", GlassButton.Kind.PLAIN);
        delete.setForeground(Ui.ERROR);
        save.addActionListener(event -> controller.save(tripName.getText(),
                planner.getSelectedOriginId(), planner.getSelectedDestinationId()));
        load.addActionListener(event -> {
            SavedTripsState.TripChoice chosen = trips.getSelectedValue();
            if (chosen == null) {
                showError("Choose a saved trip first.");
                return;
            }
            controller.load(chosen.getId());
            SavedTripsState state = viewModel.getState();
            if (state.getError().isEmpty() && state.getSelectedId() != null
                    && planner.selectStations(state.getOriginId(), state.getDestinationId())) {
                routeController.execute(state.getOriginId(), state.getDestinationId());
            }
        });
        delete.addActionListener(event -> {
            SavedTripsState.TripChoice chosen = trips.getSelectedValue();
            if (chosen == null) {
                showError("Choose a saved trip first.");
                return;
            }
            controller.delete(chosen.getId());
        });
        tripName.getAccessibleContext().setAccessibleName("Saved trip name");
        trips.getAccessibleContext().setAccessibleName("Saved journeys");
        comparison.getAccessibleContext().setAccessibleName("Saved versus current route comparison");
        error.setForeground(Ui.ERROR);
        notice.setVisible(false);
        error.setVisible(false);

        JLabel nameLabel = Ui.header("Name");
        nameLabel.setLabelFor(tripName);
        Stack name = new Stack(6).bleeding(Fields.PAD);
        name.add(nameLabel);
        name.add(tripName);

        JLabel listLabel = Ui.header("Saved journeys");
        listLabel.setLabelFor(trips);
        JScrollPane listScroll = Ui.scroll(trips);
        listScroll.setPreferredSize(new Dimension(0, 3 * GlassList.ROW + 8));
        Card list = new Card();
        list.add(listScroll);
        Stack journeys = new Stack(6).bleeding(Card.PAD);
        journeys.add(listLabel);
        journeys.add(list);

        details.add(comparison);

        Stack content = new Stack(14, 18, 16, 22, 16);
        Stack heading = new Stack(2);
        heading.add(Ui.title("Saved trips"));
        heading.add(Ui.caption("Uses the stations selected in Plan route"));
        content.add(heading);
        content.add(name);
        content.add(save);
        content.add(journeys);
        content.add(new Row(8).with(load, 1).with(delete, 1));
        content.add(notice);
        content.add(error);
        content.add(details);
        add(Ui.scroll(content), BorderLayout.CENTER);
        viewModel.addPropertyChangeListener(event -> show(viewModel.getState()));
        controller.list();
    }

    private void showError(String text) {
        error.setText(text.isEmpty() ? " " : text);
        error.setVisible(!text.isEmpty());
        revalidate();
    }

    private void show(SavedTripsState state) {
        String originallySelected = trips.getSelectedValue() == null ? null : trips.getSelectedValue().getId();
        choices.clear();
        for (SavedTripsState.TripChoice choice : state.getTrips()) {
            choices.addElement(choice);
        }
        String preferredId = state.getSelectedId() != null ? state.getSelectedId() : originallySelected;
        if (preferredId != null) {
            for (int i = 0; i < choices.size(); i++) {
                if (choices.get(i).getId().equals(preferredId)) {
                    trips.setSelectedIndex(i);
                    break;
                }
            }
        }
        notice.setText(state.getNotice().isEmpty() ? " " : state.getNotice());
        notice.setVisible(!state.getNotice().isEmpty());
        showError(state.getError());
        comparison.setText(state.getComparison());
        comparison.setCaretPosition(0);
        details.setVisible(!state.getComparison().isEmpty());
        if (!state.getComparison().equals(shown)) {
            shown = state.getComparison();
            details.appear();
        }
        revalidate();
    }
}
