package ee.eotv.echoes.screens.multiplayer;

import com.badlogic.gdx.utils.TimeUtils;
import ee.eotv.echoes.entities.AntidoteStation;
import ee.eotv.echoes.entities.Door;
import ee.eotv.echoes.entities.Generator;
import ee.eotv.echoes.entities.Item;
import ee.eotv.echoes.entities.Lever;
import ee.eotv.echoes.entities.Player;
import ee.eotv.echoes.entities.PressurePlate;
import ee.eotv.echoes.entities.SoundPlate;
import ee.eotv.echoes.net.NetMessages;
import ee.eotv.echoes.net.NetworkClient;
import ee.eotv.echoes.world.level.LevelManager;

import java.util.HashMap;
import java.util.Map;

/**
 * Applies the latest multiplayer snapshot to local render state.
 */
public class MultiplayerWorldStateApplier {
    private static final float POSITION_MATCH_EPSILON = 0.01f;

    private NetMessages.WorldState previousState;
    private NetMessages.WorldState currentState;
    private long previousStateTimeMs;
    private long currentStateTimeMs;
    private final Map<Integer, Item> networkItemsById = new HashMap<>();
    private final EnemyStateSynchronizer enemyStateSynchronizer = new EnemyStateSynchronizer();

    public Result applyLatestState(NetworkClient client, LevelManager levelManager, Player localPlayer, Player remotePlayer,
                                   int localPlayerId, int remotePlayerId, int currentLevelIndex, float interpolationDelaySec) {
        updateStateBuffer(client);
        if (currentState == null) {
            return Result.noState(currentLevelIndex);
        }
        if (currentState.currentLevelIndex > 0 && currentState.currentLevelIndex != currentLevelIndex) {
            clearLevelState();
            return Result.levelChange(currentState.currentLevelIndex, currentState.gameOver, currentState.victory);
        }

        float alpha = computeInterpolationAlpha(interpolationDelaySec);
        applyPlayers(localPlayer, remotePlayer, localPlayerId, remotePlayerId, alpha);
        applyEnemies(levelManager, alpha);
        applyItems(levelManager);
        applyDoors(levelManager);
        applyGenerators(levelManager);
        applyLevers(levelManager);
        applySoundPlates(levelManager);
        applyPressurePlates(levelManager);
        applyAntidoteStations(levelManager);
        if (currentState.exitUnlocked != levelManager.isExitUnlocked()) {
            levelManager.setExitUnlocked(currentState.exitUnlocked);
        }
        return Result.applied(currentLevelIndex, currentState.gameOver, currentState.victory);
    }

    public void resetAfterLevelRebuild() {
        previousState = null;
        previousStateTimeMs = currentStateTimeMs;
        networkItemsById.clear();
    }

    public NetMessages.WorldState getCurrentState() {
        return currentState;
    }

    public boolean hasPlayerState(int playerId) {
        return findPlayerState(currentState, playerId) != null;
    }

    private void updateStateBuffer(NetworkClient client) {
        NetMessages.WorldState latestState = client.getLatestWorldState();
        if (latestState != null && (currentState == null || latestState.tick != currentState.tick)) {
            previousState = currentState;
            previousStateTimeMs = currentStateTimeMs;
            currentState = latestState;
            currentStateTimeMs = TimeUtils.millis();
        }
    }

    private float computeInterpolationAlpha(float interpolationDelaySec) {
        if (previousState == null) {
            return 1f;
        }
        long renderTime = TimeUtils.millis() - (long) (interpolationDelaySec * 1000f);
        long frameSpan = Math.max(1L, currentStateTimeMs - previousStateTimeMs);
        float alpha = (renderTime - previousStateTimeMs) / (float) frameSpan;
        if (alpha < 0f) {
            return 0f;
        }
        if (alpha > 1f) {
            return 1f;
        }
        return alpha;
    }

