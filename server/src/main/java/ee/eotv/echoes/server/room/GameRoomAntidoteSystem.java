package ee.eotv.echoes.server.room;

import ee.eotv.echoes.entities.AntidoteStation;
import ee.eotv.echoes.entities.Enemy;
import ee.eotv.echoes.entities.LabEnemy;
import ee.eotv.echoes.entities.Player;
import ee.eotv.echoes.net.NetMessages;
import ee.eotv.echoes.world.level.LevelManager;

import java.util.Map;

final class GameRoomAntidoteSystem {
    interface SoundSink {
        void send(NetMessages.SoundType type, float x, float y);
    }

    interface AntidoteUseListener {
        void onAntidoteUsed(int playerId);
    }

    private final Map<Integer, Float> antidoteTimers;
    private final float antidoteCraftTime;
    private final float antidoteApplyRange;
    private final float antidoteApplyTime;
    private final SoundSink soundSink;
    private final AntidoteUseListener antidoteUseListener;

    private LevelManager levelManager;

    GameRoomAntidoteSystem(LevelManager levelManager,
                           Map<Integer, Float> antidoteTimers,
                           float antidoteCraftTime,
                           float antidoteApplyRange,
                           float antidoteApplyTime,
                           SoundSink soundSink,
                           AntidoteUseListener antidoteUseListener) {
        this.levelManager = levelManager;
        this.antidoteTimers = antidoteTimers;
        this.antidoteCraftTime = antidoteCraftTime;
        this.antidoteApplyRange = antidoteApplyRange;
        this.antidoteApplyTime = antidoteApplyTime;
        this.soundSink = soundSink;
        this.antidoteUseListener = antidoteUseListener;
    }

    void updateStations(float delta,
                        NetMessages.InputState hostInput,
                        NetMessages.InputState guestInput,
                        Player hostPlayer,
                        Player guestPlayer) {
        if (levelManager == null) {
            return;
        }
        boolean hostHoldInteract = hostInput != null && hostInput.revive;
        boolean guestHoldInteract = guestInput != null && guestInput.revive;

        for (AntidoteStation station : levelManager.getAntidoteStations()) {
            if (!station.isAvailable()) {
                continue;
            }

            Player crafter = null;
            if (hostHoldInteract && canCraftAntidote(hostPlayer, station)) {
                crafter = hostPlayer;
            } else if (guestHoldInteract && canCraftAntidote(guestPlayer, station)) {
                crafter = guestPlayer;
            }

            if (crafter == null) {
                station.setProgress(0f);
                continue;
            }

            float next = station.getProgress() + delta;
            if (next >= antidoteCraftTime) {
                crafter.hasAntidote = true;
                station.markUsed();
                soundSink.send(NetMessages.SoundType.COLLECT, crafter.getPosition().x, crafter.getPosition().y);
            } else {
                station.setProgress(next);
            }
        }
    }

    void updateApplications(float delta,
                            NetMessages.InputState hostInput,
                            NetMessages.InputState guestInput,
                            Player hostPlayer,
                            Player guestPlayer) {
        boolean hostHoldInteract = hostInput != null && hostInput.revive;
        boolean guestHoldInteract = guestInput != null && guestInput.revive;
        updateForPlayer(1, hostPlayer, hostHoldInteract, delta);
        updateForPlayer(2, guestPlayer, guestHoldInteract, delta);
    }

    private boolean canCraftAntidote(Player player, AntidoteStation station) {
        return player != null
            && !player.isDowned()
            && !player.hasAntidote
            && (player.getRole() == Player.Role.FLASHLIGHT || player.getRole() == Player.Role.ALL)
            && player.getPosition().dst(station.getPosition()) <= antidoteApplyRange;
    }

    private void updateForPlayer(int playerId, Player player, boolean holdingInteract, float delta) {
        if (levelManager == null || player == null || player.isDowned() || !player.hasAntidote) {
            antidoteTimers.remove(playerId);
            return;
        }
        if (player.getRole() != Player.Role.FLASHLIGHT && player.getRole() != Player.Role.ALL) {
            antidoteTimers.remove(playerId);
            return;
        }

        LabEnemy target = null;
        float bestDistance = antidoteApplyRange;
        for (Enemy enemy : levelManager.getEnemies()) {
            if (!(enemy instanceof LabEnemy) || !enemy.isActive()) {
                continue;
            }
            LabEnemy labEnemy = (LabEnemy) enemy;
            if (!labEnemy.isStunned()) {
                continue;
            }
            float distance = player.getPosition().dst(labEnemy.getPosition());
            if (distance <= bestDistance) {
                bestDistance = distance;
                target = labEnemy;
            }
        }

        if (target == null || !holdingInteract) {
            antidoteTimers.remove(playerId);
            return;
        }

        float timer = antidoteTimers.getOrDefault(playerId, 0f) + delta;
        if (timer >= antidoteApplyTime) {
            player.hasAntidote = false;
            target.applyAntidote();
            antidoteTimers.remove(playerId);
            levelManager.checkObjectiveCompletion();
            soundSink.send(NetMessages.SoundType.COLLECT, player.getPosition().x, player.getPosition().y);
            if (antidoteUseListener != null) {
                antidoteUseListener.onAntidoteUsed(playerId);
            }
        } else {
            antidoteTimers.put(playerId, timer);
        }
    }
}
