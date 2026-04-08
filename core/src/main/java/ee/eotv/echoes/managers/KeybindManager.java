package ee.eotv.echoes.managers;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.Preferences;

import java.util.LinkedHashMap;
import java.util.Map;

public final class KeybindManager {
    private KeybindManager() {}

    public enum Action {
        MOVE_UP("Move Up", Input.Keys.W),
        MOVE_DOWN("Move Down", Input.Keys.S),
        MOVE_LEFT("Move Left", Input.Keys.A),
        MOVE_RIGHT("Move Right", Input.Keys.D),
        RUN("Run", Input.Keys.SHIFT_LEFT),
        TOGGLE_FLASHLIGHT("Toggle Flashlight", Input.Keys.F),
        CRANK_FLASHLIGHT("Crank Flashlight", Input.Keys.R),
        INTERACT("Interact", Input.Keys.E),
        TOGGLE_REPLAY_RECORDING("Toggle Replay Recording", Input.Keys.F11),
        PAUSE("Pause", Input.Keys.ESCAPE);

        private final String label;
        private final int defaultKey;

        Action(String label, int defaultKey) {
            this.label = label;
            this.defaultKey = defaultKey;
        }

        public String getLabel() {
            return label;
        }

        public int getDefaultKey() {
            return defaultKey;
        }
    }

    private static final String PREFS_NAME = "EchoesKeybinds";
    private static final String KEY_PREFIX = "key_";

    private static Preferences prefs() {
        return Gdx.app.getPreferences(PREFS_NAME);
    }

    private static String prefKey(Action action) {
        return KEY_PREFIX + action.name();
    }

    public static int getKey(Action action) {
        return prefs().getInteger(prefKey(action), action.getDefaultKey());
    }

    public static void setKey(Action action, int keycode) {
        Preferences p = prefs();
        p.putInteger(prefKey(action), keycode);
        p.flush();
    }

    public static void resetToDefaults() {
        Preferences p = prefs();
        for (Action action : Action.values()) {
            p.putInteger(prefKey(action), action.getDefaultKey());
        }
        p.flush();
    }

    public static boolean isPressed(Action action) {
        return Gdx.input.isKeyPressed(getKey(action));
    }

    public static boolean isJustPressed(Action action) {
        return Gdx.input.isKeyJustPressed(getKey(action));
    }

    public static Map<Action, Integer> getAllBindings() {
        Map<Action, Integer> bindings = new LinkedHashMap<>();
        for (Action action : Action.values()) {
            bindings.put(action, getKey(action));
        }
        return bindings;
    }

    public static String keyName(int keycode) {
        return Input.Keys.toString(keycode);
    }
}
