package ee.eotv.echoes.world.io;

import com.badlogic.gdx.maps.MapLayer;
import com.badlogic.gdx.maps.objects.RectangleMapObject;
import com.badlogic.gdx.maps.tiled.TiledMap;
import com.badlogic.gdx.math.Rectangle;
import ee.eotv.echoes.entities.Door;
import ee.eotv.echoes.entities.ExitZone;
import ee.eotv.echoes.entities.Item;
import ee.eotv.echoes.util.GameLog;
import ee.eotv.echoes.world.level.LevelManager;

public final class LevelSpawnLoader {
    private static final String LOG_SOURCE = "LevelManager";
    private int nextComputerPairingId = 1;
    private int nextComputerDoorPairingId = 1;

    void beginLoad() {
        nextComputerPairingId = 1;
        nextComputerDoorPairingId = 1;
    }

    public void load(TiledMap map, LevelManager levelManager) {
        beginLoad();
        MapLayer spawnLayer = map.getLayers().get("Spawns");
        if (spawnLayer == null) {
            spawnLayer = map.getLayers().get("Objects");
        }
        if (spawnLayer == null) {
            GameLog.warn(LOG_SOURCE, "No 'Spawns' or 'Objects' layer found in map.");
            return;
        }

        int spawnCount = 0;
        for (RectangleMapObject obj : spawnLayer.getObjects().getByType(RectangleMapObject.class)) {
            Rectangle rectangle = obj.getRectangle();

            String type = obj.getName();
            if (type == null || type.isEmpty()) {
                type = (String) obj.getProperties().get("type");
            }
            if (type == null || type.isEmpty()) {
                type = (String) obj.getProperties().get("class");
            }
            if (type == null) {
                continue;
            }

            int pairingId = 0;
            Object rawPairingId = obj.getProperties().get("pairing_id");
            if (rawPairingId instanceof Integer) {
                pairingId = (Integer) rawPairingId;
            } else if (rawPairingId instanceof String) {
                try {
                    pairingId = Integer.parseInt((String) rawPairingId);
                } catch (NumberFormatException ignored) {
                    pairingId = 0;
                }
            }

            float x = rectangle.x / 32f;
            float y = rectangle.y / 32f;
            float width = rectangle.width / 32f;
            float height = rectangle.height / 32f;
            loadSpawn(levelManager, type, x, y, width, height, pairingId);
            spawnCount++;
        }

        GameLog.debug(LOG_SOURCE, "Loaded " + spawnCount + " spawn points.");
    }

    void loadSpawn(LevelManager levelManager, String type, float x, float y, float width, float height) {
        loadSpawn(levelManager, type, x, y, width, height, 0);
    }

