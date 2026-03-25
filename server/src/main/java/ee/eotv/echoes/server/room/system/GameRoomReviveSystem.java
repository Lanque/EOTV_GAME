package ee.eotv.echoes.server.room;

import ee.eotv.echoes.entities.Enemy;
import ee.eotv.echoes.entities.LabEnemy;
import ee.eotv.echoes.entities.Player;
import ee.eotv.echoes.net.NetMessages;
import ee.eotv.echoes.world.LevelManager;

final class GameRoomReviveSystem {
    static final class Timers {
        private final float hostTimer;
        private final float guestTimer;

        Timers(float hostTimer, float guestTimer) {
            this.hostTimer = hostTimer;
            this.guestTimer = guestTimer;
        }

        float getHostTimer() {
            return hostTimer;
        }

        float getGuestTimer() {
            return guestTimer;
        }
    }

    private final float reviveTimeRequired;
    private final float reviveRange;

    GameRoomReviveSystem(float reviveTimeRequired, float reviveRange) {
        this.reviveTimeRequired = reviveTimeRequired;
        this.reviveRange = reviveRange;
    }

    Timers update(float delta, LevelManager levelManager,
                  Player hostPlayer, Player guestPlayer,
                  NetMessages.InputState hostInput, NetMessages.InputState guestInput,
                  float hostTimer, float guestTimer) {
        boolean hasGuest = guestPlayer != null;
        for (Enemy enemy : levelManager.getEnemies()) {
            if (!isDangerousEnemy(enemy)) {
                continue;
            }
            if (!hostPlayer.isDowned() && enemy.getPosition().dst(hostPlayer.getPosition()) < 0.85f) {
                hostPlayer.setDowned(true);
                enemy.forceReturnToPatrol();
            }
            if (hasGuest && !guestPlayer.isDowned() && enemy.getPosition().dst(guestPlayer.getPosition()) < 0.85f) {
                guestPlayer.setDowned(true);
                enemy.forceReturnToPatrol();
            }
        }

        if (!hasGuest) {
            return new Timers(0f, 0f);
        }

        boolean hostRevive = hostInput != null && hostInput.revive;
        boolean guestRevive = guestInput != null && guestInput.revive;
        float nextHostTimer = updateReviveTimer(hostPlayer, guestPlayer, guestRevive, hostTimer, delta);
        float nextGuestTimer = updateReviveTimer(guestPlayer, hostPlayer, hostRevive, guestTimer, delta);
        return new Timers(nextHostTimer, nextGuestTimer);
    }

    private boolean isDangerousEnemy(Enemy enemy) {
        return enemy != null
            && enemy.isActive()
            && (!(enemy instanceof LabEnemy) || !((LabEnemy) enemy).isStunned());
    }

    private float updateReviveTimer(Player target, Player helper, boolean isReviving, float timer, float delta) {
        if (target.isDowned() && !helper.isDowned() && helper.getPosition().dst(target.getPosition()) <= reviveRange && isReviving) {
            timer += delta;
            if (timer >= reviveTimeRequired) {
                target.setDowned(false);
                return 0f;
            }
            return timer;
        }
        return 0f;
    }
}
