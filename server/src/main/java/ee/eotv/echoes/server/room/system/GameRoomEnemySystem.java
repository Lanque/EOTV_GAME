package ee.eotv.echoes.server.room.system;

import com.badlogic.gdx.graphics.Color;
import ee.eotv.echoes.entities.Enemy;
import ee.eotv.echoes.entities.LabEnemy;
import ee.eotv.echoes.entities.Player;
import ee.eotv.echoes.managers.EnemyAudioTracker;
import ee.eotv.echoes.net.NetMessages;
import ee.eotv.echoes.world.level.LevelManager;

import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.Map;

public final class GameRoomEnemySystem {
    private static final float ENEMY_SCREAM_PULSE_RADIUS = 5.5f;
    private static final float ENEMY_SCREAM_ALERT_RADIUS = 6.5f;
    private static final float ENEMY_SCREAM_ALERT_DURATION = 2.75f;
    private static final float ENEMY_SCREAM_PULSE_DURATION = 5.95f;
    private static final float ENEMY_SCREAM_PULSE_INTERVAL = 0.7f;

    public interface EventSink {
        void sendSound(NetMessages.SoundType type, float x, float y);
        void sendEcho(float x, float y, float radius, Color color);
        void sendEnemyScreamPulse(float x, float y, float radius, Color color);
    }

    private final EnemyAudioTracker enemyAudioTracker = new EnemyAudioTracker();
    private final Map<Enemy, Float> activeScreamPulseTimers = new IdentityHashMap<>();
    private final Map<Enemy, Float> activeScreamPulseIntervals = new IdentityHashMap<>();

    public void updateEnemies(LevelManager levelManager, Player hostPlayer, Player guestPlayer, float delta, EventSink eventSink) {
        for (Enemy enemy : levelManager.getEnemies()) {
            if (!enemy.isActive()) {
                continue;
            }
            enemy.update(hostPlayer, guestPlayer, delta);
        }
        emitEnemyAudio(levelManager, delta, eventSink);
    }

    public void updateSoloEnemies(LevelManager levelManager, Player guestPlayer, float delta, EventSink eventSink) {
        for (Enemy enemy : levelManager.getEnemies()) {
            if (!enemy.isActive()) {
                continue;
            }
            enemy.update(guestPlayer, delta);
            if (isDangerousEnemy(enemy) && !guestPlayer.isDowned()
                && enemy.getPosition().dst(guestPlayer.getPosition()) < 0.85f) {
                guestPlayer.setDowned(true);
                enemy.forceReturnToPatrol();
            }
        }
        emitEnemyAudio(levelManager, delta, eventSink);
    }

    public void triggerSanityScream(LevelManager levelManager, Player source, float radius, EventSink eventSink) {
        if (source == null) {
            return;
        }

        float x = source.getPosition().x;
        float y = source.getPosition().y;
        levelManager.registerSoundPlatePulse(x, y, radius);
        eventSink.sendSound(NetMessages.SoundType.SANITY_SCREAM, x, y);
        eventSink.sendEcho(x, y, radius, new Color(1f, 0.2f, 0.2f, 0.95f));

        float alertRadius = radius * 1.1f;
        float radiusSquared = alertRadius * alertRadius;
        for (Enemy enemy : levelManager.getEnemies()) {
            if (enemy == null || !enemy.isActive()) {
                continue;
            }
            if (enemy.getPosition().dst2(x, y) > radiusSquared) {
                continue;
            }
            enemy.investigate(x, y);
            enemy.triggerAggroOn(source, 5.0f);
        }
    }

    boolean isDangerousEnemy(Enemy enemy) {
        return enemy != null
            && enemy.isActive()
            && (!(enemy instanceof LabEnemy) || !((LabEnemy) enemy).isStunned());
    }

    private void emitEnemyAudio(LevelManager levelManager, float delta, EventSink eventSink) {
        if (levelManager == null || eventSink == null) {
            return;
        }
        updateScreamPulses(delta, eventSink);
        enemyAudioTracker.update(levelManager.getEnemies(), delta, new EnemyAudioTracker.Sink() {
            @Override
            public void onGrowl(Enemy enemy) {
                float x = enemy.getPosition().x;
                float y = enemy.getPosition().y;
                eventSink.sendSound(NetMessages.SoundType.ENEMY_GROWL, x, y);
            }

            @Override
            public void onReact(Enemy enemy) {
                float x = enemy.getPosition().x;
                float y = enemy.getPosition().y;
                eventSink.sendSound(NetMessages.SoundType.ENEMY_SCREAM, x, y);
                triggerScreamPulse(enemy, x, y, eventSink);
                levelManager.alertEnemiesSilently(x, y, ENEMY_SCREAM_ALERT_RADIUS, ENEMY_SCREAM_ALERT_DURATION, enemy);
            }
        });
    }

    private void updateScreamPulses(float delta, EventSink eventSink) {
        if (activeScreamPulseTimers.isEmpty() || eventSink == null) {
            return;
        }
        Iterator<Map.Entry<Enemy, Float>> iterator = activeScreamPulseTimers.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<Enemy, Float> entry = iterator.next();
            Enemy enemy = entry.getKey();
            if (enemy == null || !enemy.isActive()) {
                iterator.remove();
                activeScreamPulseIntervals.remove(enemy);
                continue;
            }

            float remaining = entry.getValue() - Math.max(0f, delta);
            float interval = activeScreamPulseIntervals.getOrDefault(enemy, 0f) - Math.max(0f, delta);
            if (interval <= 0f) {
                float x = enemy.getPosition().x;
                float y = enemy.getPosition().y;
                eventSink.sendEnemyScreamPulse(x, y, ENEMY_SCREAM_PULSE_RADIUS, new Color(0.95f, 0.18f, 0.18f, 0.85f));
                interval += ENEMY_SCREAM_PULSE_INTERVAL;
            }

            if (remaining <= 0f) {
                iterator.remove();
                activeScreamPulseIntervals.remove(enemy);
            } else {
                entry.setValue(remaining);
                activeScreamPulseIntervals.put(enemy, interval);
            }
        }
    }

    private void triggerScreamPulse(Enemy enemy, float x, float y, EventSink eventSink) {
        if (enemy == null || eventSink == null) {
            return;
        }
        activeScreamPulseTimers.put(enemy, ENEMY_SCREAM_PULSE_DURATION);
        activeScreamPulseIntervals.put(enemy, ENEMY_SCREAM_PULSE_INTERVAL);
        eventSink.sendEnemyScreamPulse(x, y, ENEMY_SCREAM_PULSE_RADIUS, new Color(0.95f, 0.18f, 0.18f, 0.85f));
    }
}