    void loadSpawn(LevelManager levelManager, String type, float x, float y, float width, float height, int pairingId) {
        String normalizedType = type.toLowerCase().trim();
        float centerX = x + width / 2f;
        float centerY = y + height / 2f;

        switch (normalizedType) {
            case "player":
            case "playerspawn":
            case "player_spawn":
                levelManager.setPlayerSpawn(centerX, centerY);
                GameLog.debug(LOG_SOURCE, "Player spawn set to (" + centerX + ", " + centerY + ").");
                break;

            case "enemy":
            case "enemyspawn":
            case "enemy_spawn":
                levelManager.spawnEnemy(centerX, centerY);
                GameLog.debug(LOG_SOURCE, "Spawned enemy at (" + centerX + ", " + centerY + ").");
                break;

            case "lab_enemy":
                levelManager.spawnLabEnemy(centerX, centerY);
                GameLog.debug(LOG_SOURCE, "Spawned lab enemy at (" + centerX + ", " + centerY + ").");
                break;

            case "door":
                Door keycardDoor = new Door(levelManager.getWorld(), x, y, width, height);
                keycardDoor.setControlType(Door.ControlType.KEYCARD);
                levelManager.addDoor(keycardDoor);
                GameLog.debug(LOG_SOURCE, "Spawned door at (" + centerX + ", " + centerY + ").");
                break;

            case "locked_door":
            case "exit_door":
                Door exitDoor = new Door(levelManager.getWorld(), x, y, width, height);
                exitDoor.setControlType(Door.ControlType.EXIT);
                levelManager.setExitDoor(exitDoor);
                levelManager.addDoor(exitDoor);
                GameLog.debug(LOG_SOURCE, "Spawned exit door at (" + centerX + ", " + centerY + ").");
                break;

            case "generator":
                float generatorX = width > 0f ? centerX : x + 0.35f;
                float generatorY = height > 0f ? centerY : y + 0.3f;
                levelManager.spawnGenerator(generatorX, generatorY);
                GameLog.debug(LOG_SOURCE, "Spawned generator at (" + generatorX + ", " + generatorY + ").");
                break;

            case "computer":
            case "terminal":
                levelManager.spawnGenerator(centerX, centerY);
                levelManager.getGenerators().get(levelManager.getGenerators().size() - 1)
                    .setPairingId(resolveComputerPairingId(pairingId));
                GameLog.debug(LOG_SOURCE, "Spawned paired computer at (" + centerX + ", " + centerY + ").");
                break;

            case "computer_door":
                Door computerDoor = new Door(levelManager.getWorld(), x, y, width, height);
                computerDoor.setControlType(Door.ControlType.SOFTWARE);
                computerDoor.setPairingId(resolveComputerDoorPairingId(pairingId));
                levelManager.addDoor(computerDoor);
                GameLog.debug(LOG_SOURCE, "Spawned computer door at (" + centerX + ", " + centerY + ").");
                break;

            case "lever":
            case "switch_lever":
                levelManager.spawnLever(centerX, centerY);
                GameLog.debug(LOG_SOURCE, "Spawned lever at (" + centerX + ", " + centerY + ").");
                break;

            case "keycard":
            case "key":
                levelManager.spawnItem(Item.Type.KEYCARD, centerX, centerY);
                GameLog.debug(LOG_SOURCE, "Spawned keycard at (" + centerX + ", " + centerY + ").");
                break;

            case "rock":
            case "stone":
                levelManager.spawnItem(Item.Type.STONE, centerX, centerY);
                GameLog.debug(LOG_SOURCE, "Spawned stone at (" + centerX + ", " + centerY + ").");
                break;

            case "slingshot":
                levelManager.spawnItem(Item.Type.SLINGSHOT, centerX, centerY);
                GameLog.debug(LOG_SOURCE, "Spawned slingshot at (" + centerX + ", " + centerY + ").");
                break;

            case "antidote":
                levelManager.spawnItem(Item.Type.ANTIDOTE, centerX, centerY);
                GameLog.debug(LOG_SOURCE, "Spawned antidote at (" + centerX + ", " + centerY + ").");
                break;

            case "antidote_machine":
                levelManager.spawnAntidoteStation(centerX, centerY);
                GameLog.debug(LOG_SOURCE, "Spawned antidote station at (" + centerX + ", " + centerY + ").");
                break;

            case "exit":
            case "exitzone":
            case "exit_zone":
            case "main_exit":
                levelManager.setExitZone(new ExitZone(x, y, width, height));
                GameLog.debug(LOG_SOURCE, "Spawned exit zone at (" + centerX + ", " + centerY + ").");
                break;

            case "sound_plate":
            case "soundplate":
            case "sound_plate_a":
            case "sound_plate_b":
                levelManager.spawnSoundPlate(x, y, width, height);
                GameLog.debug(LOG_SOURCE, "Spawned sound plate at (" + centerX + ", " + centerY + ").");
                break;

            case "pressure_plate":
                levelManager.spawnPressurePlate(x, y, width, height, pairingId);
                GameLog.debug(LOG_SOURCE, "Spawned pressure plate at (" + centerX + ", " + centerY + ").");
                break;

            case "plate_door":
                Door plateDoor = new Door(levelManager.getWorld(), x, y, width, height);
                plateDoor.setControlType(Door.ControlType.PRESSURE_PLATE);
                plateDoor.setPairingId(pairingId);
                levelManager.addDoor(plateDoor);
                levelManager.getPlateDoors().add(plateDoor);
                GameLog.debug(LOG_SOURCE, "Spawned plate door at (" + centerX + ", " + centerY + ").");
                break;

            case "safezone":
            case "safe_zone":
            case "sanity_safe":
                levelManager.addSafeZone(x, y, width, height);
                GameLog.debug(LOG_SOURCE, "Spawned sanity safe zone at (" + centerX + ", " + centerY + ").");
                break;

            default:
                GameLog.warn(LOG_SOURCE, "Unknown spawn type '" + normalizedType + "' at (" + centerX + ", " + centerY + ").");
                break;
        }
    }

    private int resolveComputerPairingId(int pairingId) {
        if (pairingId > 0) {
            return pairingId;
        }
        return nextComputerPairingId++;
    }

    private int resolveComputerDoorPairingId(int pairingId) {
        if (pairingId > 0) {
            return pairingId;
        }
        return nextComputerDoorPairingId++;
    }
}
