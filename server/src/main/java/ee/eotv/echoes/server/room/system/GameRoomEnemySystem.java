package ee.eotv.echoes.server.room.system;

import com.badlogic.gdx.graphics.Color;
import ee.eotv.echoes.entities.Enemy;
import ee.eotv.echoes.entities.LabEnemy;
import ee.eotv.echoes.entities.Player;
import ee.eotv.echoes.net.NetMessages;
import ee.eotv.echoes.world.level.LevelManager;

public final class GameRoomEnemySystem {
    public interface EventSink {
        void sendSound(NetMessages.SoundType type, float x, float y);
        void sendEcho(float x, float y, float radius, Color color);
    }

    public void updateEnemies(LevelManager levelManager, Player hostPlayer, Player guestPlayer, float delta) {
        for (Enemy enemy : levelManager.getEnemies()) {
            if (!enemy.isActive()) {
                continue;
            }
            enemy.update(hostPlayer, guestPlayer, delta);
        }
    }

    public void updateSoloEnemies(LevelManager levelManager, Player guestPlayer, float delta) {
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
}
