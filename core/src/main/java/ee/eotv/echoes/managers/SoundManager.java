package ee.eotv.echoes.managers;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.audio.Music;
import com.badlogic.gdx.audio.Sound;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.utils.Disposable;
import ee.eotv.echoes.entities.Enemy;
import ee.eotv.echoes.entities.Generator;
import ee.eotv.echoes.util.GameLog;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.Map;

public class SoundManager implements Disposable {
    private static final String LOG_SOURCE = "SoundManager";
    private static final float GAMEPLAY_AMBIENT_VOLUME_MULTIPLIER = 0.1f;
    private static final float DYNAMO_VOLUME_MULTIPLIER = 0.45f;
    private static final float CHASE_BLEND_IN_SPEED = 1.8f;
    private static final float CHASE_BLEND_OUT_SPEED = 0.9f;
    private static final float WORLD_LOOP_FADE_SPEED = 3.5f;
    private static final float GENERATOR_UNDERWAY_MAX_DISTANCE = 11f;
    private static final float GENERATOR_UNDERWAY_BASE_VOLUME = 0.4f;
    private static final float GENERATOR_START_BASE_VOLUME = 0.75f;
    private static final float GENERATOR_START_MAX_DISTANCE = 15f;
    private static final float GENERATOR_START_SUPPRESS_SECONDS = 9.6f;
    private static final float GENERATOR_START_FADE_SPEED = 6f;
    private static final float HEARTBEAT_TRIGGER_RATIO = 0.35f;
    private static final float HEARTBEAT_CRITICAL_RATIO = 0.12f;
    private static final float HEARTBEAT_MAX_VOLUME = 0.55f;
    private static final float FLASHLIGHT_HUM_MAX_VOLUME = 0.08f;
    private static final float ENEMY_FOOTSTEPS_MAX_DISTANCE = 13f;
    private static final float ENEMY_FOOTSTEPS_BASE_VOLUME = 0.34f;
    private static final float ENEMY_FOOTSTEPS_MIN_SPEED = 0.25f;
    private static final float VENTILATION_MAX_DISTANCE = 12f;
    private static final float VENTILATION_BASE_VOLUME = 0.16f;
    private static final float WATERDROP_MAX_DISTANCE = 9f;
    private static final float WATERDROP_BASE_VOLUME = 0.13f;
    private static final float WATERPIPE_MAX_DISTANCE = 12f;
    private static final float WATERPIPE_BASE_VOLUME = 0.18f;
    private static final float ATMOSPHERIC_FADE_SPEED = 1.35f;
    private static final float DISTANT_SCREAM_MIN_INTERVAL = 24f;
    private static final float DISTANT_SCREAM_MAX_INTERVAL = 42f;
    private static final float DISTANT_SCREAM_MIN_DISTANCE = 10f;
    private static final float DISTANT_SCREAM_MAX_DISTANCE = 26f;
    private static final float DISTANT_SCREAM_BASE_VOLUME = 0.22f;
    private static final float RANDOM_SCARE_MIN_INTERVAL = 14f;
    private static final float RANDOM_SCARE_MAX_INTERVAL = 28f;
    private static final float RANDOM_SCARE_MIN_DISTANCE = 7f;
    private static final float RANDOM_SCARE_MAX_DISTANCE = 20f;
    private static final float RANDOM_SCARE_BASE_VOLUME = 0.18f;

    private Sound stepSound;
    private Sound throwSound;
    private Sound hitSound;
    private Sound collectSound;
    private Sound doorSound;
    private Sound lightOnSound;
    private Sound lightOffSound;
    private Sound dynamoSound;
    private Sound clickSound;
    private Sound generatorStartSound;
    private Sound generatorUnderwaySound;
    private Sound heartbeatSound;
    private Sound flashlightHumSound;
    private Sound enemyFootstepsSound;
    private Sound enemyGrowlSound;
    private Sound enemyScreamSound;
    private Sound ventilationSound;
    private Sound distantScreamSound;
    private Sound randomScaryNoiseSound;
    private Sound waterDropSound;
    private Sound waterPipesSound;

    private Music menuMusic;
    private Music gameplayAmbientMusic;
    private Music gameplayChaseMusic;
    private float gameplayChaseBlend = 0f;
    private boolean gameplayMusicActive = false;
    private boolean gameplayMusicPaused = false;

    private final Map<Generator, Boolean> generatorRepairStates = new IdentityHashMap<>();
    private final Map<Generator, ActiveGeneratorStart> generatorStartInstances = new IdentityHashMap<>();

