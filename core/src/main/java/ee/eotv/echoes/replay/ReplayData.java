package ee.eotv.echoes.replay;

import java.util.ArrayList;

public class ReplayData {
    public int version = 1;
    public String replayName;
    public String recordedAt;
    public int levelIndex;
    public float duration;
    public boolean victory;
    public boolean gameOver;
    public ArrayList<Frame> frames = new ArrayList<>();

    public static class Frame {
        public float time;
        public int levelIndex;
        public PlayerFrame player = new PlayerFrame();
        public ArrayList<EnemyFrame> enemies = new ArrayList<>();
        public ArrayList<ItemFrame> items = new ArrayList<>();
        public ArrayList<DoorFrame> doors = new ArrayList<>();
        public ArrayList<GeneratorFrame> generators = new ArrayList<>();
        public ArrayList<LeverFrame> levers = new ArrayList<>();
        public ArrayList<SoundPlateFrame> soundPlates = new ArrayList<>();
        public ArrayList<PressurePlateFrame> pressurePlates = new ArrayList<>();
        public ArrayList<AntidoteStationFrame> antidoteStations = new ArrayList<>();
        public boolean exitUnlocked;
    }

    public static class PlayerFrame {
        public float x;
        public float y;
        public float vx;
        public float vy;
        public boolean lightOn;
        public boolean running;
        public boolean moving;
        public float stamina;
        public float sanity;
        public int ammo;
        public boolean hasKeycard;
        public float aimAngle;
        public String role;
        public boolean downed;
        public float flashlightCharge;
        public boolean infiniteFlashlight;
        public boolean hasSlingshot;
        public boolean hasAntidote;
    }

    public static class EnemyFrame {
        public float x;
        public float y;
        public float vx;
        public float vy;
        public boolean facingRight;
        public boolean active;
        public boolean chasing;
        public boolean stunned;
    }

    public static class ItemFrame {
        public boolean active;
    }

    public static class DoorFrame {
        public boolean open;
    }

    public static class GeneratorFrame {
        public boolean repaired;
        public float progress;
    }

    public static class LeverFrame {
        public boolean activated;
        public float progress;
    }

    public static class SoundPlateFrame {
        public boolean activated;
    }

    public static class PressurePlateFrame {
        public boolean pressed;
        public boolean lockedOpen;
    }

    public static class AntidoteStationFrame {
        public boolean used;
        public float progress;
    }
}
