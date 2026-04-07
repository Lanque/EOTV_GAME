package ee.eotv.echoes.util;

/**
 * Minimal logging helper with optional debug output.
 */
public final class GameLog {
    private static final boolean DEBUG_ENABLED = Boolean.parseBoolean(System.getProperty("echoes.debugLogs", "false"));

    private GameLog() {
    }

    public static void debug(String source, String message) {
        if (DEBUG_ENABLED) {
            System.out.println("[DEBUG][" + source + "] " + message);
        }
    }

    public static void info(String source, String message) {
        System.out.println("[INFO][" + source + "] " + message);
    }

    public static void warn(String source, String message) {
        System.out.println("[WARN][" + source + "] " + message);
    }

    public static void error(String source, String message) {
        System.err.println("[ERROR][" + source + "] " + message);
    }

    public static void error(String source, String message, Throwable error) {
        error(source, message + " (" + error.getClass().getSimpleName() + ": " + error.getMessage() + ")");
        if (error != null) {
            error.printStackTrace(System.err);
        }
    }
}