    private long generatorUnderwayLoopId = -1L;
    private long heartbeatLoopId = -1L;
    private long flashlightHumLoopId = -1L;
    private long enemyFootstepsLoopId = -1L;
    private long ventilationLoopId = -1L;
    private long waterDropLoopId = -1L;
    private long waterPipesLoopId = -1L;
    private float generatorUnderwayGain = 0f;
    private float heartbeatGain = 0f;
    private float flashlightHumGain = 0f;
    private float enemyFootstepsGain = 0f;
    private float ventilationGain = 0f;
    private float waterDropGain = 0f;
    private float waterPipesGain = 0f;
    private float generatorUnderwayPan = 0f;
    private float enemyFootstepsPan = 0f;
    private float ventilationPan = 0f;
    private float waterDropPan = 0f;
    private float waterPipesPan = 0f;
    private float enemyFootstepsPitch = 1f;
    private float ventilationPitch = 1f;
    private float waterDropPitch = 1f;
    private float waterPipesPitch = 1f;
    private float distantScreamTimer = randomRange(DISTANT_SCREAM_MIN_INTERVAL, DISTANT_SCREAM_MAX_INTERVAL);
    private float randomScaryNoiseTimer = randomRange(RANDOM_SCARE_MIN_INTERVAL, RANDOM_SCARE_MAX_INTERVAL);
    private boolean runtimeLoopsSuppressed = false;

    private static final class ActiveGeneratorStart {
        private final long soundId;
        private float remainingTime;
        private float currentVolume;
        private float currentPan;

