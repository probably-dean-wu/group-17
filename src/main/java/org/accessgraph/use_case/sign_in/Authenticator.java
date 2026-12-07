package org.accessgraph.use_case.sign_in;

/** Checks a username and password. */
@FunctionalInterface
public interface Authenticator {
    boolean matches(String username, char[] password);
}
