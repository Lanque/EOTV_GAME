package ee.eotv.echoes.server.room;

import ee.eotv.echoes.entities.Player;
import ee.eotv.echoes.managers.StoneManager;
import ee.eotv.echoes.net.NetMessages;
import ee.eotv.echoes.server.room.state.RoomItemTracker;
import ee.eotv.echoes.world.level.GameLevelRegistry;
import ee.eotv.echoes.world.level.LevelManager;

final class GameRoomLevelCoordinator {
    interface PlayerFactory {
        Player create(LevelManager levelManager, float x, float y, Player.Role role, PlayerStateSnapshot snapshot);
    }

    interface StoneManagerFactory {
        StoneManager create(LevelManager levelManager);
    }

    static final class LevelTransition {
        private final int currentLevelIndex;
        private final LevelManager levelManager;
        private final StoneManager stoneManager;
        private final RoomItemTracker itemTracker;
        private final Player hostPlayer;
        private final Player guestPlayer;
        private final boolean victory;

        LevelTransition(int currentLevelIndex, LevelManager levelManager, StoneManager stoneManager,
                        RoomItemTracker itemTracker, Player hostPlayer, Player guestPlayer, boolean victory) {
            this.currentLevelIndex = currentLevelIndex;
            this.levelManager = levelManager;
            this.stoneManager = stoneManager;
            this.itemTracker = itemTracker;
            this.hostPlayer = hostPlayer;
            this.guestPlayer = guestPlayer;
            this.victory = victory;
        }

        int getCurrentLevelIndex() { return currentLevelIndex; }
        LevelManager getLevelManager() { return levelManager; }
        StoneManager getStoneManager() { return stoneManager; }
        RoomItemTracker getItemTracker() { return itemTracker; }
        Player getHostPlayer() { return hostPlayer; }
        Player getGuestPlayer() { return guestPlayer; }
        boolean isVictory() { return victory; }
    }

    static final class PlayerStateSnapshot {
        private final int ammo;
        private final float stamina;
        private final float sanity;
        private final float flashlightCharge;
        private final boolean lightOn;
        private final boolean infiniteFlashlight;
        private final boolean godMode;

        private PlayerStateSnapshot(Player player) {
            ammo = player.getAmmo();
            stamina = player.getStamina();
            sanity = player.getSanity();
            flashlightCharge = player.getFlashlightCharge();
            lightOn = player.isLightOn();
            infiniteFlashlight = player.isInfiniteFlashlight();
            godMode = player.isGodMode();
        }

        static PlayerStateSnapshot capture(Player player) {
            return player == null ? null : new PlayerStateSnapshot(player);
        }

        void apply(Player player) {
            player.setAmmo(ammo);
            player.setStamina(stamina);
            player.setSanity(sanity);
            player.setFlashlightCharge(flashlightCharge);
            player.setLightOn(lightOn);
            player.setInfiniteFlashlight(infiniteFlashlight);
            player.setGodMode(godMode);
        }
    }

    private static final float SPAWN_OFFSET_X = 1.5f;

    private final PlayerFactory playerFactory;
    private final StoneManagerFactory stoneManagerFactory;

    GameRoomLevelCoordinator(PlayerFactory playerFactory, StoneManagerFactory stoneManagerFactory) {
        this.playerFactory = playerFactory;
        this.stoneManagerFactory = stoneManagerFactory;
    }

    LevelManager createLevelManager(int levelIndex) {
        return new LevelManager(
            GameLevelRegistry.getAssetPath(levelIndex),
            GameLevelRegistry.getFilePath(levelIndex),
            false
        );
    }

    LevelTransition loadNextLevel(int currentLevelIndex, LevelManager currentLevelManager,
                                  Player hostPlayer, Player guestPlayer,
                                  Player.Role hostRole, Player.Role guestRole) {
        int nextLevelIndex = currentLevelIndex + 1;
        if (!GameLevelRegistry.hasLevel(nextLevelIndex)) {
            return new LevelTransition(currentLevelIndex, currentLevelManager, null, null, hostPlayer, guestPlayer, true);
        }

        PlayerStateSnapshot hostSnapshot = PlayerStateSnapshot.capture(hostPlayer);
        PlayerStateSnapshot guestSnapshot = PlayerStateSnapshot.capture(guestPlayer);
        if (hostPlayer != null) {
            hostPlayer.dispose();
        }
        if (guestPlayer != null) {
            guestPlayer.dispose();
        }
        if (currentLevelManager != null) {
            currentLevelManager.dispose();
        }

        LevelManager nextLevelManager = createLevelManager(nextLevelIndex);
        StoneManager nextStoneManager = stoneManagerFactory.create(nextLevelManager);
        RoomItemTracker nextItemTracker = new RoomItemTracker(nextLevelManager.getItems());

        float spawnX = nextLevelManager.getPlayerSpawnX();
        float spawnY = nextLevelManager.getPlayerSpawnY();
        Player nextHost = playerFactory.create(nextLevelManager, spawnX, spawnY, hostRole, hostSnapshot);
        Player nextGuest = guestRole == null
            ? null
            : playerFactory.create(nextLevelManager, spawnX + SPAWN_OFFSET_X, spawnY, guestRole, guestSnapshot);
        if (nextHost != null) {
            nextHost.setHasKeycard(false);
        }
        if (nextGuest != null) {
            nextGuest.setHasKeycard(false);
        }

        return new LevelTransition(nextLevelIndex, nextLevelManager, nextStoneManager, nextItemTracker, nextHost, nextGuest, false);
    }
}
