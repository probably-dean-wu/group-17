package org.accessgraph.view;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Dimension;
import java.util.ArrayList;
import java.util.List;
import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import org.accessgraph.interface_adapter.manage_profile.ManageProfileViewModel;
import org.accessgraph.interface_adapter.reroute.RerouteViewModel;

/**
 * The glass panel floating beside the map: one section plans a route, one simulates disruptions, one keeps
 * saved trips and one holds the passenger's accessibility profile. The Disruptions segment carries a count
 * of the active disruptions, so the passenger can tell while planning that changed conditions are in effect.
 */
public final class JourneyTabs extends GlassSurface {
    /** The width of the glass itself; the component is wider by the room it leaves for its shadow. */
    static final int GLASS_WIDTH = 360;
    private static final int SHADOW = 16;
    private static final String DISRUPTIONS = "Disruptions";
    private final List<String> titles = new ArrayList<>();
    private final List<JComponent> sections = new ArrayList<>();
    private final CardLayout cards = new CardLayout();
    private final JPanel deck = new JPanel(cards);
    private final Segmented segments = new Segmented(this::show);
    private final JPanel header = new JPanel(new BorderLayout(0, 2));
    private GlassButton fold;
    private int selected;

    public JourneyTabs(
            JComponent routePlanner,
            JComponent disruptions,
            RerouteViewModel viewModel) {

        this(routePlanner, disruptions, null, viewModel);
    }

    /** Adds Saved trips without breaking existing callers. */
    public JourneyTabs(
            JComponent routePlanner,
            JComponent disruptions,
            JComponent savedTrips,
            RerouteViewModel viewModel) {

        super(new BorderLayout(), 28, SHADOW, 0.54f, 0.34f);
        followPointer();
        keepContents();
        setPreferredSize(new Dimension(GLASS_WIDTH + 2 * SHADOW, 0));

        header.setOpaque(false);
        header.setBorder(BorderFactory.createEmptyBorder(6, 12, 0, 12));
        header.add(segments, BorderLayout.CENTER);
        deck.setOpaque(false);
        deck.setBorder(BorderFactory.createEmptyBorder(0, 0, 8, 0));
        add(header, BorderLayout.NORTH);
        add(deck, BorderLayout.CENTER);

        addTab("Plan route", routePlanner);
        addTab(DISRUPTIONS, disruptions);

        if (savedTrips != null) {
            addTab("Saved trips", savedTrips);
        }

        viewModel.addPropertyChangeListener(event -> {
            int active =
                    viewModel.getState().getActiveDisruptions().size();

            setTitleAt(
                    1,
                    active == 0
                            ? DISRUPTIONS
                            : DISRUPTIONS + " (" + active + ")"
            );
        });
    }

    /**
     * Adds the accessibility profile tab. It is brought to the front whenever no usable profile was saved, so
     * the passenger can confirm one before searching.
     */
    public void addProfileTab(JComponent profile, ManageProfileViewModel viewModel) {
        addTab("Profile", profile);
        viewModel.addPropertyChangeListener(event -> {
            if (viewModel.getState().isNeedsConfirmation()) {
                setSelectedComponent(profile);
            }
        });
    }

    /**
     * Puts a button at the top of the panel that asks for the panel to be put away to the side of the map.
     * Whoever shows the panel decides what putting it away means, so the panel only reports the request.
     */
    void onCollapse(Runnable collapse) {
        if (fold != null) {
            return;
        }
        fold = new GlassButton("Collapse", GlassButton.Kind.BARE).height(30).symbol(Glyphs.sidebar());
        fold.addActionListener(event -> collapse.run());
        JLabel name = Ui.caption("AccessGraph");
        name.setFont(Ui.semibold(12));
        Row top = new Row(4);
        top.add(fold);
        top.add(name);
        header.add(top, BorderLayout.NORTH);
        revalidate();
    }

    /** Puts the keyboard focus on the button that puts the panel away, for when the panel has just come back. */
    void focusFold() {
        if (fold != null) {
            fold.requestFocusInWindow();
        }
    }

    int getTabCount() {
        return sections.size();
    }

    void setSelectedIndex(int index) {
        if (index >= 0 && index < sections.size() && index != selected) {
            segments.select(index);
            show(index);
        }
    }

    private void addTab(String title, JComponent section) {
        titles.add(title);
        sections.add(section);
        deck.add(section, Integer.toString(sections.size() - 1));
        segments.addSegment(title);
    }

    /** The section's title; for Disruptions it ends with the number of active disruptions in brackets. */
    public String getTitleAt(int index) {
        return titles.get(index);
    }

    public int getSelectedIndex() {
        return selected;
    }

    /** Shows the given section, as if its tab had been chosen. */
    public void setSelectedComponent(JComponent section) {
        int index = sections.indexOf(section);
        if (index >= 0 && index != selected) {
            segments.select(index);
            show(index);
        }
    }

    /** Shows a count in brackets at the end of a title as a badge on the segment instead. */
    private void setTitleAt(int index, String title) {
        titles.set(index, title);
        int bracket = title.lastIndexOf(" (");
        boolean counted = bracket > 0 && title.endsWith(")");
        segments.describe(index, counted ? title.substring(0, bracket) : title,
                counted ? title.substring(bracket + 2, title.length() - 1) : null, title);
    }

    private void show(int index) {
        selected = index;
        cards.show(deck, Integer.toString(index));
        playSection();
    }

    private void playSection() {
        Stack content = Stack.find(sections.get(selected));
        if (content != null) {
            content.playEnter();
        }
    }

    /** Arrives from the left, with the open section's contents following it in. */
    @Override void enter(int delay, double dx, double dy) {
        super.enter(delay, dx, dy);
        playSection();
    }
}
