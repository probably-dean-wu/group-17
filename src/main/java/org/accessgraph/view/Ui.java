package org.accessgraph.view;

import java.awt.AWTEvent;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.Graphics;
import java.awt.GraphicsEnvironment;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Toolkit;
import java.awt.event.FocusEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseEvent;
import java.awt.font.TextAttribute;
import java.util.Map;
import javax.swing.BorderFactory;
import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollBar;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JViewport;
import javax.swing.ScrollPaneConstants;
import javax.swing.UIManager;
import javax.swing.plaf.ColorUIResource;
import javax.swing.plaf.FontUIResource;
import javax.swing.plaf.basic.BasicScrollBarUI;
import javax.swing.text.DefaultCaret;
import javax.swing.text.JTextComponent;

/** The shared look: colours, type, and the small pieces every screen is assembled from. */
final class Ui {
    /**
     * The colours of the light and of the dark appearance, in the order of the fields below. Each appearance
     * has its own colour objects, so a colour already given to a component can be told apart and replaced
     * when the appearance changes.
     */
    private static final Color[] LIGHT = {new Color(0x1D1D1F), new Color(0x5C5C61), new Color(0x0071E3),
            new Color(0xC9111E), new Color(0x008932), new Color(0xF2F2F5), new Color(60, 60, 67, 36),
            new Color(118, 118, 128, 36), new Color(0x8E8E93)};
    private static final Color[] DARK = {new Color(0xF5F5F7), new Color(0xA7A7AD), new Color(0x0A84FF),
            new Color(0xFF6961), new Color(0x2FB457), new Color(0x1E1F22), new Color(120, 120, 128, 90),
            new Color(120, 120, 128, 70), new Color(0x8E8E93)};
    static Color INK = LIGHT[0];
    static Color MUTED = LIGHT[1];
    static Color ACCENT = LIGHT[2];
    static Color ERROR = LIGHT[3];
    /** Marks stations the TTC confirms as accessible. */
    static Color STATION = LIGHT[4];
    /** Stands in for glass where there is no scene to blur, or when transparency is reduced. */
    static Color PAPER = LIGHT[5];
    static Color HAIRLINE = LIGHT[6];
    static Color TRACK = LIGHT[7];
    /** Switches that are off, field outlines and other quiet marks that still need to be seen. */
    static Color OFF = LIGHT[8];
    private static boolean dark;
    /** Goes up each time the appearance changes, so that saved pictures of the old one can be told stale. */
    private static int look;

    static boolean dark() {
        return dark;
    }

    static int look() {
        return look;
    }

    /**
     * Switches between the light and the dark appearance. Components built afterwards take the new colours;
     * those that exist already are brought over with {@link #retheme}.
     *
     * @return whether the appearance changed
     */
    static boolean setDark(boolean on) {
        if (on == dark) {
            return false;
        }
        dark = on;
        look++;
        Color[] now = on ? DARK : LIGHT;
        INK = now[0];
        MUTED = now[1];
        ACCENT = now[2];
        ERROR = now[3];
        STATION = now[4];
        PAPER = now[5];
        HAIRLINE = now[6];
        TRACK = now[7];
        OFF = now[8];
        install();
        return true;
    }

    /**
     * Gives every component under {@code root} that was coloured for the other appearance its colour in the
     * current one. Components that paint themselves read the colours afresh and need only be repainted.
     */
    static void retheme(Component root) {
        Color[] from = dark ? LIGHT : DARK;
        Color[] to = dark ? DARK : LIGHT;
        for (int index = 0; index < from.length; index++) {
            if (root.isForegroundSet() && root.getForeground() == from[index]) {
                root.setForeground(to[index]);
            }
            if (root.isBackgroundSet() && root.getBackground() == from[index]) {
                root.setBackground(to[index]);
            }
            if (root instanceof JTextComponent && ((JTextComponent) root).getCaretColor() == from[index]) {
                ((JTextComponent) root).setCaretColor(to[index]);
            }
        }
        if (root instanceof Container) {
            for (Component child : ((Container) root).getComponents()) {
                retheme(child);
            }
        }
        root.repaint();
    }

    private static final String FAMILY = installed(".AppleSystemUIFont", "Helvetica Neue", "Segoe UI");
    private static final String SEMIBOLD_FAMILY = installed("Segoe UI Semibold");
    private static final Map<?, ?> DESKTOP_TEXT = GraphicsEnvironment.isHeadless() ? null
            : (Map<?, ?>) Toolkit.getDefaultToolkit().getDesktopProperty("awt.font.desktophints");

    private Ui() { }

