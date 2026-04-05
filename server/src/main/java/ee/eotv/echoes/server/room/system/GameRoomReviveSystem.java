package ee.eotv.echoes.server.room.system;

import ee.eotv.echoes.config.GameConfig;
import ee.eotv.echoes.entities.Enemy;
import ee.eotv.echoes.entities.LabEnemy;
import ee.eotv.echoes.entities.Player;
import ee.eotv.echoes.net.NetMessages;
import ee.eotv.echoes.world.level.LevelManager;

public final class GameRoomReviveSystem {
    public static final class Timers {
        private final float hostProgress;
        private final float guestProgress;
        private final float hostGrace;
        private final float guestGrace;

        public Timers(float hostProgress, float guestProgress, float hostGrace, float guestGrace) {
            this.hostProgress = hostProgress;
            this.guestProgress = guestProgress;
            this.hostGrace = hostGrace;
            this.guestGrace = guestGrace;
        }

        public float getHostProgress() {
            return hostProgress;
        }

        public float getGuestProgress() {
            return guestProgress;
        }

        public float getHostGrace() {
            return hostGrace;
        }

        public float getGuestGrace() {
            return guestGrace;
        }
    }

    private final float reviveTimeRequired;
    private final float reviveRange;
    private final float reviveGraceWindow;

    public GameRoomReviveSystem(float reviveTimeRequired, float reviveRange) {
        this.reviveTimeRequired = reviveTimeRequired;
        this.reviveRange = reviveRange;
        this.reviveGraceWindow = GameConfig.Revive.GRACE_WINDOW;
    }

    public Timers update(float delta, LevelManager levelManager,
                         Player hostPlayer, Player guestPlayer,
                         NetMessages.InputState hostInput, NetMessages.InputState guestInput,
                         float hostProgress, float guestProgress,
                         float hostGrace, float guestGrace) {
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
            return new Timers(0f, 0f, 0f, 0f);
        }

        boolean hostRevive = hostInput != null && hostInput.revive;
        boolean guestRevive = guestInput != null && guestInput.revive;
        ReviveState nextHost = updateReviveState(hostPlayer, guestPlayer, guestRevive, hostProgress, hostGrace, delta);
        ReviveState nextGuest = updateReviveState(guestPlayer, hostPlayer, hostRevive, guestProgress, guestGrace, delta);
        return new Timers(nextHost.progress, nextGuest.progress, nextHost.grace, nextGuest.grace);
    }

    private boolean isDangerousEnemy(Enemy enemy) {
        return enemy != null
            && enemy.isActive()
            && (!(enemy instanceof LabEnemy) || !((LabEnemy) enemy).isStunned());
    }

    private ReviveState updateReviveState(Player target, Player helper, boolean isReviving,
                                          float progress, float grace, float delta) {
        if (target == null || helper == null) {
            return ReviveState.reset();
        }

        boolean canActivelyRevive = target.isDowned()
            && !helper.isDowned()
            && helper.getPosition().dst(target.getPosition()) <= reviveRange
            && isReviving;
        if (canActivelyRevive) {
            float nextProgress = progress + delta;
            if (nextProgress >= reviveTimeRequired) {
                target.setDowned(false);
                return ReviveState.reset();
            }
            return new ReviveState(nextProgress, reviveGraceWindow);
        }

        if (!target.isDowned()) {
            return ReviveState.reset();
        }

        if (progress <= 0f) {
            return new ReviveState(0f, 0f);
        }

        float nextGrace = grace - delta;
        if (nextGrace > 0f) {
            return new ReviveState(progress, nextGrace);
        }
        return ReviveState.reset();
    }

    private static final class ReviveState {
        private final float progress;
        private final float grace;

        private ReviveState(float progress, float grace) {
            this.progress = progress;
            this.grace = grace;
        }

        private static ReviveState reset() {
            return new ReviveState(0f, 0f);
        }
    }
}
