package org.accessgraph.app;

import java.awt.GraphicsEnvironment;
import javax.swing.SwingUtilities;
import org.accessgraph.data_access.DemoAccount;
import org.accessgraph.data_access.SystemAppearance;
import org.accessgraph.view.AccessGraphFrame;

/** Starts AccessGraph: the desktop app that plans accessible TTC journeys. */
public final class Main {
    private Main() { }

    /** Opens the AccessGraph window, or prints how to run the app when asked with --help. */
    public static void main(String[] args) {
        if (args.length == 1 && ("--help".equals(args[0]) || "-h".equals(args[0]))) {
            System.out.println("AccessGraph map demo\nRun java -jar target/accessgraph.jar with Java 11 or newer.\n"
                    + "Demo username " + DemoAccount.USERNAME + ", password " + DemoAccount.PASSWORD + ".\n"
                    + "The map centers on your device when location is on for apps in the system settings.");
            return;
        }
        if (GraphicsEnvironment.isHeadless()) {
            System.err.println("AccessGraph requires a graphical desktop to open its Swing window. "
                    + "Run mvn test for headless verification.");
            System.exit(1);
        }
        // The window follows the light or dark appearance chosen in the system's settings.
        SystemAppearance appearance = new SystemAppearance();
        boolean dark = appearance.prefersDark();
        SwingUtilities.invokeLater(() -> {
            AccessGraphFrame.useAppearance(dark);
            new AccessGraphFrame(AppFactory.createPanel(), appearance).setVisible(true);
        });
    }
}