    private static String installed(String... names) {
        for (String name : names) {
            if (new Font(name, Font.PLAIN, 12).getFamily().equals(name)) {
                return name;
            }
        }
        return names.length == 1 ? null : Font.SANS_SERIF;
    }

    static Font font(int size, boolean bold) {
        return new Font(FAMILY, bold ? Font.BOLD : Font.PLAIN, size);
    }

    /** Between regular and bold, for controls and headings that should not shout. */
    static Font semibold(int size) {
        return SEMIBOLD_FAMILY == null ? font(size, true) : new Font(SEMIBOLD_FAMILY, Font.PLAIN, size);
    }

    /** Large type set slightly tighter, as display text is. */
    static Font display(int size) {
        return font(size, true).deriveFont(Map.of(TextAttribute.TRACKING, -0.02f));
    }

    /** True when the system property {@code accessgraph.reduceTransparency} asks for solid surfaces. */
    static boolean reduceTransparency() {
        return Boolean.getBoolean("accessgraph.reduceTransparency");
    }

    /** Graphics set up for smooth shapes and text. The caller disposes it. */
    static Graphics2D smooth(Graphics graphics) {
        Graphics2D g = (Graphics2D) graphics.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        if (DESKTOP_TEXT != null) {
            g.addRenderingHints(DESKTOP_TEXT);
        }
        return g;
    }

    /** Whether the person last used the keyboard, as opposed to the mouse. */
    private static boolean keyboardInUse;

    static {
        // Listening to every key and mouse press is the only way to know which the person is working with.
        if (!GraphicsEnvironment.isHeadless()) {
            Toolkit.getDefaultToolkit().addAWTEventListener(Ui::noteInput,
                    AWTEvent.KEY_EVENT_MASK | AWTEvent.MOUSE_EVENT_MASK);
        }
    }

    /** Takes note of a key or mouse press, which decides whether the next focus change shows a ring. */
    static void noteInput(AWTEvent event) {
        if (event.getID() == KeyEvent.KEY_PRESSED) {
            keyboardInUse = true;
        } else if (event.getID() == MouseEvent.MOUSE_PRESSED) {
            keyboardInUse = false;
        }
    }

    /**
     * Whether a control that has just gained the focus should show a focus ring. A ring is for someone
     * working from the keyboard, who needs to see where they are. After a click it is only clutter, and that
     * includes focus the program moves by itself after a click, as when the button that was clicked goes away.
     */
    static boolean fromKeyboard(FocusEvent event) {
        return keyboardInUse && event.getCause() != FocusEvent.Cause.MOUSE_EVENT;
    }

    static Color mix(Color from, Color to, double amount) {
        double share = Math.max(0, Math.min(1, amount));
        return new Color((int) Math.round(from.getRed() + (to.getRed() - from.getRed()) * share),
                (int) Math.round(from.getGreen() + (to.getGreen() - from.getGreen()) * share),
                (int) Math.round(from.getBlue() + (to.getBlue() - from.getBlue()) * share),
                (int) Math.round(from.getAlpha() + (to.getAlpha() - from.getAlpha()) * share));
    }

    static JLabel label(String text, int size, boolean bold) {
        JLabel label = new JLabel(text);
        label.setFont(font(size, bold));
        label.setForeground(INK);
        return label;
    }

    /** The heading at the top of a section. */
    static JLabel title(String text) {
        JLabel label = label(text, 20, true);
        label.setFont(display(20));
        label.setBorder(BorderFactory.createEmptyBorder(0, 2, 0, 2));
        return label;
    }

    static JLabel caption(String text) {
        JLabel label = label(text, 12, false);
        label.setForeground(MUTED);
        label.setBorder(BorderFactory.createEmptyBorder(0, 2, 0, 2));
        return label;
    }

    /** The small label above a group of controls. */
    static JLabel header(String text) {
        JLabel label = new JLabel(text);
        label.setFont(semibold(12));
        label.setForeground(MUTED);
        label.setBorder(BorderFactory.createEmptyBorder(0, 14, 0, 14));
        return label;
    }

    /**
     * Wrapped text to be read, like a label that runs over several lines. It takes no clicks, no focus and no
     * selection, so nothing about it suggests that it could be typed into.
     */
    static JTextArea prose() {
        JTextArea area = new JTextArea();
        area.setEditable(false);
        area.setFocusable(false);
        area.setCaret(new StillCaret());
        area.setHighlighter(null);
        area.setCursor(Cursor.getDefaultCursor());
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        area.setOpaque(false);
        area.setFont(font(13, false));
        area.setForeground(INK);
        area.setSelectionColor(new Color(0, 113, 227, 70));
        area.setBorder(BorderFactory.createEmptyBorder(12, 14, 12, 14));
        return area;
    }

