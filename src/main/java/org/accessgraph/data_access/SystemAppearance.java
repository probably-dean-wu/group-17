package org.accessgraph.data_access;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import org.accessgraph.interface_adapter.AppearanceGateway;

/**
 * Reads the light or dark appearance chosen in the system's settings: the app mode on Windows and the
 * interface style on macOS. Starting the application with {@code -Daccessgraph.appearance=light} or
 * {@code dark} overrides the system. Other systems, and any trouble asking, give a light appearance.
 */
public final class SystemAppearance implements AppearanceGateway {
    private static final String WINDOWS_KEY = "HKCU\\Software\\Microsoft\\Windows\\CurrentVersion\\Themes\\Personalize";

    @Override
    public boolean prefersDark() {
        String chosen = System.getProperty("accessgraph.appearance", "").toLowerCase(Locale.ROOT);
        if (chosen.equals("dark") || chosen.equals("light")) {
            return chosen.equals("dark");
        }
        String system = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        try {
            if (system.contains("win")) {
                return windowsSaysDark(ask("reg", "query", WINDOWS_KEY, "/v", "AppsUseLightTheme"));
            }
            if (system.contains("mac")) {
                return macSaysDark(ask("defaults", "read", "-g", "AppleInterfaceStyle"));
            }
        } catch (IOException exception) {
            // Not knowing is treated as light, the appearance every system starts with.
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        }
        return false;
    }

    /** Windows keeps a number that is 0 when apps should be dark and 1 when they should be light. */
    static boolean windowsSaysDark(String answer) {
        return answer.matches("(?s).*AppsUseLightTheme\\s+REG_DWORD\\s+0x0+\\s*");
    }

    /** macOS answers "Dark" in dark mode, and has no such setting at all in light mode. */
    static boolean macSaysDark(String answer) {
        return answer.trim().equalsIgnoreCase("Dark");
    }

    private static String ask(String... command) throws IOException, InterruptedException {
        Process process = new ProcessBuilder(command).redirectError(ProcessBuilder.Redirect.DISCARD).start();
        process.getOutputStream().close();
        String answer = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        if (!process.waitFor(3, TimeUnit.SECONDS)) {
            process.destroyForcibly();
        }
        return answer;
    }
}
