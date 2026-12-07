package org.accessgraph.data_access;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import org.accessgraph.entity.GeoPosition;
import org.accessgraph.use_case.station_map.LocationGateway;

/**
 * Reads the device's position from the operating system's own location service: the Windows location
 * service on Windows and Location Services on macOS. The system asks the user, or follows what they chose in
 * its settings, so the application never sees a position the user has not allowed.
 *
 * <p>Java has no location interface of its own, so a small helper script that ships with the application is
 * run by a tool every installation of the system has (PowerShell, or {@code osascript}). The helper prints a
 * line for each new fix, and this class turns the lines into positions.
 */
public final class SystemLocationGateway implements LocationGateway {
    /** Starts the helper for one kind of system. */
    interface Launcher {
        Process launch() throws IOException;
    }

    private static final URI WINDOWS_SETTINGS = URI.create("ms-settings:privacy-location");
    private static final URI MAC_SETTINGS =
            URI.create("x-apple.systempreferences:com.apple.preference.security?Privacy_LocationServices");
    private final Launcher launcher;
    private final URI settings;
    private Process helper;
    private long session;

    /** Uses the location service of the system the application is running on. */
    public SystemLocationGateway() {
        this(launcherFor(System.getProperty("os.name", "")), settingsFor(System.getProperty("os.name", "")));
    }

    SystemLocationGateway(Launcher launcher, URI settings) {
        this.launcher = launcher;
        this.settings = settings;
    }

    @Override
    public synchronized void start(Listener listener) throws IOException {
        stop();
        if (launcher == null) {
            throw new IOException("This system has no location service the application can use.");
        }
        Process started = launcher.launch();
        long current = ++session;
        helper = started;
        Thread reader = new Thread(() -> read(started, current, listener), "accessgraph-location");
        reader.setDaemon(true);
        reader.start();
    }

    @Override
    public synchronized void stop() {
        session++;
        if (helper != null) {
            helper.destroyForcibly();
            helper = null;
        }
    }

    @Override
    public URI settings() {
        return settings;
    }

    private synchronized boolean current(long started) {
        return started == session;
    }

    private void read(Process process, long started, Listener listener) {
        try (BufferedReader lines = new BufferedReader(
                new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = lines.readLine()) != null) {
                if (!current(started)) {
                    return;
                }
                String[] words = line.trim().split("\\s+");
                if (words[0].equals("FIX") && words.length == 5) {
                    GeoPosition position = position(words);
                    if (position != null) {
                        listener.onPosition(position);
                    }
                } else if (words[0].equals("DENIED")) {
                    listener.onFailure(Failure.PERMISSION_DENIED);
                    return;
                } else if (words[0].equals("UNAVAILABLE")) {
                    listener.onFailure(Failure.UNAVAILABLE);
                }
            }
        } catch (IOException ended) {
            // Reading fails when the helper is stopped; what matters is whether that was asked for.
        } finally {
            process.destroyForcibly();
        }
        if (current(started)) {
            listener.onFailure(Failure.STOPPED);
        }
    }

    /** The position a line describes, or null if the line does not describe a possible one. */
    private static GeoPosition position(String[] words) {
        try {
            return new GeoPosition(Double.parseDouble(words[1]), Double.parseDouble(words[2]),
                    Double.parseDouble(words[3]), Instant.ofEpochMilli(Long.parseLong(words[4])));
        } catch (IllegalArgumentException damaged) {
            return null;
        }
    }

    static URI settingsFor(String system) {
        String name = system.toLowerCase(Locale.ROOT);
        return name.contains("win") ? WINDOWS_SETTINGS : name.contains("mac") ? MAC_SETTINGS : null;
    }

    /** How the helper is started on a system with this name, or null if there is no helper for it. */
    static Launcher launcherFor(String system) {
        String name = system.toLowerCase(Locale.ROOT);
        if (name.contains("win")) {
            return () -> run(windowsCommand(script("windows.ps1"), ProcessHandle.current().pid()));
        }
        if (name.contains("mac")) {
            return () -> run(List.of("/usr/bin/osascript", "-l", "JavaScript", "-e", script("macos.js")));
        }
        return null;
    }

    /**
     * The command that runs the Windows helper. The script is handed over encoded, as PowerShell asks for a
     * script on the command line to be, and is told which process is the application so that it can stop when
     * the application does.
     */
    static List<String> windowsCommand(String script, long applicationProcess) {
        String text = script.replace("PARENT_PID", Long.toString(applicationProcess));
        String encoded = Base64.getEncoder().encodeToString(text.getBytes(StandardCharsets.UTF_16LE));
        // Windows PowerShell is part of every Windows installation; its full path avoids running a lookalike.
        Path shell = Path.of(System.getenv().getOrDefault("SystemRoot", "C:\\Windows"), "System32",
                "WindowsPowerShell", "v1.0", "powershell.exe");
        return List.of(Files.isRegularFile(shell) ? shell.toString() : "powershell.exe", "-NoProfile",
                "-NonInteractive", "-EncodedCommand", encoded);
    }

    private static Process run(List<String> command) throws IOException {
        ProcessBuilder builder = new ProcessBuilder(command);
        builder.redirectError(ProcessBuilder.Redirect.DISCARD);
        Process process = builder.start();
        // The helper takes no input.
        process.getOutputStream().close();
        return process;
    }

    private static String script(String name) throws IOException {
        try (InputStream stream = SystemLocationGateway.class.getResourceAsStream("/location/" + name)) {
            if (stream == null) {
                throw new IOException("The location helper is missing from the application.");
            }
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
