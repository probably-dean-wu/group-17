package org.accessgraph.view;

import java.awt.BorderLayout;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.util.List;
import javax.accessibility.AccessibleContext;
import javax.swing.BorderFactory;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextArea;
import org.accessgraph.interface_adapter.manage_profile.ManageProfileController;
import org.accessgraph.interface_adapter.manage_profile.ManageProfileState;
import org.accessgraph.interface_adapter.manage_profile.ManageProfileViewModel;

/** Lets the passenger choose and save their accessibility needs, and explains what they mean for routes. */
public final class ProfilePanel extends JPanel {
    private final JCheckBox wheelchair = new Switch("Require wheelchair-accessible stations");
    private final JCheckBox stairs = new Switch("Allow stairs");
    private final JCheckBox escalators = new Switch("Allow escalators");
    private final JComboBox<Integer> transfers = GlassCombo.compact(new JComboBox<>());
    private final JTextArea message = Ui.prose();
    private final Card status = new Card();
    private final JTextArea wheelchairHint = Ui.prose();
    private ManageProfileState active;

    /**
     * Creates the panel for editing the accessibility profile.
     *
     * @param maxTransfersLimit the largest transfer limit offered in the drop-down
     */
    public ProfilePanel(ManageProfileController controller, ManageProfileViewModel viewModel,
                        int maxTransfersLimit) {
        super(new BorderLayout());
        setOpaque(false);
        for (int limit = 0; limit <= maxTransfersLimit; limit++) {
            transfers.addItem(limit);
        }
        wheelchair.addActionListener(event -> {
            matchWheelchair();
            draftChanged();
        });
        stairs.addActionListener(event -> draftChanged());
        escalators.addActionListener(event -> draftChanged());
        transfers.addActionListener(event -> draftChanged());
        GlassButton save = new GlassButton("Save profile", GlassButton.Kind.TINT);
        save.addActionListener(event -> controller.save(wheelchair.isSelected(), stairs.isSelected(),
                escalators.isSelected(), (Integer) transfers.getSelectedItem()));

        final Card needs = new Card();
        wheelchairHint.setText("Wheelchair access excludes stairs and escalators.");
        JTextArea escalatorHint = Ui.prose();
        escalatorHint.setText("Escalator preferences are saved. "
                + "Station data cannot verify escalator access or avoidance.");
        wheelchairHint.setFocusable(false);
        escalatorHint.setFocusable(false);
        wheelchair.getAccessibleContext().setAccessibleDescription(wheelchairHint.getText());
        escalators.getAccessibleContext().setAccessibleDescription(escalatorHint.getText());
        needs.add(wheelchair);
        needs.add(wheelchairHint);
        needs.add(Ui.hairline());
        needs.add(stairs);
        needs.add(Ui.hairline());
        needs.add(escalators);
        needs.add(escalatorHint);

        JLabel limit = Ui.label("Maximum transfers", 14, false);
        limit.setLabelFor(transfers);
        JPanel limitRow = new JPanel(new BorderLayout(8, 0));
        limitRow.setOpaque(false);
        limitRow.setBorder(BorderFactory.createEmptyBorder(6, 14, 6, 6));
        limitRow.add(limit, BorderLayout.CENTER);
        limitRow.add(transfers, BorderLayout.EAST);
        Card limits = new Card();
        limits.add(limitRow);

        message.getAccessibleContext().setAccessibleName("Profile status");
        message.setFocusable(false);
        status.add(message);

        Stack content = new Stack(14, 18, 16, 22, 16);
        content.add(Ui.title("Your accessibility profile"));
        content.add(Ui.header("Station access"));
        content.add(needs);
        content.add(limits);
        content.add(save);
        content.add(status);
        add(Ui.scroll(content), BorderLayout.CENTER);

        for (JComponent control : List.of(wheelchair, stairs, escalators, transfers, save)) {
            control.addFocusListener(new FocusAdapter() {
                @Override public void focusGained(FocusEvent event) {
                    control.scrollRectToVisible(new java.awt.Rectangle(control.getSize()));
                }
            });
        }
        viewModel.addPropertyChangeListener(event -> show(viewModel.getState()));
        show(viewModel.getState());
    }

    public void focusFirstSetting() {
        wheelchair.requestFocusInWindow();
    }

    private void show(ManageProfileState state) {
        if (!state.getError().isEmpty()) {
            feedback(state.getError(), true);
            return;
        }
        active = null;
        wheelchair.setSelected(state.isWheelchairRequired());
        stairs.setSelected(state.isStairsAllowed());
        escalators.setSelected(state.isEscalatorsAllowed());
        transfers.setSelectedItem(state.getMaxTransfers());
        matchWheelchair();
        active = state;
        feedback(state.getStatus(), false);
    }

    private void draftChanged() {
        if (active == null) {
            return;
        }
        boolean dirty = wheelchair.isSelected() != active.isWheelchairRequired()
                || stairs.isSelected() != active.isStairsAllowed()
                || escalators.isSelected() != active.isEscalatorsAllowed()
                || !Integer.valueOf(active.getMaxTransfers()).equals(transfers.getSelectedItem());
        feedback(dirty ? "Unsaved changes" : active.getStatus(), false);
    }

    private void feedback(String text, boolean error) {
        String previous = message.getText();
        message.setForeground(error ? Ui.ERROR : Ui.INK);
        message.setText(text);
        message.getAccessibleContext().firePropertyChange(AccessibleContext.ACCESSIBLE_VISIBLE_DATA_PROPERTY,
                previous, text);
        status.setVisible(!text.isEmpty());
        if (!text.equals(previous)) {
            status.appear();
        }
        revalidate();
    }

    private void matchWheelchair() {
        boolean free = !wheelchair.isSelected();
        if (!free) {
            stairs.setSelected(false);
            escalators.setSelected(false);
        }
        wheelchairHint.setVisible(!free);
        stairs.setEnabled(free);
        escalators.setEnabled(free);
    }

}
