package org.accessgraph.view;

import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridBagLayout;
import java.awt.Point;
import java.awt.RenderingHints;
import java.awt.event.HierarchyEvent;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.util.Arrays;
import java.util.function.BiPredicate;
import javax.swing.Box;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JTextField;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.Timer;

/**
 * The sign-in screen: a glass card floating over a small transit map. The lines draw themselves when the
 * screen appears and trains then run along them, which also gives the glass something to show through it.
 */
final class LoginPanel extends JPanel implements Glass.Backdrop {
    private final JTextField username = Fields.text(19);
    private final JPasswordField password = Fields.password(19);
    private final JLabel feedback = Ui.label(" ", 13, false);
    private final BiPredicate<String, char[]> signIn;
    private final TransitLines lines = new TransitLines();
    private final GlassSurface card = new GlassSurface(new BorderLayout(), 32, 24, 0.6f, 0.4f);
    private final Stack form = new Stack(0, 30, 32, 22, 32);
    private final Timer clock = Anim.loop(33, this::tick);
    private BufferedImage frosted;
    private boolean frostedStale = true;
    private long shownAt = System.nanoTime();

    LoginPanel(String demoUsername, String demoPassword, BiPredicate<String, char[]> signIn) {
        super(new GridBagLayout());
        this.signIn = signIn;
        setBackground(Ui.PAPER);

        JLabel name = Ui.label("AccessGraph", 28, true);
        name.setFont(Ui.display(28));
        name.setHorizontalAlignment(SwingConstants.CENTER);
        JLabel subtitle = Ui.label("Toronto transit map", 14, false);
        subtitle.setForeground(Ui.MUTED);
        subtitle.setHorizontalAlignment(SwingConstants.CENTER);

        GlassButton submit = new GlassButton("Sign in", GlassButton.Kind.TINT).height(42);
        submit.setFont(Ui.semibold(15));
        submit.addActionListener(event -> submit());
        password.addActionListener(event -> submit());
        username.addActionListener(event -> password.requestFocusInWindow());

        feedback.setForeground(Ui.ERROR);
        feedback.setHorizontalAlignment(SwingConstants.CENTER);
        feedback.getAccessibleContext().setAccessibleName("Sign-in feedback");

        JLabel demo = Ui.label("Demo account", 12, false);
        demo.setFont(Ui.semibold(12));
        demo.setForeground(Ui.MUTED);
        demo.setHorizontalAlignment(SwingConstants.CENTER);
        JLabel credentials = Ui.label(demoUsername + " / " + demoPassword, 14, false);
        credentials.setHorizontalAlignment(SwingConstants.CENTER);
        credentials.getAccessibleContext().setAccessibleName(
                "Demo username " + demoUsername + ". Demo password " + demoPassword);
        final JComponent divider = Ui.hairline();

        form.add(new AppIcon());
        form.add(Box.createVerticalStrut(10));
        form.add(name);
        form.add(subtitle);
        form.add(Box.createVerticalStrut(18));
        addField("Username", username);
        form.add(Box.createVerticalStrut(8));
        addField("Password", password);
        form.add(Box.createVerticalStrut(16));
        form.add(submit);
        form.add(Box.createVerticalStrut(6));
        form.add(feedback);
        form.add(Box.createVerticalStrut(6));
        form.add(divider);
        form.add(Box.createVerticalStrut(12));
        form.add(demo);
        form.add(Box.createVerticalStrut(2));
        form.add(credentials);

        card.followPointer();
        card.add(form, BorderLayout.CENTER);
        card.setPreferredSize(new Dimension(380 + 2 * card.pad(), form.getPreferredSize().height + 2 * card.pad()));
        add(card);

        // Play the arrival each time the screen comes into view: at start-up and again after signing out.
        addHierarchyListener(event -> {
            if ((event.getChangeFlags() & HierarchyEvent.SHOWING_CHANGED) == 0) {
                return;
            }
            if (isShowing()) {
                arrive();
            } else {
                clock.stop();
            }
        });
    }

    void focusUsername() {
        username.requestFocusInWindow();
    }

    private void arrive() {
        shownAt = System.nanoTime();
        clock.start();
        card.enter(250, 0, 28);
        form.playEnter();
    }

