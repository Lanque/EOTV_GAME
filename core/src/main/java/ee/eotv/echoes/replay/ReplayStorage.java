package ee.eotv.echoes.replay;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.utils.Json;
import com.badlogic.gdx.utils.JsonWriter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

public final class ReplayStorage {
    private static final String REPLAY_DIR = "replays";
    private static final String REPLAY_EXTENSION = ".json";

    private ReplayStorage() {
    }

    public static final class ReplayFile {
        private final String fileName;
        private final ReplayData replayData;

        public ReplayFile(String fileName, ReplayData replayData) {
            this.fileName = fileName;
            this.replayData = replayData;
        }

        public String getFileName() {
            return fileName;
        }

        public ReplayData getReplayData() {
            return replayData;
        }
    }

    public static String save(ReplayData replayData) {
        FileHandle directory = Gdx.files.local(REPLAY_DIR);
        directory.mkdirs();
        String safeName = sanitizeName(replayData == null ? null : replayData.replayName);
        FileHandle file = directory.child(safeName + REPLAY_EXTENSION);
        Json json = new Json();
        json.setOutputType(JsonWriter.OutputType.json);
        file.writeString(json.prettyPrint(replayData), false, "UTF-8");
        return file.path();
    }

    public static ReplayData load(String fileName) {
        FileHandle file = Gdx.files.local(REPLAY_DIR).child(fileName);
        if (!file.exists()) {
            return null;
        }
        Json json = new Json();
        return json.fromJson(ReplayData.class, file.readString("UTF-8"));
    }

    public static boolean delete(String fileName) {
        if (fileName == null || fileName.trim().isEmpty()) {
            return false;
        }
        FileHandle file = Gdx.files.local(REPLAY_DIR).child(fileName);
        return file.exists() && file.delete();
    }

    public static List<ReplayFile> list() {
        FileHandle directory = Gdx.files.local(REPLAY_DIR);
        if (!directory.exists()) {
            return new ArrayList<>();
        }
        FileHandle[] files = directory.list(REPLAY_EXTENSION);
        Arrays.sort(files, Comparator.comparing(FileHandle::name).reversed());
        List<ReplayFile> result = new ArrayList<>();
        for (FileHandle file : files) {
            ReplayData replayData = null;
            try {
                Json json = new Json();
                replayData = json.fromJson(ReplayData.class, file.readString("UTF-8"));
            } catch (Exception ignored) {
                // Leave corrupted replays out of the menu instead of breaking the screen.
            }
            if (replayData != null && replayData.frames != null && !replayData.frames.isEmpty()) {
                result.add(new ReplayFile(file.name(), replayData));
            }
        }
        return result;
    }

    private static String sanitizeName(String value) {
        String fallback = "replay";
        if (value == null || value.trim().isEmpty()) {
            return fallback;
        }
        String sanitized = value.replaceAll("[^A-Za-z0-9._-]", "_");
        return sanitized.isEmpty() ? fallback : sanitized;
    }
}
