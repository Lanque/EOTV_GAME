package ee.eotv.echoes.managers;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.audio.Music; // Lisatud Music import
import com.badlogic.gdx.audio.Sound;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.utils.Disposable;

public class SoundManager implements Disposable {
    private Sound stepSound;
    private Sound throwSound;
    private Sound hitSound;
    private Sound collectSound;
    private Sound doorSound;
    private Sound lightOnSound;
    private Sound lightOffSound;
    private Sound dynamoSound;
    private Sound clickSound; // UUS: Click heli

    private Music menuMusic;  // UUS: Menüü muusika (Music tüüpi)
    private Music gameplayAmbientMusic;
    private Music gameplayChaseMusic;
    private float gameplayChaseBlend = 0f;
    private boolean gameplayMusicActive = false;
    private boolean gameplayMusicPaused = false;

    private static final float CHASE_BLEND_IN_SPEED = 1.8f;
    private static final float CHASE_BLEND_OUT_SPEED = 0.9f;

    public SoundManager() {
        // Üritame laadida helisid. Kui faile pole, püüame vea kinni.
        try {
            if (Gdx.files.internal("sounds/step.wav").exists())
                stepSound = Gdx.audio.newSound(Gdx.files.internal("sounds/step.wav"));

            if (Gdx.files.internal("sounds/throw.wav").exists())
                throwSound = Gdx.audio.newSound(Gdx.files.internal("sounds/throw.wav"));

            if (Gdx.files.internal("sounds/hit.wav").exists())
                hitSound = Gdx.audio.newSound(Gdx.files.internal("sounds/hit.wav"));

            if (Gdx.files.internal("sounds/collect.wav").exists())
                collectSound = Gdx.audio.newSound(Gdx.files.internal("sounds/collect.wav"));

            if (Gdx.files.internal("sounds/door.wav").exists())
                doorSound = Gdx.audio.newSound(Gdx.files.internal("sounds/door.wav"));

            // --- Valguse helid ---
            if (Gdx.files.internal("sounds/light_on.wav").exists()) {
                lightOnSound = Gdx.audio.newSound(Gdx.files.internal("sounds/light_on.wav"));
            } else {
                System.out.println("ERROR: light_on.wav not found!");
            }

            if (Gdx.files.internal("sounds/light_off.wav").exists()) {
                lightOffSound = Gdx.audio.newSound(Gdx.files.internal("sounds/light_off.wav"));
                System.out.println("OK: light_off.wav loaded successfully.");
            } else {
                System.out.println("ERROR: light_off.wav not found in assets/sounds!");
            }
            if (Gdx.files.internal("sounds/dynamo.wav").exists()) {
                dynamoSound = Gdx.audio.newSound(Gdx.files.internal("sounds/dynamo.wav"));
            }

            // --- UUS: Click heli ---
            if (Gdx.files.internal("sounds/click.wav").exists()) {
                clickSound = Gdx.audio.newSound(Gdx.files.internal("sounds/click.wav"));
            }

            // --- UUS: Menüü muusika ---
            // Muusika laetakse newMusic käsuga
            if (Gdx.files.internal("sounds/menu_music.wav").exists()) {
                menuMusic = Gdx.audio.newMusic(Gdx.files.internal("sounds/menu_music.wav"));
            }
            if (Gdx.files.internal("sounds/gameplay_ambient.wav").exists()) {
                gameplayAmbientMusic = Gdx.audio.newMusic(Gdx.files.internal("sounds/gameplay_ambient.wav"));
            }
            if (Gdx.files.internal("sounds/gameplay_chase.wav").exists()) {
                gameplayChaseMusic = Gdx.audio.newMusic(Gdx.files.internal("sounds/gameplay_chase.wav"));
            }

        } catch (Exception e) {
            System.out.println("WARNING: Failed to load sound files (missing files?). " + e.getMessage());
        }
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

    // --- UUS: Click meetod ---
    public void playClick() {
        if (clickSound != null) clickSound.play(scaleSfx(1.0f));
    }

    // --- UUS: Menüü muusika meetodid ---
    public void playMenuMusic() {
        stopGameplayMusic();
        if (menuMusic != null) {
            menuMusic.setLooping(true); // Paneb kordama
            menuMusic.setVolume(scaleMusic(1f));
            // Kontrollime, et muusika juba ei käiks, et vältida topeltkäivitamist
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

        // UUS: Vabastame uued ressursid
        if (clickSound != null) clickSound.dispose();
        if (menuMusic != null) menuMusic.dispose();
        if (gameplayAmbientMusic != null) gameplayAmbientMusic.dispose();
        if (gameplayChaseMusic != null) gameplayChaseMusic.dispose();
    }
}