    private void applyPlayers(Player localPlayer, Player remotePlayer, int localPlayerId, int remotePlayerId, float alpha) {
        NetMessages.PlayerState currentLocalState = findPlayerState(currentState, localPlayerId);
        NetMessages.PlayerState currentRemoteState = findPlayerState(currentState, remotePlayerId);
        NetMessages.PlayerState previousLocalState = previousState == null ? null : findPlayerState(previousState, localPlayerId);
        NetMessages.PlayerState previousRemoteState = previousState == null ? null : findPlayerState(previousState, remotePlayerId);

        applyLocalPlayerState(localPlayer, currentLocalState);
        if (currentRemoteState == null && remotePlayer != null) {
            remotePlayer.setLightOn(false);
            remotePlayer.setPosition(-1000f, -1000f);
            return;
        }
        applyPlayerState(remotePlayer, currentRemoteState, previousRemoteState, alpha);
    }

    private void applyLocalPlayerState(Player localPlayer, NetMessages.PlayerState currentLocalState) {
        if (currentLocalState == null || localPlayer == null) {
            return;
        }
        float dx = currentLocalState.x - localPlayer.getPosition().x;
        float dy = currentLocalState.y - localPlayer.getPosition().y;
        float errorSq = dx * dx + dy * dy;
        Player.Role role = currentLocalState.role == null ? null : Player.fromNetRole(currentLocalState.role);
        if (errorSq < 0.04f) {
            localPlayer.syncNetworkStateNonPos(
                currentLocalState.lightOn,
                currentLocalState.running,
                currentLocalState.moving,
                currentLocalState.stamina,
                currentLocalState.sanity,
                currentLocalState.ammo,
                currentLocalState.hasKeycard,
                currentLocalState.aimAngle,
                role,
                currentLocalState.downed,
                currentLocalState.flashlightCharge,
                currentLocalState.infiniteFlashlight,
                currentLocalState.hasSlingshot,
                currentLocalState.hasAntidote
            );
            return;
        }

        float blend = errorSq > 2.25f ? 1.0f : 0.12f;
        localPlayer.setNetworkState(
            lerp(localPlayer.getPosition().x, currentLocalState.x, blend),
            lerp(localPlayer.getPosition().y, currentLocalState.y, blend),
            lerp(localPlayer.getVelocity().x, currentLocalState.vx, blend),
            lerp(localPlayer.getVelocity().y, currentLocalState.vy, blend),
            currentLocalState.lightOn,
            currentLocalState.running,
            currentLocalState.moving,
            currentLocalState.stamina,
            currentLocalState.sanity,
            currentLocalState.ammo,
            currentLocalState.hasKeycard,
            currentLocalState.aimAngle,
            role,
            currentLocalState.downed,
            currentLocalState.flashlightCharge,
            currentLocalState.infiniteFlashlight,
            currentLocalState.hasSlingshot,
            currentLocalState.hasAntidote
        );
    }

    private void applyPlayerState(Player target, NetMessages.PlayerState currentPlayerState,
                                  NetMessages.PlayerState previousPlayerState, float alpha) {
        if (currentPlayerState == null || target == null) {
            return;
        }
        float x = currentPlayerState.x;
        float y = currentPlayerState.y;
        float vx = currentPlayerState.vx;
        float vy = currentPlayerState.vy;
        if (previousPlayerState != null) {
            x = lerp(previousPlayerState.x, currentPlayerState.x, alpha);
            y = lerp(previousPlayerState.y, currentPlayerState.y, alpha);
            vx = lerp(previousPlayerState.vx, currentPlayerState.vx, alpha);
            vy = lerp(previousPlayerState.vy, currentPlayerState.vy, alpha);
        }
        Player.Role role = currentPlayerState.role == null ? null : Player.fromNetRole(currentPlayerState.role);
        target.setNetworkState(
            x,
            y,
            vx,
            vy,
            currentPlayerState.lightOn,
            currentPlayerState.running,
            currentPlayerState.moving,
            currentPlayerState.stamina,
            currentPlayerState.sanity,
            currentPlayerState.ammo,
            currentPlayerState.hasKeycard,
            currentPlayerState.aimAngle,
            role,
            currentPlayerState.downed,
            currentPlayerState.flashlightCharge,
            currentPlayerState.infiniteFlashlight,
            currentPlayerState.hasSlingshot,
            currentPlayerState.hasAntidote
        );
    }

