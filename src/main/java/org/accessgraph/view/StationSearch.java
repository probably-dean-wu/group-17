package org.accessgraph.view;

import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Insets;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.event.ActionEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.RoundRectangle2D;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import javax.accessibility.AccessibleContext;
import javax.accessibility.AccessibleRole;
import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import org.accessgraph.interface_adapter.BrowserGateway;
import org.accessgraph.interface_adapter.find_station.FindStationController;
import org.accessgraph.interface_adapter.find_station.FindStationState;
import org.accessgraph.interface_adapter.find_station.FindStationViewModel;

/**
 * Station search, floating over the map: a field to type a station's name into, the stations that match, and
 * a card for the station that is picked. The card says how the TTC lists the station's accessibility and can
 * start or end a journey there.
 */
public final class StationSearch extends Stack {
    /** Where the journey planner can be told to start or end, so a station found here can be routed to. */
    public interface Ends {
        /** Whether the planner knows this station. */
        boolean reaches(String stationId);

        void startAt(String stationId);

        void endAt(String stationId);
    }

    static final int WIDTH = 340;
    private static final int PAD = 10;
    private static final Color LIMITED = new Color(0xB26A00);
    private final FindStationController controller;
    private final FindStationViewModel viewModel;
    private final Ends ends;
    private final JTextField field = new Query();
    private final GlassButton clear = new GlassButton("×", GlassButton.Kind.BARE).height(28);
    private final Sheet bar = new Sheet(22, 0, 3, 14, 3, 6);
    private final Sheet list = new Sheet(20, 0, 6, 6, 6, 6);
    private final Sheet card = new Sheet(22, 8, 16, 18, 16, 18);
    private final JLabel message = Ui.caption("");
    private final JLabel name = Ui.label("", 18, true);
    private final JLabel status = Ui.label("", 13, false);
    private final JTextArea detail = Ui.prose();
    private final GlassButton from = new GlassButton("Route from here", GlassButton.Kind.TINT).height(38);
    private final GlassButton to = new GlassButton("Route to here", GlassButton.Kind.GLASS).height(38);
    private final GlassButton page = new GlassButton("TTC station page", GlassButton.Kind.PLAIN).height(24).padding(2);
    private final List<Result> results = new ArrayList<>();
    private int highlighted;
    /** True while the field's text is being set from here, which must not count as the passenger typing. */
    private boolean settingText;

    /**
     * Creates the station search box with its results.
     *
     * @param browser opens the TTC's page about a station
     * @param ends    the journey planner, or null if journeys cannot be planned
     */
    public StationSearch(FindStationController controller, FindStationViewModel viewModel, BrowserGateway browser,
                         Ends ends) {
        super(8);
        bleeding(PAD);
        this.controller = controller;
        this.viewModel = viewModel;
        this.ends = ends;

        field.getAccessibleContext().setAccessibleName("Search stations");
        field.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent event) {
                typed();
            }

            @Override public void removeUpdate(DocumentEvent event) {
                typed();
            }

