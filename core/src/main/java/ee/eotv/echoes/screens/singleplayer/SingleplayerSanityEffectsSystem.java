package ee.eotv.echoes.screens.singleplayer;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.math.MathUtils;
import ee.eotv.echoes.entities.Enemy;
import ee.eotv.echoes.entities.Player;
import ee.eotv.echoes.managers.SanitySystem;
import ee.eotv.echoes.managers.SoundManager;
import ee.eotv.echoes.ui.render.Hud;
import ee.eotv.echoes.ui.render.WorldRenderer;
import ee.eotv.echoes.world.level.LevelManager;

public final class SingleplayerSanityEffectsSystem {
    private final SanitySystem sanitySystem;
    private final Hud.SanityHint sanityHint;
    private final LevelManager levelManager;
    private final Player player;
    private final SoundManager soundManager;
    private final WorldRenderer worldRenderer;

    public SingleplayerSanityEffectsSystem(SanitySystem sanitySystem, Hud.SanityHint sanityHint, LevelManager levelManager,
                                           Player player, SoundManager soundManager, WorldRenderer worldRenderer) {
        this.sanitySystem = sanitySystem;
        this.sanityHint = sanityHint;
        this.levelManager = levelManager;
        this.player = player;
        this.soundManager = soundManager;
        this.worldRenderer = worldRenderer;
    }

    public void update(float delta) {
        boolean inSafeZone = levelManager.isInSafeZone(player.getPosition().x, player.getPosition().y);
        SanitySystem.Context context = new SanitySystem.Context()
            .setHasTeammate(false)
            .setInDarkness(!player.isLightOn() && !inSafeZone)
            .setNearTeammate(false)
            .setTeammateLightOn(false)
            .setInSafeZone(inSafeZone)
            .setUnderThreat(levelManager.isPlayerUnderThreat(player));
        SanitySystem.Outcome outcome = sanitySystem.update(player, delta, context);

        sanityHint.setState(context.isInDarkness(), false, false, false, context.isInSafeZone());

        if (outcome.shouldPlayHallucinationStep()) {
            float fx = player.getPosition().x + MathUtils.random(-5f, 5f);
            float fy = player.getPosition().y + MathUtils.random(-5f, 5f);
            int pick = MathUtils.random(0, 2);
            if (pick == 0) {
                soundManager.playStepAt(fx, fy, player.getPosition().x, player.getPosition().y, 0.18f, 10f);
            } else if (pick == 1) {
                soundManager.playDoorAt(fx, fy, player.getPosition().x, player.getPosition().y, 0.15f, 16f);
            } else {
                soundManager.playLightOffAt(fx, fy, player.getPosition().x, player.getPosition().y, 0.2f, 12f);
            }
            if (MathUtils.randomBoolean(0.25f)) {
                worldRenderer.spawnStoneImpactParticles(fx, fy, false, false);
            }
        }

        if (outcome.shouldTriggerPhantomRush()) {
            spawnSanityPhantomRush(player.getPosition().x, player.getPosition().y);
        }
        if (outcome.shouldTriggerScream()) {
            triggerScream(outcome.getScreamRadius());
        }
    }

    private void triggerScream(float radius) {
        float x = player.getPosition().x;
        float y = player.getPosition().y;
        levelManager.registerSoundPlatePulse(x, y, radius);
        soundManager.playHitAt(x, y, x, y, 0.35f, 22f);
        worldRenderer.spawnSanityScreamEffect(x, y);
        levelManager.addEcho(x, y, radius, new Color(1f, 0.2f, 0.2f, 0.95f));
        levelManager.alertEnemies(x, y, radius, 5.0f);
    }

    private void spawnSanityPhantomRush(float targetX, float targetY) {
        float angle = MathUtils.random(0f, MathUtils.PI2);
        float dist = MathUtils.random(6f, 10f);
        float fromX = targetX + MathUtils.cos(angle) * dist;
        float fromY = targetY + MathUtils.sin(angle) * dist;
        worldRenderer.spawnHallucinationRunner(fromX, fromY, targetX, targetY);
    }
}
