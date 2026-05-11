package ee.eotv.echoes.server.room.support;

import ee.eotv.echoes.entities.Generator;
import ee.eotv.echoes.entities.Lever;
import ee.eotv.echoes.entities.Player;
import ee.eotv.echoes.net.NetMessages;
import ee.eotv.echoes.world.level.LevelManager;

import java.util.Map;
import java.util.function.Supplier;

public final class GameRoomDebugController {
    public interface Actions {
        void teleport(Player player, float targetX, float targetY, float offsetY);
    }

    private static final float DEFAULT_OFFSET_X = -1.8f;

    private final Supplier<LevelManager> levelManagerSupplier;
    private final Map<Integer, Integer> generatorTeleportIndex;
    private final Map<Integer, Integer> leverTeleportIndex;
    private final Actions actions;

    public GameRoomDebugController(Supplier<LevelManager> levelManagerSupplier,
                                   Map<Integer, Integer> generatorTeleportIndex,
                                   Map<Integer, Integer> leverTeleportIndex,
                                   Actions actions) {
        this.levelManagerSupplier = levelManagerSupplier;
        this.generatorTeleportIndex = generatorTeleportIndex;
        this.leverTeleportIndex = leverTeleportIndex;
        this.actions = actions;
    }

    public void handle(int playerId, Player player, Player guestPlayerEntity, NetMessages.DebugAction action) {
        LevelManager levelManager = levelManagerSupplier.get();
        if (player == null || action == null) {
            return;
        }
        if (levelManager == null) {
            return;
        }

        switch (action) {
            case SANITY_MINUS_25:
                player.setSanity(player.getSanity() - 25f);
                break;
            case SANITY_PLUS_25:
                player.setSanity(player.getSanity() + 25f);
                break;
            case SANITY_ZERO:
                player.setSanity(0f);
                break;
            case SANITY_FULL:
                player.setSanity(player.getMaxSanity());
                break;
            case TELEPORT_GENERATOR:
                teleportNearGenerator(playerId, player, guestPlayerEntity);
                break;
            case TELEPORT_LEVER:
                teleportNearLever(playerId, player, guestPlayerEntity);
                break;
            case TELEPORT_EXIT:
                teleportNearExit(playerId, player, guestPlayerEntity);
                break;
            case ADD_STONES:
                player.addAmmo(3);
                break;
            case TOGGLE_KEYCARD:
                player.setHasKeycard(!player.hasKeycard());
                break;
            case TOGGLE_GOD_MODE:
                player.setGodMode(!player.isGodMode());
                break;
            case REFILL_FLASHLIGHT:
                player.setFlashlightCharge(player.getMaxFlashlightCharge());
                player.setLightOn(true);
                break;
            case TOGGLE_INFINITE_DYNAMO:
                player.setInfiniteFlashlight(!player.isInfiniteFlashlight());
                break;
            case REVIVE_SELF:
                player.setDowned(false);
                break;
            case REPAIR_ALL_GENERATORS:
                levelManager.repairAllGenerators();
                break;
            case ACTIVATE_ALL_LEVERS:
                levelManager.activateAllLevers();
                break;
            case ACTIVATE_ALL_SOUND_PLATES:
                levelManager.activateAllSoundPlates();
                break;
            case UNLOCK_EXIT:
                levelManager.setExitUnlocked(true);
                break;
            case TOGGLE_ANTIDOTE:
                player.hasAntidote = !player.hasAntidote;
                break;
        }
    }

    private void teleportNearGenerator(int playerId, Player player, Player guestPlayerEntity) {
        LevelManager levelManager = levelManagerSupplier.get();
        if (levelManager == null || levelManager.getGenerators().isEmpty()) {
            return;
        }
        int index = generatorTeleportIndex.getOrDefault(playerId, 0);
        Generator generator = levelManager.getGenerators().get(index % levelManager.getGenerators().size());
        generatorTeleportIndex.put(playerId, index + 1);
        teleport(playerId, player, guestPlayerEntity, generator.getPosition().x, generator.getPosition().y);
    }

    private void teleportNearLever(int playerId, Player player, Player guestPlayerEntity) {
        LevelManager levelManager = levelManagerSupplier.get();
        if (levelManager == null || levelManager.getLevers().isEmpty()) {
            return;
        }
        int index = leverTeleportIndex.getOrDefault(playerId, 0);
        Lever lever = levelManager.getLevers().get(index % levelManager.getLevers().size());
        leverTeleportIndex.put(playerId, index + 1);
        teleport(playerId, player, guestPlayerEntity, lever.getPosition().x, lever.getPosition().y);
    }

    private void teleportNearExit(int playerId, Player player, Player guestPlayerEntity) {
        LevelManager levelManager = levelManagerSupplier.get();
        if (levelManager == null || levelManager.getExitZone() == null) {
            return;
        }
        float x = levelManager.getExitZone().getBounds().x;
        float y = levelManager.getExitZone().getBounds().y + levelManager.getExitZone().getBounds().height * 0.5f;
        teleport(playerId, player, guestPlayerEntity, x, y);
    }

    private void teleport(int playerId, Player player, Player guestPlayerEntity, float targetX, float targetY) {
        float offsetY = guestPlayerEntity != null ? (playerId == 1 ? 0.65f : -0.65f) : 0f;
        actions.teleport(player, targetX + DEFAULT_OFFSET_X, targetY, offsetY);
    }
}