    private void tick() {
        frostedStale = true;
        repaint();
    }

    /** Seconds since the screen appeared; far enough along that everything is drawn when motion is reduced. */
    private double seconds() {
        return clock.isRunning() ? (System.nanoTime() - shownAt) / 1e9 : 60;
    }

    private void submit() {
        char[] secret = password.getPassword();
        try {
            if (signIn.test(username.getText(), secret)) {
                feedback.setText(" ");
                username.setText("");
            } else {
                feedback.setText("Check your username and password.");
                card.shake();
                password.requestFocusInWindow();
            }
        } finally {
            Arrays.fill(secret, '\0');
            password.setText("");
        }
    }

    private void addField(String name, JTextField field) {
        JLabel label = Ui.header(name);
        label.setLabelFor(field);
        form.add(label);
        form.add(Box.createVerticalStrut(6));
        form.add(field);
    }

    @Override protected void paintComponent(Graphics graphics) {
        super.paintComponent(graphics);
        Graphics2D g = Ui.smooth(graphics);
        try {
            lines.paint(g, getWidth(), getHeight(), seconds(), clock.isRunning());
        } finally {
            g.dispose();
        }
    }

    /** The transit map as seen through the card: a blurred copy, lined up behind it. */
    @Override public boolean paintBehind(Graphics2D pane, JComponent over) {
        if (getWidth() < 1 || getHeight() < 1) {
            return false;
        }
        BufferedImage buffer = Glass.snapshot(frosted, getWidth(), getHeight());
        if (buffer != frosted || frostedStale) {
            frosted = buffer;
            frostedStale = false;
            Graphics2D g = frosted.createGraphics();
            try {
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.scale(frosted.getWidth() / (double) getWidth(), frosted.getHeight() / (double) getHeight());
                g.setColor(getBackground());
                g.fillRect(0, 0, getWidth(), getHeight());
                lines.paint(g, getWidth(), getHeight(), seconds(), clock.isRunning());
            } finally {
                g.dispose();
            }
            Glass.frost(frosted);
        }
        Point origin = SwingUtilities.convertPoint(this, 0, 0, over);
        pane.drawImage(frosted, origin.x, origin.y, getWidth(), getHeight(), null);
        return true;
    }

    /** The app's mark: a short route with a stop at each end, on a rounded tile of the accent colour. */
    private static final class AppIcon extends JComponent {
        private static final int SIZE = 64;

        AppIcon() {
            setPreferredSize(new Dimension(SIZE, SIZE + 8));
        }

