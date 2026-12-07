package org.accessgraph.view;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import javax.swing.DefaultListModel;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.SwingUtilities;
import org.accessgraph.interface_adapter.reroute.LiveAlertsController;
import org.accessgraph.interface_adapter.reroute.RerouteController;
import org.accessgraph.interface_adapter.reroute.RerouteState;
import org.accessgraph.interface_adapter.reroute.RerouteViewModel;

/**
 * Lets the passenger simulate a disruption on one connection and restore it afterwards, load or clear the
 * TTC's live alerts, and read what each change means for the journey they last searched for.
 */
public final class DisruptionPanel extends JPanel {
    private static final String SIMULATED_ONLY = "Simulated conditions. Not live TTC data.";
    private final List<ConnectionChoice> connections;
    private final JComboBox<String> line = GlassCombo.wide(new JComboBox<>());
    private final JComboBox<ConnectionChoice> connection = GlassCombo.wide(new JComboBox<>());
    private final JComboBox<TypeChoice> type;
    private final DefaultListModel<RerouteState.ActiveDisruption> active = new DefaultListModel<>();
    private final JList<RerouteState.ActiveDisruption> activeList = new GlassList<>(active);
    private final GlassButton restore = new GlassButton("Restore selected", GlassButton.Kind.PLAIN);
    private final GlassButton clearLive = new GlassButton("Clear", GlassButton.Kind.PLAIN);
    private final JLabel conditions = Ui.caption(SIMULATED_ONLY);
    private final JTextArea result = Ui.prose();
    private final Card effect = new Card();

    /** A connection shown in the drop-downs: the ids are sent to the controller, the label is displayed. */
    public static final class ConnectionChoice {
        private final String line;
        private final String stationId;
        private final String otherStationId;
        private final String label;

        /** Creates one connection that can be chosen in the drop-downs. */
        public ConnectionChoice(String line, String stationId, String otherStationId, String label) {
            this.line = line;
            this.stationId = stationId;
            this.otherStationId = otherStationId;
            this.label = label;
        }

        public String getLine() {
            return line;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    /** A disruption type shown in the drop-down: the id is sent to the controller, the label is displayed. */
    public static final class TypeChoice {
        private final String id;
        private final String label;

        public TypeChoice(String id, String label) {
            this.id = id;
            this.label = label;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    /** Creates the panel for simulating disruptions and loading the TTC's live alerts. */
    public DisruptionPanel(List<ConnectionChoice> connections, List<TypeChoice> types,
                           RerouteController controller, LiveAlertsController liveAlerts,
                           RerouteViewModel viewModel) {
        super(new BorderLayout());
        this.connections = List.copyOf(connections);
        setOpaque(false);

        Set<String> lines = new LinkedHashSet<>();
        for (ConnectionChoice choice : this.connections) {
            lines.add(choice.line);
        }
        lines.forEach(line::addItem);
        line.addActionListener(event -> showConnectionsOnSelectedLine());
        showConnectionsOnSelectedLine();
        type = GlassCombo.wide(new JComboBox<>(types.toArray(new TypeChoice[0])));

        GlassButton simulate = new GlassButton("Simulate disruption", GlassButton.Kind.TINT);
        simulate.addActionListener(event -> {
            ConnectionChoice chosen = (ConnectionChoice) connection.getSelectedItem();
            TypeChoice chosenType = (TypeChoice) type.getSelectedItem();
            controller.simulate(chosen == null ? null : chosen.line, chosen == null ? null : chosen.stationId,
                    chosen == null ? null : chosen.otherStationId, chosenType == null ? null : chosenType.id);
        });
        restore.setEnabled(false);
        restore.addActionListener(event -> {
            RerouteState.ActiveDisruption chosen = activeList.getSelectedValue();
            if (chosen != null) {
                controller.restore(chosen.getLine(), chosen.getStationId(), chosen.getOtherStationId());
            }
        });

        activeList.getAccessibleContext().setAccessibleName("Active disruptions");
        activeList.addListSelectionListener(event -> restore.setEnabled(activeList.getSelectedValue() != null));

        GlassButton loadLive = new GlassButton("Load live TTC alerts", GlassButton.Kind.PLAIN);
        loadLive.addActionListener(event -> {
            // The request can take a few seconds, so say what is happening before it starts.
            result.setForeground(Ui.INK);
            result.setText("Loading live TTC alerts…");
            SwingUtilities.invokeLater(liveAlerts::load);
        });
        clearLive.setEnabled(false);
        clearLive.setToolTipText("Stop applying live TTC alerts");
        clearLive.getAccessibleContext().setAccessibleName("Clear live TTC alerts");
        clearLive.addActionListener(event -> liveAlerts.clear());

        Card choices = new Card();
        choices.add(Ui.row("Line", line, 62));
        choices.add(Ui.hairline());
        choices.add(Ui.row("Between", connection, 62));
        choices.add(Ui.hairline());
        choices.add(Ui.row("Type", type, 62));

        JLabel activeLabel = Ui.header("Active disruptions");
        activeLabel.setLabelFor(activeList);
        JScrollPane activeScroll = Ui.scroll(activeList);
        activeScroll.setPreferredSize(new Dimension(0, 2 * GlassList.ROW + 8));
        Card activeCard = new Card();
        activeCard.add(activeScroll);
        Stack activeGroup = new Stack(6).bleeding(Card.PAD);
        activeGroup.add(activeLabel);
        activeGroup.add(activeCard);

        result.getAccessibleContext().setAccessibleName("Effect on your journey");
        result.setText("Simulate a disruption or load the live TTC alerts to see how they change your journey.");
        effect.add(result);

        Stack heading = new Stack(2);
        heading.add(Ui.title("Disruptions"));
        heading.add(conditions);
        Stack content = new Stack(14, 18, 16, 22, 16);
        content.add(heading);
        content.add(new Row(8).with(loadLive, 1).with(clearLive, 0));
        content.add(choices);
        content.add(simulate);
        content.add(activeGroup);
        content.add(restore);
        content.add(effect);
        add(Ui.scroll(content), BorderLayout.CENTER);

        viewModel.addPropertyChangeListener(event -> show(viewModel.getState()));
    }

    /** Fills the connection drop-down with the connections on the line that is selected. */
    private void showConnectionsOnSelectedLine() {
        connection.removeAllItems();
        for (ConnectionChoice choice : connections) {
            if (choice.line.equals(line.getSelectedItem())) {
                connection.addItem(choice);
            }
        }
    }

    private void show(RerouteState state) {
        active.clear();
        for (RerouteState.ActiveDisruption disruption : state.getActiveDisruptions()) {
            active.addElement(disruption);
        }
        if (!active.isEmpty()) {
            activeList.setSelectedIndex(0);
        }
        restore.setEnabled(!active.isEmpty());
        conditions.setText(state.getLiveStatus().isEmpty() ? SIMULATED_ONLY : state.getLiveStatus());
        clearLive.setEnabled(!state.getLiveStatus().isEmpty());

        boolean failed = !state.getError().isEmpty();
        List<String> lines = new ArrayList<>();
        if (failed) {
            lines.add(state.getError());
        } else {
            lines.add(state.getHeadline());
            if (!state.getDetails().isEmpty()) {
                lines.add("");
                lines.addAll(state.getDetails());
            }
        }
        result.setForeground(failed ? Ui.ERROR : Ui.INK);
        result.setText(String.join("\n", lines));
        result.setCaretPosition(0);
        effect.appear();
        revalidate();
    }
}