    private void applyEnemies(LevelManager levelManager, float alpha) {
        enemyStateSynchronizer.apply(levelManager, currentState, previousState, alpha);
    }

    private void applyItems(LevelManager levelManager) {
        if (currentState.items != null) {
            for (Item item : levelManager.getItems()) {
                if (item != null) {
                    item.setActive(false);
                }
            }
            levelManager.getItems().clear();
            networkItemsById.clear();
            for (NetMessages.ItemState itemState : currentState.items) {
                if (itemState != null) {
                    spawnTrackedItem(
                        levelManager,
                        itemState.id,
                        itemState.type,
                        itemState.x,
                        itemState.y,
                        itemState.glowsInDarkness
                    );
                }
            }
        }
        if (currentState.itemDeltas != null) {
            for (NetMessages.ItemDelta itemDelta : currentState.itemDeltas) {
                if (itemDelta == null) {
                    continue;
                }
                if (itemDelta.removed) {
                    removeTrackedItem(levelManager, itemDelta.id, itemDelta.type, itemDelta.x, itemDelta.y);
                } else {
                    spawnTrackedItem(
                        levelManager,
                        itemDelta.id,
                        itemDelta.type,
                        itemDelta.x,
                        itemDelta.y,
                        itemDelta.glowsInDarkness
                    );
                }
            }
        }
    }

    private void applyDoors(LevelManager levelManager) {
        if (currentState.doors == null) {
            return;
        }
        for (NetMessages.DoorState doorState : currentState.doors) {
            for (Door door : levelManager.getDoors()) {
                if (Math.abs(door.getPosition().x - doorState.x) < POSITION_MATCH_EPSILON
                    && Math.abs(door.getPosition().y - doorState.y) < POSITION_MATCH_EPSILON) {
                    if (doorState.open && !door.isOpen()) {
                        door.open();
                    } else if (!doorState.open && door.isOpen()) {
                        door.close();
                    }
                }
            }
        }
    }

    private void applyGenerators(LevelManager levelManager) {
        if (currentState.generators == null) {
            return;
        }
        for (NetMessages.GeneratorState generatorState : currentState.generators) {
            if (generatorState == null || generatorState.index < 0
                || generatorState.index >= levelManager.getGenerators().size()) {
                continue;
            }
            Generator generator = levelManager.getGenerators().get(generatorState.index);
            generator.setRepairProgress(generatorState.progress);
            generator.setRepaired(generatorState.repaired);
        }
    }

    private void applyLevers(LevelManager levelManager) {
        if (currentState.levers == null) {
            return;
        }
        for (NetMessages.LeverState leverState : currentState.levers) {
            if (leverState == null || leverState.index < 0 || leverState.index >= levelManager.getLevers().size()) {
                continue;
            }
            Lever lever = levelManager.getLevers().get(leverState.index);
            lever.setProgress(leverState.progress);
            lever.setActivated(leverState.activated);
        }
    }

    private void applySoundPlates(LevelManager levelManager) {
        if (currentState.soundPlates == null) {
            return;
        }
        for (NetMessages.SoundPlateState soundPlateState : currentState.soundPlates) {
            if (soundPlateState == null || soundPlateState.index < 0
                || soundPlateState.index >= levelManager.getSoundPlates().size()) {
                continue;
            }
            SoundPlate plate = levelManager.getSoundPlates().get(soundPlateState.index);
            plate.setActivated(soundPlateState.activated);
        }
    }

    private void applyPressurePlates(LevelManager levelManager) {
        if (currentState.pressurePlates == null) {
            return;
        }
        for (NetMessages.PressurePlateState plateState : currentState.pressurePlates) {
            if (plateState == null || plateState.index < 0 || plateState.index >= levelManager.getPressurePlates().size()) {
                continue;
            }
            PressurePlate plate = levelManager.getPressurePlates().get(plateState.index);
            plate.restoreState(plateState.pressed, plateState.lockedOpen);
            for (Door door : levelManager.getPlateDoors()) {
                if (door.getPairingId() != plate.getPairingId()) {
                    continue;
                }
                if (plateState.pressed || plateState.lockedOpen) {
                    if (!door.isOpen()) {
                        door.open();
                    }
                } else if (door.isOpen()) {
                    door.close();
                }
            }
        }
    }