            @Override public void changedUpdate(DocumentEvent event) {
                typed();
            }
        });
        bind("DOWN", () -> highlight(highlighted + 1));
        bind("UP", () -> highlight(highlighted - 1));
        bind("ENTER", () -> {
            if (!results.isEmpty()) {
                controller.choose(results.get(highlighted).match.getId());
            }
        });
        bind("ESCAPE", this::close);
        clear.getAccessibleContext().setAccessibleName("Clear search");
        clear.setToolTipText("Clear search");
        clear.addActionListener(event -> close());
        clear.setVisible(false);
        JComponent lens = new Lens();
        Row line = new Row(8);
        line.add(lens);
        line.with(field, 1);
        line.add(clear);
        bar.content.add(line);
        add(bar);

        message.setBorder(BorderFactory.createEmptyBorder(10, 12, 10, 12));
        list.setVisible(false);
        add(list);

        status.setIconTextGap(7);
        detail.setFont(Ui.font(12, false));
        detail.setForeground(Ui.MUTED);
        from.addActionListener(event -> route(true));
        to.addActionListener(event -> route(false));
        page.setFont(Ui.font(13, false));
        page.addActionListener(event -> {
            FindStationState.Card shown = viewModel.getState().getCard();
            if (shown == null) {
                return;
            }
            try {
                browser.open(shown.getSource());
            } catch (IOException exception) {
                detail.setText("The TTC page could not be opened.");
            }
        });
        Row buttons = new Row(8);
        buttons.with(from, 1);
        buttons.with(to, 1);
        Row links = new Row(0);
        links.add(page);
        card.content.add(name);
        card.content.add(status);
        card.content.add(detail);
        card.content.add(buttons);
        card.content.add(links);
        card.setVisible(false);
        add(card);

        viewModel.addPropertyChangeListener(event -> show(viewModel.getState()));
    }

    FindStationViewModel viewModel() {
        return viewModel;
    }

    /** Opens the card of a station picked some other way, such as by clicking it on the map. */
    void choose(String stationId) {
        controller.choose(stationId);
    }

    /** Puts the keyboard focus in the search field, ready for typing. */
    void focusField() {
        field.requestFocusInWindow();
    }

    /** Empties the search and closes any open station. */
    void reset() {
        close();
    }

    /** The parts of this component that can be seen, in its parent's coordinates. */
    List<Rectangle> covering() {
        List<Rectangle> covering = new ArrayList<>();
        for (Sheet sheet : new Sheet[]{bar, list, card}) {
            if (!sheet.isVisible()) {
                continue;
            }
            covering.add(new Rectangle(getX() + sheet.getX() + PAD, getY() + sheet.getY() + PAD,
                    sheet.getWidth() - 2 * PAD, sheet.getHeight() - 2 * PAD));
        }
        return covering;
    }

    private void bind(String key, Runnable action) {
        field.getInputMap(WHEN_FOCUSED).put(KeyStroke.getKeyStroke(key), key);
        field.getActionMap().put(key, new AbstractAction() {
            @Override public void actionPerformed(ActionEvent event) {
                action.run();
            }
        });
    }

    private void typed() {
        clear.setVisible(!field.getText().isEmpty());
        if (!settingText) {
            controller.search(field.getText());
        }
    }

    private void close() {
        setText("");
        controller.dismiss();
    }

    private void setText(String text) {
        settingText = true;
        try {
            field.setText(text);
        } finally {
            settingText = false;
        }
    }

    private void route(boolean start) {
        FindStationState.Card shown = viewModel.getState().getCard();
        if (shown == null || ends == null) {
            return;
        }
        if (start) {
            ends.startAt(shown.getId());
        } else {
            ends.endAt(shown.getId());
        }
    }

    private void highlight(int index) {
        if (results.isEmpty()) {
            return;
        }
        highlighted = Math.floorMod(index, results.size());
        list.repaint();
    }

    private void show(FindStationState state) {
        results.clear();
        list.content.removeAll();
        highlighted = 0;
        for (FindStationState.Match match : state.getMatches()) {
            Result result = new Result(match, results.size());
            results.add(result);
            list.content.add(result);
        }
        if (results.isEmpty() && !state.getMessage().isEmpty()) {
            message.setText(state.getMessage());
            list.content.add(message);
        }
        list.setVisible(list.content.getComponentCount() > 0);

        FindStationState.Card shown = state.getCard();
        card.setVisible(shown != null);
        if (shown != null) {
            setText(shown.getName());
            name.setText(shown.getName());
            status.setText(shown.getStatus());
            status.setIcon(Ui.dot(tone(shown.getStanding())));
            detail.setText(shown.getDetail());
            boolean reachable = ends != null && ends.reaches(shown.getId());
            from.setVisible(reachable);
            to.setVisible(reachable);
        }
        revalidate();
        repaint();
        if (getParent() != null) {
            getParent().revalidate();
            getParent().repaint();
        }
    }

    /** The colour that stands for a station's accessibility listing. */
    static Color tone(FindStationState.Standing standing) {
        switch (standing) {
            case ACCESSIBLE: return Ui.STATION;
            case LIMITED: return LIMITED;
            default: return Ui.OFF;
        }
    }

    /** A sheet of glass holding a stack of rows, as tall as those rows need at the width it is given. */
    private static final class Sheet extends GlassSurface {
        final Stack content;

        Sheet(int radius, int gap, int top, int left, int bottom, int right) {
            super(new BorderLayout(), radius, PAD, 0.82f, 0.66f);
            setBorder(BorderFactory.createEmptyBorder(PAD + top, PAD + left, PAD + bottom, PAD + right));
            content = new Stack(gap);
            add(content);
        }

        @Override public Dimension getPreferredSize() {
            Insets insets = getInsets();
            int inner = Math.max(0, getWidth() - insets.left - insets.right);
            // Wrapped text reports its height for the width it has, so the rows are given theirs first.
            if (content.getWidth() != inner) {
                content.setSize(inner, content.getHeight());
            }
            return new Dimension(getWidth(), content.getPreferredSize().height + insets.top + insets.bottom);
        }
    }

    /** The search field: plain text on the glass, with a hint shown while it is empty. */
    private static final class Query extends JTextField {
        Query() {
            setOpaque(false);
            setBorder(BorderFactory.createEmptyBorder(9, 0, 9, 0));
            setFont(Ui.font(15, false));
            setForeground(Ui.INK);
            setCaretColor(Ui.ACCENT);
            setSelectionColor(new Color(0, 113, 227, 70));
        }

        @Override protected void paintComponent(Graphics graphics) {
            super.paintComponent(graphics);
            if (!getText().isEmpty()) {
                return;
            }
            Graphics2D g = Ui.smooth(graphics);
            try {
                g.setFont(getFont());
                g.setColor(Ui.MUTED);
                FontMetrics metrics = g.getFontMetrics();
                g.drawString("Search stations", getInsets().left + 1,
                        (getHeight() - metrics.getHeight()) / 2 + metrics.getAscent());
            } finally {
                g.dispose();
            }
        }
    }

    /** The magnifying glass at the start of the search field. */
    private static final class Lens extends JComponent {
        @Override public Dimension getPreferredSize() {
            return new Dimension(20, 20);
        }

        @Override protected void paintComponent(Graphics graphics) {
            Graphics2D g = Ui.smooth(graphics);
            try {
                g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
                g.setColor(Ui.MUTED);
                g.setStroke(new BasicStroke(1.8f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                double middle = getHeight() / 2.0;
                g.draw(new Ellipse2D.Double(3, middle - 7, 11, 11));
                g.draw(new Line2D.Double(13, middle + 3, 17.5, middle + 7.5));
            } finally {
                g.dispose();
            }
        }
    }

    /** One matching station in the list: its name, and a note on its accessibility beside a coloured dot. */
    private final class Result extends JComponent {
        private final FindStationState.Match match;
        private final int index;

        Result(FindStationState.Match match, int index) {
            this.match = match;
            this.index = index;
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            MouseAdapter mouse = new MouseAdapter() {
                @Override public void mouseEntered(MouseEvent event) {
                    highlight(index);
                }

                @Override public void mouseClicked(MouseEvent event) {
                    controller.choose(match.getId());
                }
            };
            addMouseListener(mouse);
        }

        @Override public Dimension getPreferredSize() {
            return new Dimension(WIDTH, 42);
        }

        /** A plain component has no accessible description of its own, so this one says what the row shows. */
        @Override public AccessibleContext getAccessibleContext() {
            if (accessibleContext == null) {
                accessibleContext = new AccessibleJComponent() {
                    @Override public AccessibleRole getAccessibleRole() {
                        return AccessibleRole.LIST_ITEM;
                    }

                    @Override public String getAccessibleName() {
                        return match.getName() + ", " + match.getNote();
                    }
                };
            }
            return accessibleContext;
        }

        @Override protected void paintComponent(Graphics graphics) {
            Graphics2D g = Ui.smooth(graphics);
            try {
                if (index == highlighted) {
                    g.setColor(Ui.TRACK);
                    g.fill(new RoundRectangle2D.Float(0, 1, getWidth(), getHeight() - 2, 24, 24));
                }
                g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
                g.setFont(Ui.semibold(14));
                FontMetrics names = g.getFontMetrics();
                int baseline = (getHeight() - names.getHeight()) / 2 + names.getAscent();
                g.setColor(Ui.INK);
                g.drawString(match.getName(), 12, baseline);
                g.setFont(Ui.font(12, false));
                FontMetrics notes = g.getFontMetrics();
                int noteLeft = getWidth() - 12 - notes.stringWidth(match.getNote());
                g.setColor(Ui.MUTED);
                g.drawString(match.getNote(), noteLeft, baseline);
                g.setColor(tone(match.getStanding()));
                g.fill(new Ellipse2D.Double(noteLeft - 14, getHeight() / 2.0 - 4, 8, 8));
            } finally {
                g.dispose();
            }
        }
    }
}
