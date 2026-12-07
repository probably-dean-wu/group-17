package org.accessgraph.view;

import javax.accessibility.AccessibleContext;
import javax.accessibility.AccessibleRole;
import javax.swing.JComponent;

/**
 * A component that paints itself. A plain Swing component tells assistive technology nothing about itself,
 * so this one is given a role and says in words what it is showing.
 */
abstract class Painted extends JComponent {
    private final AccessibleRole role;

    Painted(AccessibleRole role) {
        this.role = role;
        setOpaque(false);
    }

    /** What the component is and what it shows at the moment, as it should be read out. */
    abstract String described();

    @Override public AccessibleContext getAccessibleContext() {
        if (accessibleContext == null) {
            accessibleContext = new AccessibleJComponent() {
                @Override public AccessibleRole getAccessibleRole() {
                    return role;
                }

                @Override public String getAccessibleName() {
                    return described();
                }
            };
        }
        return accessibleContext;
    }
}