    /** A labelled row inside a card: the name on the left, its control filling the rest. */
    static JPanel row(String name, JComponent control, int nameWidth) {
        JLabel label = label(name, 14, false);
        label.setForeground(MUTED);
        label.setLabelFor(control);
        label.setPreferredSize(new Dimension(nameWidth, 34));
        JPanel row = new JPanel(new BorderLayout(8, 0));
        row.setOpaque(false);
        row.setBorder(BorderFactory.createEmptyBorder(5, 14, 5, 6));
        row.add(label, BorderLayout.WEST);
        row.add(control, BorderLayout.CENTER);
        return row;
    }

    /** A one-pixel divider between rows of a card, starting where the row text starts. */
    static JComponent hairline() {
        JComponent line = new JComponent() {
            @Override protected void paintComponent(Graphics g) {
                g.setColor(HAIRLINE);
                g.fillRect(14, 0, getWidth() - 14, 1);
            }
        };
        line.setPreferredSize(new Dimension(0, 1));
        return line;
    }

    /** A see-through scroll pane with a slim scroll bar, for content resting on glass. */
    static JScrollPane scroll(Component view) {
        JScrollPane pane = new JScrollPane(view, ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED,
                ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        pane.setBorder(null);
        pane.setOpaque(false);
        pane.getViewport().setOpaque(false);
        // Copying pixels to scroll would smear the glass showing through, so the view is repainted instead.
        pane.getViewport().setScrollMode(JViewport.SIMPLE_SCROLL_MODE);
        slim(pane.getVerticalScrollBar());
        return pane;
    }

    /** Replaces a scroll bar's arrows and track with a single slim thumb. */
    static void slim(JScrollBar bar) {
        bar.setUI(new SlimScrollBar());
        bar.setOpaque(false);
        bar.setUnitIncrement(18);
        bar.setPreferredSize(new Dimension(9, 0));
    }

    /** A small filled circle used as a status light beside a label. */
    static Icon dot(Color color) {
        return new Icon() {
            @Override public void paintIcon(Component component, Graphics graphics, int x, int y) {
                Graphics2D g = smooth(graphics);
                g.setColor(color);
                g.fillOval(x, y, 8, 8);
                g.dispose();
            }

            @Override public int getIconWidth() {
                return 8;
            }

            @Override public int getIconHeight() {
                return 8;
            }
        };
    }

    /** Styles the pieces Swing draws itself, such as tool tips. Call once before the window opens. */
    static void install() {
        UIManager.put("ToolTip.background", new ColorUIResource(dark ? new Color(0x2C2D31) : Color.WHITE));
        UIManager.put("ToolTip.foreground", new ColorUIResource(INK));
        UIManager.put("ToolTip.font", new FontUIResource(font(12, false)));
        UIManager.put("ToolTip.border", BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(dark ? new Color(255, 255, 255, 40) : new Color(0, 0, 0, 40)),
                BorderFactory.createEmptyBorder(5, 9, 5, 9)));
    }

    /** A text cursor that is never shown and does not follow the mouse, for text that is only read. */
    private static final class StillCaret extends DefaultCaret {
        @Override public boolean isVisible() {
            return false;
        }

        @Override public boolean isSelectionVisible() {
            return false;
        }

        @Override public void paint(Graphics graphics) { }

        @Override public void mousePressed(MouseEvent event) { }

        @Override public void mouseReleased(MouseEvent event) { }

        @Override public void mouseClicked(MouseEvent event) { }

        @Override public void mouseDragged(MouseEvent event) { }

        @Override public void focusGained(FocusEvent event) { }
    }

    private static final class SlimScrollBar extends BasicScrollBarUI {
        @Override protected JButton createDecreaseButton(int orientation) {
            return none();
        }

        @Override protected JButton createIncreaseButton(int orientation) {
            return none();
        }

        private static JButton none() {
            JButton button = new JButton();
            Dimension nothing = new Dimension(0, 0);
            button.setPreferredSize(nothing);
            button.setMinimumSize(nothing);
            button.setMaximumSize(nothing);
            return button;
        }

        @Override protected void paintTrack(Graphics g, JComponent c, Rectangle bounds) { }

        @Override protected void paintThumb(Graphics graphics, JComponent c, Rectangle bounds) {
            if (bounds.isEmpty() || !scrollbar.isEnabled()) {
                return;
            }
            Graphics2D g = smooth(graphics);
            int strength = isThumbRollover() ? 150 : 90;
            g.setColor(dark ? new Color(235, 235, 245, strength) : new Color(60, 60, 67, strength));
            g.fillRoundRect(bounds.x + 2, bounds.y + 2, bounds.width - 4, bounds.height - 4, 5, 5);
            g.dispose();
        }
    }
}
