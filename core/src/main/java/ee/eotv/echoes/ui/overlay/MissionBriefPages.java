package ee.eotv.echoes.ui.overlay;

/**
 * Centralized mission brief pages for singleplayer and multiplayer.
 */
public final class MissionBriefPages {
    private MissionBriefPages() {
    }

    public static String[] forSingleplayer(int page) {
        switch (page) {
            case 0:
                return new String[]{
                    "MISSION BRIEF I",
                    "Something ruptured in the lower levels of the Aeterna facility.",
                    "The generators failed, plunging the entire sector into absolute darkness.",
                    "You are trapped.",
                    "Continue: SPACE / ENTER / E"
                };
            case 1:
                return new String[]{
                    "MISSION BRIEF II",
                    "Something moves in the dark. It cannot see, but it hears every step.",
                    "Your objective: restore power, find the exit, and stay alive.",
                    "Silence is your only weapon. Light is a risk.",
                    "Continue: SPACE / ENTER / E"
                };
            case 2:
            default:
                return new String[]{
                    "CONTROLS",
                    "Move: WASD  |  Sprint: SHIFT  |  Interact: E",
                    "Flashlight: F  |  Charge Dynamo: Hold R",
                    "Throw Rock: Hold Left Mouse Button, release to throw",
                    "Close Brief: SPACE / ENTER / E  |  Menu / Skip: ESC"
                };
        }
    }

    public static String[] forMultiplayer(int page, boolean flashlightRole) {
        switch (page) {
            case 0:
                return new String[]{
                    "MISSION BRIEF I",
                    "Something ruptured in the lower levels of the Aeterna facility.",
                    "The generators failed, plunging the entire sector into absolute darkness.",
                    "You are trapped.",
                    "Continue: SPACE / ENTER / E"
                };
            case 1:
                return new String[]{
                    "MISSION BRIEF II",
                    "Something moves in the dark. It cannot see, but it hears every step.",
                    "Your objective: restore power, find the exit, and stay alive.",
                    "Silence is your only weapon. Light is a risk.",
                    "Continue: SPACE / ENTER / E"
                };
            case 2:
            default:
                String roleLine = flashlightRole
                    ? "Role: FLASHLIGHT  |  Flashlight: F  |  Charge Dynamo: Hold R"
                    : "Role: STONES  |  Throw Rock: Hold Left Mouse Button, release to throw";
                return new String[]{
                    "CONTROLS",
                    "Move: WASD  |  Sprint: SHIFT",
                    "Interact/Revive: E",
                    roleLine,
                    "Close Brief: SPACE / ENTER / E  |  Skip: ESC"
                };
        }
    }
}
