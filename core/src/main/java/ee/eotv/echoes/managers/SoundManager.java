package ee.eotv.echoes.managers;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.audio.Music;
import com.badlogic.gdx.audio.Sound;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.utils.Disposable;
import ee.eotv.echoes.util.GameLog;

public class SoundManager implements Disposable {
    private static final String LOG_SOURCE = "SoundManager";
    private static final float CHASE_BLEND_IN_SPEED = 1.8f;
    private static final float CHASE_BLEND_OUT_SPEED = 0.9f;

    private Sound stepSound;
    private Sound throwSound;
    private Sound hitSound;
    private Sound collectSound;
    private Sound doorSound;
    private Sound lightOnSound;
    private Sound lightOffSound;
    private Sound dynamoSound;
    private Sound clickSound;

    private Music menuMusic;
    private Music gameplayAmbientMusic;
    private Music gameplayChaseMusic;
    private float gameplayChaseBlend = 0f;
    private boolean gameplayMusicActive = false;
    private boolean gameplayMusicPaused = false;

    public SoundManager() {
        try {
            stepSound = loadSound("sounds/step.wav");
            throwSound = loadSound("sounds/throw.wav");
            hitSound = loadSound("sounds/hit.wav");
            collectSound = loadSound("sounds/collect.wav");
            doorSound = loadSound("sounds/door.wav");
            lightOnSound = loadRequiredSound("sounds/light_on.wav");
            lightOffSound = loadRequiredSound("sounds/light_off.wav");
            dynamoSound = loadSound("sounds/dynamo.wav");
            clickSound = loadSound("sounds/click.wav");

            menuMusic = loadMusic("sounds/menu_music.wav");
            gameplayAmbientMusic = loadMusic("sounds/gameplay_ambient.wav");
            gameplayChaseMusic = loadMusic("sounds/gameplay_chase.wav");
        } catch (Exception e) {
            GameLog.warn(LOG_SOURCE, "Failed to load one or more audio assets: " + e.getMessage());
        }
    }

    private Sound loadSound(String path) {
        if (!Gdx.files.internal(path).exists()) {
            return null;
        }
        return Gdx.audio.newSound(Gdx.files.internal(path));
    }

    private Sound loadRequiredSound(String path) {
        Sound sound = loadSound(path);
        if (sound == null) {
            GameLog.warn(LOG_SOURCE, "Missing sound asset: " + path);
        }
        return sound;
    }

    private Music loadMusic(String path) {
        if (!Gdx.files.internal(path).exists()) {
            return null;
        }
        return Gdx.audio.newMusic(Gdx.files.internal(path));
    }

    public void playStep() {
        playStep(0.3f);
    }

    public void playStep(float volume) {
        if (stepSound != null) {
            long id = stepSound.play(scaleSfx(volume));
            stepSound.setPitch(id, MathUtils.random(0.9f, 1.1f));
        }
    }

    public void playThrow() {
        playThrow(1.0f);
    }

    public void playThrow(float volume) {
        if (throwSound != null) throwSound.play(scaleSfx(volume));
    }

    public void playHit() {
        playHit(0.8f);
    }

    public void playHit(float volume) {
        if (hitSound != null) hitSound.play(scaleSfx(volume));
    }

    public void playCollect() {
        playCollect(0.6f);
    }

    public void playCollect(float volume) {
        if (collectSound != null) collectSound.play(scaleSfx(volume));
    }

    public void playDoor() {
        playDoor(1.0f);
    }

    public void playDoor(float volume) {
        if (doorSound != null) doorSound.play(scaleSfx(volume));
    }

    public void playLightOn() {
        playLightOn(0.5f);
    }

    public void playLightOn(float volume) {
        if (lightOnSound != null) lightOnSound.play(scaleSfx(volume));
    }

    public void playLightOff() {
        playLightOff(0.5f);
    }

    public void playLightOff(float volume) {
        if (lightOffSound != null) lightOffSound.play(scaleSfx(volume));
    }

    public void playDynamo() {
        playDynamo(0.7f);
    }

    public void playDynamo(float volume) {
        if (dynamoSound != null) dynamoSound.play(scaleSfx(volume));
    }

    public void playClick() {
        if (clickSound != null) clickSound.play(scaleSfx(1.0f));
    }

    public void playMenuMusic() {
        stopGameplayMusic();
        if (menuMusic != null) {
            menuMusic.setLooping(true);
            menuMusic.setVolume(scaleMusic(1f));
            if (!menuMusic.isPlaying()) {
                menuMusic.play();
            }
        }
    }

    public void startGameplayMusic() {
        stopMenuMusic();
        gameplayChaseBlend = 0f;
        gameplayMusicActive = true;

        if (gameplayAmbientMusic != null) {
            gameplayAmbientMusic.setLooping(true);
            if (!gameplayAmbientMusic.isPlaying()) {
                gameplayAmbientMusic.play();
            }
        }
        if (gameplayChaseMusic != null) {
            gameplayChaseMusic.setLooping(true);
            if (!gameplayChaseMusic.isPlaying()) {
                gameplayChaseMusic.play();
            }
        }
        refreshVolumes();
    }

    public void updateGameplayMusic(float delta, float chaseIntensity) {
        if (!gameplayMusicActive) return;
        float target = clamp01(chaseIntensity);
        float speed = target > gameplayChaseBlend ? CHASE_BLEND_IN_SPEED : CHASE_BLEND_OUT_SPEED;
        gameplayChaseBlend = MathUtils.lerp(gameplayChaseBlend, target, clamp01(delta * speed));
        applyGameplayMixVolumes();
    }

