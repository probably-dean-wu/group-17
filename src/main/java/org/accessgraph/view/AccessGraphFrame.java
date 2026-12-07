package org.accessgraph.view;

import java.awt.Dimension;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import javax.swing.JFrame;
import org.accessgraph.interface_adapter.AppearanceGateway;

/** Desktop window; Swing components are constructed and updated on the event dispatch thread. */
public final class AccessGraphFrame extends JFrame {
    public AccessGraphFrame(AccessGraphPanel content) {
        this(content, null);
    }

    /**
     * Sets the light or dark appearance for everything built from here on. Call it before building the
     * panel the window will show, so that the panel is made in the right colours from the start.
     */
    public static void useAppearance(boolean dark) {
        Ui.setDark(dark);
    }

    /**
     * Creates the AccessGraph window around the given content.
     *
     * @param appearance says whether the system is set to a dark appearance; asked again whenever the window
     *                   comes to the front, so a change made in the system's settings is picked up. Null keeps
     *                   the appearance the window opened with.
     */
    public AccessGraphFrame(AccessGraphPanel content, AppearanceGateway appearance) {
        super("AccessGraph");
        Ui.install();
        if (appearance != null) {
            content.followSystemAppearance(appearance);
            addWindowListener(new WindowAdapter() {
                @Override public void windowActivated(WindowEvent event) {
                    content.systemAppearanceMayHaveChanged();
                }
            });
        }
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setContentPane(content);
        addWindowListener(new WindowAdapter() {
            @Override public void windowOpened(WindowEvent event) {
                content.focusSignIn();
            }

            @Override public void windowClosing(WindowEvent event) {
                content.close();
            }

            @Override public void windowClosed(WindowEvent event) {
                content.close();
            }
        });
        setMinimumSize(new Dimension(740, 520));
        setSize(1050, 700);
        setLocationRelativeTo(null);
    }
}