    private void applyAntidoteStations(LevelManager levelManager) {
        if (currentState.antidoteStations == null) {
            return;
        }
        for (NetMessages.AntidoteStationState stationState : currentState.antidoteStations) {
            if (stationState == null || stationState.index < 0
                || stationState.index >= levelManager.getAntidoteStations().size()) {
                continue;
            }
            AntidoteStation station = levelManager.getAntidoteStations().get(stationState.index);
            station.restoreState(stationState.used, stationState.progress);
        }
    }

    private void spawnTrackedItem(LevelManager levelManager, int itemId, NetMessages.ItemType itemType,
                                  float x, float y, boolean glowsInDarkness) {
        removeTrackedItem(levelManager, itemId, itemType, x, y);
        levelManager.spawnItem(Item.fromNetType(itemType), x, y, glowsInDarkness);
        int lastIndex = levelManager.getItems().size() - 1;
        if (lastIndex >= 0) {
            networkItemsById.put(itemId, levelManager.getItems().get(lastIndex));
        }
    }

    private void removeTrackedItem(LevelManager levelManager, int itemId,
                                   NetMessages.ItemType itemType, float x, float y) {
        Item existingItem = networkItemsById.remove(itemId);
        if (existingItem != null) {
            existingItem.setActive(false);
            levelManager.getItems().remove(existingItem);
            return;
        }
        if (itemType == null) {
            return;
        }
        Item.Type fallbackType = Item.fromNetType(itemType);
        for (int i = 0; i < levelManager.getItems().size(); i++) {
            Item candidate = levelManager.getItems().get(i);
            if (candidate == null || candidate.getType() != fallbackType) {
                continue;
            }
            if (Math.abs(candidate.getPosition().x - x) > POSITION_MATCH_EPSILON
                || Math.abs(candidate.getPosition().y - y) > POSITION_MATCH_EPSILON) {
                continue;
            }
            candidate.setActive(false);
            levelManager.getItems().remove(i);
            return;
        }
    }

    private NetMessages.PlayerState findPlayerState(NetMessages.WorldState state, int playerId) {
        if (state == null || state.players == null) {
            return null;
        }
        for (NetMessages.PlayerState playerState : state.players) {
            if (playerState != null && playerState.id == playerId) {
                return playerState;
            }
        }
        return null;
    }

    private void clearLevelState() {
        previousState = null;
        previousStateTimeMs = currentStateTimeMs;
        networkItemsById.clear();
    }

    private float lerp(float from, float to, float alpha) {
        return from + (to - from) * alpha;
    }

    public static final class Result {
        private final boolean hasState;
        private final boolean levelChanged;
        private final int levelIndex;
        private final boolean gameOver;
        private final boolean victory;

        private Result(boolean hasState, boolean levelChanged, int levelIndex, boolean gameOver, boolean victory) {
            this.hasState = hasState;
            this.levelChanged = levelChanged;
            this.levelIndex = levelIndex;
            this.gameOver = gameOver;
            this.victory = victory;
        }

        public boolean hasState() {
            return hasState;
        }

        public boolean isLevelChanged() {
            return levelChanged;
        }

        public int getLevelIndex() {
            return levelIndex;
        }

        public boolean isGameOver() {
            return gameOver;
        }

        public boolean isVictory() {
            return victory;
        }

        public static Result noState(int levelIndex) {
            return new Result(false, false, levelIndex, false, false);
        }

        public static Result levelChange(int levelIndex, boolean gameOver, boolean victory) {
            return new Result(true, true, levelIndex, gameOver, victory);
        }

        public static Result applied(int levelIndex, boolean gameOver, boolean victory) {
            return new Result(true, false, levelIndex, gameOver, victory);
        }
    }
}