    public void setGameplayMusicPaused(boolean paused) {
        if (gameplayMusicPaused == paused) return;
        gameplayMusicPaused = paused;
        applyGameplayMixVolumes();
    }

    public void stopGameplayMusic() {
        gameplayMusicActive = false;
        gameplayChaseBlend = 0f;
        if (gameplayAmbientMusic != null && gameplayAmbientMusic.isPlaying()) {
            gameplayAmbientMusic.stop();
        }
        if (gameplayChaseMusic != null && gameplayChaseMusic.isPlaying()) {
            gameplayChaseMusic.stop();
        }
    }

    public void refreshVolumes() {
        if (menuMusic != null && menuMusic.isPlaying()) {
            menuMusic.setVolume(scaleMusic(1f));
        }
        applyGameplayMixVolumes();
    }

    private void applyGameplayMixVolumes() {
        float pauseGain = gameplayMusicPaused ? 0f : 1f;
        if (gameplayAmbientMusic != null && gameplayAmbientMusic.isPlaying()) {
            gameplayAmbientMusic.setVolume(scaleMusic((1f - gameplayChaseBlend) * pauseGain));
        }
        if (gameplayChaseMusic != null && gameplayChaseMusic.isPlaying()) {
            gameplayChaseMusic.setVolume(scaleMusic(gameplayChaseBlend * pauseGain));
        }
    }

    private float scaleSfx(float baseVolume) {
        return clamp01(baseVolume) * SettingsManager.getMasterVolume() * SettingsManager.getSfxVolume();
    }

    private float scaleMusic(float baseVolume) {
        return clamp01(baseVolume) * SettingsManager.getMasterVolume() * SettingsManager.getMusicVolume();
    }

    private float clamp01(float value) {
        return Math.max(0f, Math.min(1f, value));
    }

    private void playSpatial(Sound sound, float baseVolume, float srcX, float srcY, float listenerX, float listenerY,
                             float maxDistance, boolean randomPitch) {
        if (sound == null) return;
        float dx = srcX - listenerX;
        float dy = srcY - listenerY;
        float dist = (float) Math.sqrt(dx * dx + dy * dy);
        if (dist > maxDistance) return;

        float distanceGain = Math.max(0.05f, 1f - (dist / Math.max(0.001f, maxDistance)));
        float finalVolume = scaleSfx(baseVolume * distanceGain);
        if (finalVolume <= 0f) return;

        float panRange = Math.max(3f, maxDistance * 0.5f);
        float pan = MathUtils.clamp(dx / panRange, -1f, 1f);

        long id = sound.play(finalVolume);
        if (id == -1L) return;
        sound.setPan(id, pan, finalVolume);
        if (randomPitch) {
            sound.setPitch(id, MathUtils.random(0.9f, 1.1f));
        }
    }

    public void playStepAt(float srcX, float srcY, float listenerX, float listenerY, float baseVolume, float maxDistance) {
        playSpatial(stepSound, baseVolume, srcX, srcY, listenerX, listenerY, maxDistance, true);
    }

    public void playThrowAt(float srcX, float srcY, float listenerX, float listenerY, float baseVolume, float maxDistance) {
        playSpatial(throwSound, baseVolume, srcX, srcY, listenerX, listenerY, maxDistance, false);
    }

    public void playHitAt(float srcX, float srcY, float listenerX, float listenerY, float baseVolume, float maxDistance) {
        playSpatial(hitSound, baseVolume, srcX, srcY, listenerX, listenerY, maxDistance, false);
    }

    public void playCollectAt(float srcX, float srcY, float listenerX, float listenerY, float baseVolume, float maxDistance) {
        playSpatial(collectSound, baseVolume, srcX, srcY, listenerX, listenerY, maxDistance, false);
    }

    public void playDoorAt(float srcX, float srcY, float listenerX, float listenerY, float baseVolume, float maxDistance) {
        playSpatial(doorSound, baseVolume, srcX, srcY, listenerX, listenerY, maxDistance, false);
    }

    public void playLightOnAt(float srcX, float srcY, float listenerX, float listenerY, float baseVolume, float maxDistance) {
        playSpatial(lightOnSound, baseVolume, srcX, srcY, listenerX, listenerY, maxDistance, false);
    }

    public void playLightOffAt(float srcX, float srcY, float listenerX, float listenerY, float baseVolume, float maxDistance) {
        playSpatial(lightOffSound, baseVolume, srcX, srcY, listenerX, listenerY, maxDistance, false);
    }

    public void playDynamoAt(float srcX, float srcY, float listenerX, float listenerY, float baseVolume, float maxDistance) {
        playSpatial(dynamoSound, baseVolume, srcX, srcY, listenerX, listenerY, maxDistance, false);
    }

    public void stopMenuMusic() {
        if (menuMusic != null && menuMusic.isPlaying()) {
            menuMusic.stop();
        }
    }

    @Override
    public void dispose() {
        if (stepSound != null) stepSound.dispose();
        if (throwSound != null) throwSound.dispose();
        if (hitSound != null) hitSound.dispose();
        if (collectSound != null) collectSound.dispose();
        if (doorSound != null) doorSound.dispose();
        if (lightOnSound != null) lightOnSound.dispose();
        if (lightOffSound != null) lightOffSound.dispose();
        if (dynamoSound != null) dynamoSound.dispose();
        if (clickSound != null) clickSound.dispose();
        if (menuMusic != null) menuMusic.dispose();
        if (gameplayAmbientMusic != null) gameplayAmbientMusic.dispose();
        if (gameplayChaseMusic != null) gameplayChaseMusic.dispose();
    }
}
