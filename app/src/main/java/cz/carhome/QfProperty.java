package cz.carhome;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

/** Reads the unit's system properties. Starts a process, so never on the main thread. */
final class QfProperty {
    private QfProperty() { }

    /** The value, or empty when the property is missing or unreadable. */
    static String get(String name) {
        Process process = null;
        try {
            process = new ProcessBuilder("/system/bin/getprop", name).start();
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
                String value = reader.readLine();
                return value == null ? "" : value.trim();
            }
        } catch (IOException | SecurityException e) {
            return "";
        } finally {
            if (process != null) process.destroy();
        }
    }
}