        private ActiveGeneratorStart(long soundId, float remainingTime) {
            this.soundId = soundId;
            this.remainingTime = remainingTime;
        }
    }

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
            generatorStartSound = loadSound("sounds/gen_start.wav");
            generatorUnderwaySound = loadSound("sounds/gen_underway.wav");
            heartbeatSound = loadSound("sounds/heartbeat.wav");
            flashlightHumSound = loadSound("sounds/flashlightHum.wav");
            enemyFootstepsSound = loadSound("sounds/3footsteps.wav");
            enemyGrowlSound = loadSound("sounds/grwol.wav");
            enemyScreamSound = loadSound("sounds/scream.wav");
            ventilationSound = loadSound("sounds/ventilation.wav");
            distantScreamSound = loadSound("sounds/distantscream.wav");
            randomScaryNoiseSound = loadSound("sounds/randomscarynoise.wav");
            waterDropSound = loadSound("sounds/WATERDROP.wav");
            waterPipesSound = loadSound("sounds/waterpipes.wav");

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
        if (dynamoSound != null) dynamoSound.play(scaleSfx(volume * DYNAMO_VOLUME_MULTIPLIER));
    }

    public void playEnemyGrowlAt(float srcX, float srcY, float listenerX, float listenerY, float baseVolume, float maxDistance) {
        playSpatial(enemyGrowlSound, baseVolume, srcX, srcY, listenerX, listenerY, maxDistance, false);
    }

    public void playEnemyScreamAt(float srcX, float srcY, float listenerX, float listenerY, float baseVolume, float maxDistance) {
        playSpatial(enemyScreamSound, baseVolume, srcX, srcY, listenerX, listenerY, maxDistance, false);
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
        if (gameplayChaseMusic != null && gameplayChaseMusic.isPlaying()) {
            gameplayChaseMusic.stop();
        }
        refreshVolumes();
    }

    public void updateGameplayMusic(float delta, float chaseIntensity) {
        if (!gameplayMusicActive) return;
        if (gameplayChaseMusic == null) {
            gameplayChaseBlend = 0f;
            applyGameplayMixVolumes();
            return;
        }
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
        refreshRuntimeLoopVolumes();
    }

    public void setRuntimeLoopsSuppressed(boolean suppressed) {
        runtimeLoopsSuppressed = suppressed;
        if (suppressed) {
            stopRuntimeLoops();
        }
    }

    public void resetWorldAudioState() {
        stopAllSoundEffects();
        generatorRepairStates.clear();
        distantScreamTimer = randomRange(DISTANT_SCREAM_MIN_INTERVAL, DISTANT_SCREAM_MAX_INTERVAL);
        randomScaryNoiseTimer = randomRange(RANDOM_SCARE_MIN_INTERVAL, RANDOM_SCARE_MAX_INTERVAL);
    }

    public void stopAllSoundEffects() {
        stopRuntimeLoops();
        stopAllSoundInstances();
    }

    public void stopAllAudio() {
        stopAllSoundEffects();
        stopMenuMusic();
        stopGameplayMusic();
        gameplayMusicPaused = false;
    }

    public void updateRuntimeLoops(float delta, float listenerX, float listenerY, float staminaRatio,
                                   boolean flashlightOn,
                                   Iterable<Generator> generators, Iterable<Vector2> ventilationSources,
                                   Iterable<Enemy> enemies, Iterable<Vector2> waterDropSources,
                                   Iterable<Vector2> waterPipeSources, Iterable<Vector2> ambientScareSources) {
        if (runtimeLoopsSuppressed) {
            stopRuntimeLoops();
            return;
        }

        updateGeneratorLoop(delta, listenerX, listenerY, generators);
        updateHeartbeatLoop(delta, staminaRatio);
        updateFlashlightHumLoop(delta, flashlightOn);
        updateVentilationLoop(delta, listenerX, listenerY, ventilationSources);
        updateEnemyFootstepsLoop(delta, listenerX, listenerY, enemies);
        updateWaterLoop(
            delta,
            listenerX,
            listenerY,
            waterDropSources,
            waterDropSound,
            LoopType.WATER_DROP,
            WATERDROP_MAX_DISTANCE,
            WATERDROP_BASE_VOLUME
        );
        updateWaterLoop(
            delta,
            listenerX,
            listenerY,
            waterPipeSources,
            waterPipesSound,
            LoopType.WATER_PIPES,
            WATERPIPE_MAX_DISTANCE,
            WATERPIPE_BASE_VOLUME
        );
        updateAmbientEvents(delta, listenerX, listenerY, ambientScareSources);
    }

    private void updateGeneratorLoop(float delta, float listenerX, float listenerY, Iterable<Generator> generators) {
        if (generators != null) {
            for (Generator generator : generators) {
                if (generator == null) {
                    continue;
                }

                boolean repaired = generator.isRepaired();
                Boolean previous = generatorRepairStates.get(generator);
                if (previous == null) {
                    generatorRepairStates.put(generator, repaired);
                } else if (!previous && repaired) {
                    startGeneratorStart(generator, listenerX, listenerY);
                    generatorRepairStates.put(generator, true);
                } else if (previous != repaired) {
                    generatorRepairStates.put(generator, repaired);
                    if (!repaired) {
                        stopGeneratorStart(generator);
                    }
                }
            }
        }

        updateGeneratorStarts(delta, listenerX, listenerY);

        Generator nearestGenerator = null;
        float nearestDistance = Float.MAX_VALUE;
        if (generators != null) {
            for (Generator generator : generators) {
                if (generator == null || !generator.isRepaired() || generatorStartInstances.containsKey(generator)) {
                    continue;
                }
                float distance = Vector2.dst(generator.getPosition().x, generator.getPosition().y, listenerX, listenerY);
                if (distance <= GENERATOR_UNDERWAY_MAX_DISTANCE && distance < nearestDistance) {
                    nearestDistance = distance;
                    nearestGenerator = generator;
                }
            }
        }

        float targetVolume = 0f;
        float targetPan = 0f;
        if (nearestGenerator != null) {
            float dx = nearestGenerator.getPosition().x - listenerX;
            float distanceGain = Math.max(0.05f, 1f - (nearestDistance / GENERATOR_UNDERWAY_MAX_DISTANCE));
            targetVolume = scaleSfx(GENERATOR_UNDERWAY_BASE_VOLUME * distanceGain);
            targetPan = MathUtils.clamp(dx / Math.max(3f, GENERATOR_UNDERWAY_MAX_DISTANCE * 0.5f), -1f, 1f);
        }

        generatorUnderwayPan = targetPan;
        generatorUnderwayGain = MathUtils.lerp(generatorUnderwayGain, targetVolume, clamp01(delta * WORLD_LOOP_FADE_SPEED));
        applyLoopState(generatorUnderwaySound, true, generatorUnderwayGain, generatorUnderwayPan, 1f, LoopType.GENERATOR);
    }

    private void updateHeartbeatLoop(float delta, float staminaRatio) {
        float targetVolume = 0f;
        if (staminaRatio < HEARTBEAT_TRIGGER_RATIO) {
            float intensity = (HEARTBEAT_TRIGGER_RATIO - staminaRatio)
                / Math.max(0.001f, HEARTBEAT_TRIGGER_RATIO - HEARTBEAT_CRITICAL_RATIO);
            targetVolume = scaleSfx(Math.min(1f, intensity) * HEARTBEAT_MAX_VOLUME);
        }

        heartbeatGain = MathUtils.lerp(heartbeatGain, targetVolume, clamp01(delta * WORLD_LOOP_FADE_SPEED));
        applyLoopState(heartbeatSound, false, heartbeatGain, 0f, 1f, LoopType.HEARTBEAT);
    }

    private void updateFlashlightHumLoop(float delta, boolean flashlightOn) {
        float targetVolume = flashlightOn ? scaleSfx(FLASHLIGHT_HUM_MAX_VOLUME) : 0f;
        flashlightHumGain = MathUtils.lerp(flashlightHumGain, targetVolume, clamp01(delta * WORLD_LOOP_FADE_SPEED));
        applyLoopState(flashlightHumSound, false, flashlightHumGain, 0f, 1f, LoopType.FLASHLIGHT_HUM);
    }

    private void updateVentilationLoop(float delta, float listenerX, float listenerY, Iterable<Vector2> ventilationSources) {
        Vector2 nearestSource = null;
        float nearestDistance = Float.MAX_VALUE;
        if (ventilationSources != null) {
            for (Vector2 source : ventilationSources) {
                if (source == null) {
                    continue;
                }
                float distance = Vector2.dst(source.x, source.y, listenerX, listenerY);
                if (distance <= VENTILATION_MAX_DISTANCE && distance < nearestDistance) {
                    nearestDistance = distance;
                    nearestSource = source;
                }
            }
        }

        float targetVolume = 0f;
        float targetPan = 0f;
        if (nearestSource != null) {
            float distanceGain = Math.max(0.05f, 1f - (nearestDistance / VENTILATION_MAX_DISTANCE));
            targetVolume = scaleSfx(VENTILATION_BASE_VOLUME * distanceGain);
            targetPan = MathUtils.clamp((nearestSource.x - listenerX) / Math.max(3f, VENTILATION_MAX_DISTANCE * 0.5f), -1f, 1f);
        }

        ventilationPan = targetPan;
        ventilationGain = MathUtils.lerp(ventilationGain, targetVolume, clamp01(delta * ATMOSPHERIC_FADE_SPEED));
        ventilationPitch = computeAtmosphericPitch(ventilationGain, scaleSfx(VENTILATION_BASE_VOLUME));
        applyLoopState(ventilationSound, true, ventilationGain, ventilationPan, ventilationPitch, LoopType.VENTILATION);
    }

    private void updateEnemyFootstepsLoop(float delta, float listenerX, float listenerY, Iterable<Enemy> enemies) {
        Enemy nearestEnemy = null;
        float nearestDistance = Float.MAX_VALUE;
        float nearestSpeed = 0f;

        if (enemies != null) {
            for (Enemy enemy : enemies) {
                if (enemy == null || !enemy.isActive() || enemy.getVelocity().len2() < ENEMY_FOOTSTEPS_MIN_SPEED * ENEMY_FOOTSTEPS_MIN_SPEED) {
                    continue;
                }
                float distance = enemy.getPosition().dst(listenerX, listenerY);
                if (distance > ENEMY_FOOTSTEPS_MAX_DISTANCE || distance >= nearestDistance) {
                    continue;
                }
                nearestDistance = distance;
                nearestEnemy = enemy;
                nearestSpeed = enemy.getVelocity().len();
            }
        }

        float targetVolume = 0f;
        float targetPan = 0f;
        float targetPitch = 1f;
        if (nearestEnemy != null) {
            float dx = nearestEnemy.getPosition().x - listenerX;
            float distanceGain = Math.max(0.05f, 1f - (nearestDistance / ENEMY_FOOTSTEPS_MAX_DISTANCE));
            targetVolume = scaleSfx(ENEMY_FOOTSTEPS_BASE_VOLUME * distanceGain);
            targetPan = MathUtils.clamp(dx / Math.max(3f, ENEMY_FOOTSTEPS_MAX_DISTANCE * 0.5f), -1f, 1f);
            targetPitch = MathUtils.clamp(0.9f + nearestSpeed * 0.075f, 0.96f, 1.28f);
        }

        enemyFootstepsPan = targetPan;
        enemyFootstepsPitch = MathUtils.lerp(enemyFootstepsPitch, targetPitch, clamp01(delta * 4f));
        enemyFootstepsGain = MathUtils.lerp(enemyFootstepsGain, targetVolume, clamp01(delta * WORLD_LOOP_FADE_SPEED));
        applyLoopState(
            enemyFootstepsSound,
            true,
            enemyFootstepsGain,
            enemyFootstepsPan,
            enemyFootstepsPitch,
            LoopType.ENEMY_FOOTSTEPS
        );
    }

    private void updateWaterLoop(float delta, float listenerX, float listenerY, Iterable<Vector2> sources,
                                 Sound sound, LoopType loopType, float maxDistance, float baseVolume) {
        Vector2 nearestSource = null;
        float nearestDistance = Float.MAX_VALUE;
        if (sources != null) {
            for (Vector2 source : sources) {
                if (source == null) {
                    continue;
                }
                float distance = Vector2.dst(source.x, source.y, listenerX, listenerY);
                if (distance <= maxDistance && distance < nearestDistance) {
                    nearestDistance = distance;
                    nearestSource = source;
                }
            }
        }

        float targetVolume = 0f;
        float targetPan = 0f;
        if (nearestSource != null) {
            float distanceGain = Math.max(0.05f, 1f - (nearestDistance / maxDistance));
            targetVolume = scaleSfx(baseVolume * distanceGain);
            targetPan = MathUtils.clamp((nearestSource.x - listenerX) / Math.max(3f, maxDistance * 0.5f), -1f, 1f);
        }

        float pitch = computeAtmosphericPitch(targetVolume, scaleSfx(baseVolume));
        switch (loopType) {
            case WATER_DROP:
                waterDropPan = targetPan;
                waterDropPitch = MathUtils.lerp(waterDropPitch, pitch, clamp01(delta * ATMOSPHERIC_FADE_SPEED));
                waterDropGain = MathUtils.lerp(waterDropGain, targetVolume, clamp01(delta * ATMOSPHERIC_FADE_SPEED));
                applyLoopState(sound, true, waterDropGain, waterDropPan, waterDropPitch, loopType);
                break;
            case WATER_PIPES:
                waterPipesPan = targetPan;
                waterPipesPitch = MathUtils.lerp(waterPipesPitch, pitch, clamp01(delta * ATMOSPHERIC_FADE_SPEED));
                waterPipesGain = MathUtils.lerp(waterPipesGain, targetVolume, clamp01(delta * ATMOSPHERIC_FADE_SPEED));
                applyLoopState(sound, true, waterPipesGain, waterPipesPan, waterPipesPitch, loopType);
                break;
            default:
                break;
        }
    }

    private void updateAmbientEvents(float delta, float listenerX, float listenerY, Iterable<Vector2> ambientScareSources) {
        distantScreamTimer -= Math.max(0f, delta);
        if (distantScreamTimer <= 0f) {
            Vector2 source = pickAmbientSource(
                ambientScareSources,
                listenerX,
                listenerY,
                DISTANT_SCREAM_MIN_DISTANCE,
                DISTANT_SCREAM_MAX_DISTANCE
            );
            if (source != null) {
                playSpatial(
                    distantScreamSound,
                    DISTANT_SCREAM_BASE_VOLUME,
                    source.x,
                    source.y,
                    listenerX,
                    listenerY,
                    DISTANT_SCREAM_MAX_DISTANCE,
                    false
                );
            }
            distantScreamTimer = randomRange(DISTANT_SCREAM_MIN_INTERVAL, DISTANT_SCREAM_MAX_INTERVAL);
        }

        randomScaryNoiseTimer -= Math.max(0f, delta);
        if (randomScaryNoiseTimer <= 0f) {
            Vector2 source = pickAmbientSource(
                ambientScareSources,
                listenerX,
                listenerY,
                RANDOM_SCARE_MIN_DISTANCE,
                RANDOM_SCARE_MAX_DISTANCE
            );
            if (source != null) {
                playSpatial(
                    randomScaryNoiseSound,
                    RANDOM_SCARE_BASE_VOLUME,
                    source.x,
                    source.y,
                    listenerX,
                    listenerY,
                    RANDOM_SCARE_MAX_DISTANCE,
                    false
                );
            }
            randomScaryNoiseTimer = randomRange(RANDOM_SCARE_MIN_INTERVAL, RANDOM_SCARE_MAX_INTERVAL);
        }
    }

    private Vector2 pickAmbientSource(Iterable<Vector2> sources, float listenerX, float listenerY,
                                      float minDistance, float maxDistance) {
        if (sources == null) {
            return null;
        }
        ArrayList<Vector2> candidates = new ArrayList<>();
        for (Vector2 source : sources) {
            if (source == null) {
                continue;
            }
            float distance = Vector2.dst(source.x, source.y, listenerX, listenerY);
            if (distance >= minDistance && distance <= maxDistance) {
                candidates.add(source);
            }
        }
        if (candidates.isEmpty()) {
            return null;
        }
        return candidates.get(MathUtils.random(candidates.size() - 1));
    }

    private void applyLoopState(Sound sound, boolean spatial, float volume, float pan, float pitch, LoopType loopType) {
        if (sound == null) {
            return;
        }
        if (volume <= 0.01f) {
            stopLoop(sound, loopType);
            return;
        }

        long loopId = getLoopId(loopType);
        if (loopId == -1L) {
            loopId = sound.loop(volume);
            setLoopId(loopType, loopId);
        }
        if (loopId == -1L) {
            return;
        }
        if (spatial) {
            sound.setPan(loopId, pan, volume);
        } else {
            sound.setVolume(loopId, volume);
        }
        sound.setPitch(loopId, pitch);
    }

    private void stopRuntimeLoops() {
        generatorUnderwayGain = 0f;
        heartbeatGain = 0f;
        flashlightHumGain = 0f;
        enemyFootstepsGain = 0f;
        ventilationGain = 0f;
        waterDropGain = 0f;
        waterPipesGain = 0f;
        stopLoop(generatorUnderwaySound, LoopType.GENERATOR);
        stopLoop(heartbeatSound, LoopType.HEARTBEAT);
        stopLoop(flashlightHumSound, LoopType.FLASHLIGHT_HUM);
        stopLoop(enemyFootstepsSound, LoopType.ENEMY_FOOTSTEPS);
        stopLoop(ventilationSound, LoopType.VENTILATION);
        stopLoop(waterDropSound, LoopType.WATER_DROP);
        stopLoop(waterPipesSound, LoopType.WATER_PIPES);
        stopAllGeneratorStarts();
    }

    private void refreshRuntimeLoopVolumes() {
        applyLoopState(generatorUnderwaySound, true, generatorUnderwayGain, generatorUnderwayPan, 1f, LoopType.GENERATOR);
        applyLoopState(heartbeatSound, false, heartbeatGain, 0f, 1f, LoopType.HEARTBEAT);
        applyLoopState(flashlightHumSound, false, flashlightHumGain, 0f, 1f, LoopType.FLASHLIGHT_HUM);
        applyLoopState(enemyFootstepsSound, true, enemyFootstepsGain, enemyFootstepsPan, enemyFootstepsPitch, LoopType.ENEMY_FOOTSTEPS);
        applyLoopState(ventilationSound, true, ventilationGain, ventilationPan, ventilationPitch, LoopType.VENTILATION);
        applyLoopState(waterDropSound, true, waterDropGain, waterDropPan, waterDropPitch, LoopType.WATER_DROP);
        applyLoopState(waterPipesSound, true, waterPipesGain, waterPipesPan, waterPipesPitch, LoopType.WATER_PIPES);
    }

    private enum LoopType {
        GENERATOR,
        HEARTBEAT,
        FLASHLIGHT_HUM,
        ENEMY_FOOTSTEPS,
        VENTILATION,
        WATER_DROP,
        WATER_PIPES
    }

    private long getLoopId(LoopType loopType) {
        switch (loopType) {
            case GENERATOR:
                return generatorUnderwayLoopId;
            case HEARTBEAT:
                return heartbeatLoopId;
            case FLASHLIGHT_HUM:
                return flashlightHumLoopId;
            case ENEMY_FOOTSTEPS:
                return enemyFootstepsLoopId;
            case VENTILATION:
                return ventilationLoopId;
            case WATER_DROP:
                return waterDropLoopId;
            case WATER_PIPES:
                return waterPipesLoopId;
            default:
                return -1L;
        }
    }

    private void setLoopId(LoopType loopType, long loopId) {
        switch (loopType) {
            case GENERATOR:
                generatorUnderwayLoopId = loopId;
                break;
            case HEARTBEAT:
                heartbeatLoopId = loopId;
                break;
            case FLASHLIGHT_HUM:
                flashlightHumLoopId = loopId;
                break;
            case ENEMY_FOOTSTEPS:
                enemyFootstepsLoopId = loopId;
                break;
            case VENTILATION:
                ventilationLoopId = loopId;
                break;
            case WATER_DROP:
                waterDropLoopId = loopId;
                break;
            case WATER_PIPES:
                waterPipesLoopId = loopId;
                break;
            default:
                break;
        }
    }

    private void stopLoop(Sound sound, LoopType loopType) {
        long loopId = getLoopId(loopType);
        if (sound != null && loopId != -1L) {
            sound.stop(loopId);
        }
        setLoopId(loopType, -1L);
    }

    private void applyGameplayMixVolumes() {
        float pauseGain = gameplayMusicPaused ? 0f : 1f;
        if (gameplayAmbientMusic != null && gameplayAmbientMusic.isPlaying()) {
            gameplayAmbientMusic.setVolume(
                scaleMusic((1f - gameplayChaseBlend) * pauseGain * GAMEPLAY_AMBIENT_VOLUME_MULTIPLIER)
            );
        }
        if (gameplayChaseMusic != null) {
            if (gameplayChaseMusic.isPlaying()) {
                gameplayChaseMusic.stop();
            }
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

    private float computeAtmosphericPitch(float currentVolume, float maxVolume) {
        float normalized = maxVolume <= 0.0001f ? 0f : clamp01(currentVolume / maxVolume);
        return MathUtils.lerp(0.9f, 1.0f, normalized);
    }

    private static float randomRange(float min, float max) {
        return min + MathUtils.random() * (max - min);
    }

    private void startGeneratorStart(Generator generator, float listenerX, float listenerY) {
        if (generator == null || generatorStartSound == null) {
            return;
        }
        stopGeneratorStart(generator);
        long soundId = generatorStartSound.play(0f);
        if (soundId == -1L) {
            return;
        }
        ActiveGeneratorStart active = new ActiveGeneratorStart(soundId, GENERATOR_START_SUPPRESS_SECONDS);
        active.currentVolume = calculateSpatialVolume(
            GENERATOR_START_BASE_VOLUME,
            generator.getPosition().x,
            generator.getPosition().y,
            listenerX,
            listenerY,
            GENERATOR_START_MAX_DISTANCE
        );
        active.currentPan = calculateSpatialPan(
            generator.getPosition().x,
            listenerX,
            GENERATOR_START_MAX_DISTANCE
        );
        generatorStartInstances.put(generator, active);
        generatorStartSound.setPan(soundId, active.currentPan, active.currentVolume);
    }

    private void updateGeneratorStarts(float delta, float listenerX, float listenerY) {
        if (generatorStartInstances.isEmpty()) {
            return;
        }
        Iterator<Map.Entry<Generator, ActiveGeneratorStart>> iterator = generatorStartInstances.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<Generator, ActiveGeneratorStart> entry = iterator.next();
            Generator generator = entry.getKey();
            ActiveGeneratorStart active = entry.getValue();
            if (generator == null || !generator.isRepaired() || generatorStartSound == null) {
                stopSoundInstance(generatorStartSound, active.soundId);
                iterator.remove();
                continue;
            }

            active.remainingTime -= Math.max(0f, delta);
            if (active.remainingTime <= 0f) {
                stopSoundInstance(generatorStartSound, active.soundId);
                iterator.remove();
                continue;
            }

            updateSpatialInstance(
                active,
                generator.getPosition().x,
                generator.getPosition().y,
                listenerX,
                listenerY,
                GENERATOR_START_MAX_DISTANCE,
                delta
            );
        }
    }

    private void stopAllGeneratorStarts() {
        if (generatorStartInstances.isEmpty()) {
            return;
        }
        for (ActiveGeneratorStart active : generatorStartInstances.values()) {
            stopSoundInstance(generatorStartSound, active.soundId);
        }
        generatorStartInstances.clear();
    }

    private void stopGeneratorStart(Generator generator) {
        if (generator == null) {
            return;
        }
        ActiveGeneratorStart active = generatorStartInstances.remove(generator);
        if (active != null) {
            stopSoundInstance(generatorStartSound, active.soundId);
        }
    }

    private void stopSoundInstance(Sound sound, long soundId) {
        if (sound != null && soundId != -1L) {
            sound.stop(soundId);
        }
    }

    private void updateSpatialInstance(ActiveGeneratorStart active, float srcX, float srcY,
                                       float listenerX, float listenerY, float maxDistance, float delta) {
        if (generatorStartSound == null || active == null || active.soundId == -1L) {
            return;
        }
        float targetVolume = calculateSpatialVolume(
            GENERATOR_START_BASE_VOLUME,
            srcX,
            srcY,
            listenerX,
            listenerY,
            maxDistance
        );
        float targetPan = calculateSpatialPan(srcX, listenerX, maxDistance);
        float alpha = clamp01(Math.max(0f, delta) * GENERATOR_START_FADE_SPEED);
        active.currentVolume = MathUtils.lerp(active.currentVolume, targetVolume, alpha);
        active.currentPan = MathUtils.lerp(active.currentPan, targetPan, alpha);
        generatorStartSound.setPan(active.soundId, active.currentPan, active.currentVolume);
    }

    private float calculateSpatialVolume(float baseVolume, float srcX, float srcY,
                                         float listenerX, float listenerY, float maxDistance) {
        float dx = srcX - listenerX;
        float dy = srcY - listenerY;
        float dist = (float) Math.sqrt(dx * dx + dy * dy);
        if (dist > maxDistance) {
            return 0f;
        }
        float distanceGain = Math.max(0.05f, 1f - (dist / Math.max(0.001f, maxDistance)));
        return scaleSfx(baseVolume * distanceGain);
    }

    private float calculateSpatialPan(float srcX, float listenerX, float maxDistance) {
        float panRange = Math.max(3f, maxDistance * 0.5f);
        return MathUtils.clamp((srcX - listenerX) / panRange, -1f, 1f);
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
        playSpatial(
            dynamoSound,
            baseVolume * DYNAMO_VOLUME_MULTIPLIER,
            srcX,
            srcY,
            listenerX,
            listenerY,
            maxDistance,
            false
        );
    }

    public void stopMenuMusic() {
        if (menuMusic != null && menuMusic.isPlaying()) {
            menuMusic.stop();
        }
    }

    private void stopAllSoundInstances() {
        if (stepSound != null) stepSound.stop();
        if (throwSound != null) throwSound.stop();
        if (hitSound != null) hitSound.stop();
        if (collectSound != null) collectSound.stop();
        if (doorSound != null) doorSound.stop();
        if (lightOnSound != null) lightOnSound.stop();
        if (lightOffSound != null) lightOffSound.stop();
        if (dynamoSound != null) dynamoSound.stop();
        if (clickSound != null) clickSound.stop();
        if (generatorStartSound != null) generatorStartSound.stop();
        if (generatorUnderwaySound != null) generatorUnderwaySound.stop();
        if (heartbeatSound != null) heartbeatSound.stop();
        if (flashlightHumSound != null) flashlightHumSound.stop();
        if (enemyFootstepsSound != null) enemyFootstepsSound.stop();
        if (enemyGrowlSound != null) enemyGrowlSound.stop();
        if (enemyScreamSound != null) enemyScreamSound.stop();
        if (ventilationSound != null) ventilationSound.stop();
        if (distantScreamSound != null) distantScreamSound.stop();
        if (randomScaryNoiseSound != null) randomScaryNoiseSound.stop();
        if (waterDropSound != null) waterDropSound.stop();
        if (waterPipesSound != null) waterPipesSound.stop();
    }

    @Override
    public void dispose() {
        stopAllAudio();
        if (stepSound != null) stepSound.dispose();
        if (throwSound != null) throwSound.dispose();
        if (hitSound != null) hitSound.dispose();
        if (collectSound != null) collectSound.dispose();
        if (doorSound != null) doorSound.dispose();
        if (lightOnSound != null) lightOnSound.dispose();
        if (lightOffSound != null) lightOffSound.dispose();
        if (dynamoSound != null) dynamoSound.dispose();
        if (clickSound != null) clickSound.dispose();
        if (generatorStartSound != null) generatorStartSound.dispose();
        if (generatorUnderwaySound != null) generatorUnderwaySound.dispose();
        if (heartbeatSound != null) heartbeatSound.dispose();
        if (flashlightHumSound != null) flashlightHumSound.dispose();
        if (enemyFootstepsSound != null) enemyFootstepsSound.dispose();
        if (enemyGrowlSound != null) enemyGrowlSound.dispose();
        if (enemyScreamSound != null) enemyScreamSound.dispose();
        if (ventilationSound != null) ventilationSound.dispose();
        if (distantScreamSound != null) distantScreamSound.dispose();
        if (randomScaryNoiseSound != null) randomScaryNoiseSound.dispose();
        if (waterDropSound != null) waterDropSound.dispose();
        if (waterPipesSound != null) waterPipesSound.dispose();
        if (menuMusic != null) menuMusic.dispose();
        if (gameplayAmbientMusic != null) gameplayAmbientMusic.dispose();
        if (gameplayChaseMusic != null) gameplayChaseMusic.dispose();
    }
}