        @Override protected void paintComponent(Graphics graphics) {
            Graphics2D g = Ui.smooth(graphics);
            try {
                double left = (getWidth() - SIZE) / 2.0;
                RoundRectangle2D tile = new RoundRectangle2D.Double(left, 0, SIZE, SIZE, 36, 36);
                Glass.shadow(g, tile, 9, 0.4f, 5, Ui.ACCENT);
                g.setColor(Ui.ACCENT);
                g.fill(tile);
                g.setStroke(new BasicStroke(1f));
                g.setColor(Glass.white(0.4f));
                g.draw(Glass.inset(tile, 0.75));
                Path2D route = new Path2D.Double();
                route.moveTo(left + 19, 45);
                route.lineTo(left + 19, 32);
                route.lineTo(left + 32, 20);
                route.lineTo(left + 45, 20);
                g.setStroke(new BasicStroke(5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g.setColor(Color.WHITE);
                g.draw(route);
                g.fill(new Ellipse2D.Double(left + 13, 39, 12, 12));
                g.fill(new Ellipse2D.Double(left + 39, 14, 12, 12));
            } finally {
                g.dispose();
            }
        }
    }

    /** Four transit lines with their stops, drawn on a 1050 by 700 sheet that is scaled to cover the screen. */
    private static final class TransitLines {
        private static final double SHEET_WIDTH = 1050;
        private static final double SHEET_HEIGHT = 700;
        private static final Color[] COLORS = {new Color(0x2E8BFF), new Color(0x34C759), new Color(0xFF9F0A),
                new Color(0xBF5AF2)};
        /** The ring of a stop where lines meet; the stops are white discs in either appearance. */
        private static final Color INTERCHANGE = new Color(0x1D1D1F);
        private static final double[][][] ROUTES = {
                {{-20, 500}, {250, 500}, {390, 360}, {1070, 360}},
                {{180, -20}, {180, 180}, {300, 300}, {300, 420}, {580, 720}},
                {{860, -20}, {860, 230}, {760, 330}, {760, 720}},
                {{-20, 150}, {420, 150}, {560, 290}, {760, 290}, {900, 150}, {1070, 150}}};
        /** Each stop: x, y, and the line it belongs to, or -1 for an interchange between lines. */
        private static final double[][] STOPS = {{120, 500, 0}, {920, 360, 0}, {180, 50, 1}, {300, 300, 1},
                {860, 80, 2}, {760, 560, 2}, {60, 150, 3}, {980, 150, 3}, {180, 150, -1}, {314, 436, -1},
                {860, 190, -1}, {760, 360, -1}};
        private static final double[] TRAIN_SECONDS = {7, 9, 6, 8};

        /** Paints the lines as they look {@code seconds} after the screen appeared. */
        void paint(Graphics2D g, int width, int height, double seconds, boolean moving) {
            double scale = Math.max(width / SHEET_WIDTH, height / SHEET_HEIGHT);
            Graphics2D sheet = (Graphics2D) g.create();
            sheet.translate((width - SHEET_WIDTH * scale) / 2, (height - SHEET_HEIGHT * scale) / 2);
            sheet.scale(scale, scale);
            for (int line = 0; line < ROUTES.length; line++) {
                double drawn = Anim.SMOOTH.at(Math.max(0, Math.min(1, (seconds - 0.15 * line) / 1.6)));
                sheet.setStroke(new BasicStroke(14f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                sheet.setColor(COLORS[line]);
                sheet.draw(stretch(ROUTES[line], 0, drawn));
                if (moving && seconds > 2) {
                    double along = (seconds - 2 + line * 1.3) % TRAIN_SECONDS[line] / TRAIN_SECONDS[line];
                    sheet.setStroke(new BasicStroke(5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                    sheet.setColor(Glass.white(0.95f));
                    sheet.draw(stretch(ROUTES[line], along, Math.min(1, along + 0.035)));
                }
            }
            for (int stop = 0; stop < STOPS.length; stop++) {
                double grown = Anim.SPRING.at(Math.max(0, Math.min(1, (seconds - 1.2 - 0.05 * stop) / 0.5)));
                if (grown <= 0) {
                    continue;
                }
                boolean interchange = STOPS[stop][2] < 0;
                double radius = (interchange ? 12 : 9) * grown;
                Ellipse2D mark = new Ellipse2D.Double(STOPS[stop][0] - radius, STOPS[stop][1] - radius, 2 * radius,
                        2 * radius);
                sheet.setColor(Color.WHITE);
                sheet.fill(mark);
                sheet.setStroke(new BasicStroke(5f));
                sheet.setColor(interchange ? INTERCHANGE : COLORS[(int) STOPS[stop][2]]);
                sheet.draw(mark);
            }
            sheet.dispose();
        }

        /** The part of a route between two fractions of its length. */
        private static Path2D stretch(double[][] route, double from, double to) {
            double total = 0;
            for (int index = 1; index < route.length; index++) {
                total += Math.hypot(route[index][0] - route[index - 1][0], route[index][1] - route[index - 1][1]);
            }
            Path2D path = new Path2D.Double();
            double start = from * total;
            double end = to * total;
            double passed = 0;
            boolean begun = false;
            for (int index = 1; index < route.length && passed < end; index++) {
                double[] a = route[index - 1];
                double[] b = route[index];
                double length = Math.hypot(b[0] - a[0], b[1] - a[1]);
                double first = Math.max(start, passed);
                double last = Math.min(end, passed + length);
                if (last > first && length > 0) {
                    double head = (first - passed) / length;
                    double tail = (last - passed) / length;
                    if (!begun) {
                        path.moveTo(a[0] + (b[0] - a[0]) * head, a[1] + (b[1] - a[1]) * head);
                        begun = true;
                    }
                    path.lineTo(a[0] + (b[0] - a[0]) * tail, a[1] + (b[1] - a[1]) * tail);
                }
                passed += length;
            }
            return path;
        }
    }
}
