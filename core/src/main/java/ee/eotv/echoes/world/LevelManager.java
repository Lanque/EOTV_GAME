package ee.eotv.echoes.world;

import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.maps.tiled.renderers.OrthogonalTiledMapRenderer;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.maps.MapLayer;
import com.badlogic.gdx.maps.objects.RectangleMapObject;
import com.badlogic.gdx.maps.tiled.TiledMap;
import com.badlogic.gdx.maps.tiled.TiledMapTile;
import com.badlogic.gdx.maps.tiled.TiledMapTileLayer;
import com.badlogic.gdx.maps.tiled.TiledMapTileSet;
import com.badlogic.gdx.maps.tiled.TmxMapLoader;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.physics.box2d.*;
import box2dLight.PointLight;
import box2dLight.RayHandler;
import ee.eotv.echoes.entities.*;
import java.util.ArrayList;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.Gdx;

public class LevelManager {

    public World world;
    public RayHandler rayHandler;
    public WorldContactListener contactListener;

    private ArrayList<PointLight> activeEchoes = new ArrayList<>();
    private boolean lightingEnabled = true;

    private ArrayList<Item> items = new ArrayList<>();
    private ArrayList<Door> doors = new ArrayList<>();
    private ArrayList<Enemy> enemies = new ArrayList<>();
    private ArrayList<Generator> generators = new ArrayList<>();
    private OrthogonalTiledMapRenderer mapRenderer;

    private ExitZone exitZone;
    private Door exitDoor;
    private boolean exitUnlocked = false;

    private float playerSpawnX = 5f;  // Default spawn position
    private float playerSpawnY = 5f;

    private TiledMap map;

    public LevelManager() {
        this(true);
    }

    public void renderMap(OrthographicCamera camera) {
        if (mapRenderer == null || map == null) {
            System.err.println("Cannot render: mapRenderer or map is null");
            return;
        }

        mapRenderer.setView(camera);


        int[] layers = new int[4];
        int layerCount = 0;


        for (int i = 0; i < map.getLayers().getCount(); i++) {
            String name = map.getLayers().get(i).getName();
            if (name.equals("floor")) {
                layers[layerCount++] = i;
            } else if (name.equals("wall")) {
                layers[layerCount++] = i;
            } else if (name.equals("dungeon")) {
                layers[layerCount++] = i;
            } else if (name.equals("doors")) {
                layers[layerCount++] = i;
            }
        }


        if (layerCount > 0) {
            int[] finalLayers = new int[layerCount];
            System.arraycopy(layers, 0, finalLayers, 0, layerCount);
            mapRenderer.render(finalLayers);
        } else {

            System.out.println("No specific layers found, rendering all layers");
            mapRenderer.render();
        }
    }

    public LevelManager(boolean enableLighting) {
        world = new World(new Vector2(0, 0), true);
        contactListener = new WorldContactListener();
        world.setContactListener(contactListener);

        try {
            // DEBUGGIMINE; ET KÕIK TÖÖTAKS CHECK
            map = new TmxMapLoader().load("maps/level1.tmx");
            System.out.println("Map loaded successfully!");


            for (TiledMapTileSet tileset : map.getTileSets()) {
                System.out.println("Tileset: " + tileset.getName() + " - Tiles: " + tileset.size());
                if (tileset.size() == 0) {
                    System.err.println("WARNING: Tileset '" + tileset.getName() + "' has no tiles! Check image path.");
                }


                if (tileset.size() > 0) {
                    TiledMapTile firstTile = tileset.getTile(tileset.iterator().next().getId());
                    if (firstTile != null && firstTile.getTextureRegion() != null) {
                        System.out.println("  ✓ Tiles have textures");
                    } else {
                        System.err.println("  ✗ WARNING: Tiles exist but have NO TEXTURES!");
                        System.err.println("  → Check that your tileset image path is correct in the .tmx file");
                        System.err.println("  → Image should be in assets/maps/ or use relative path from there");
                    }
                }
            }

            // Check layers - ENHANCED DEBUG
            System.out.println("\n=== LAYER DETAILS ===");
            for (int i = 0; i < map.getLayers().getCount(); i++) {
                MapLayer layer = map.getLayers().get(i);
                System.out.println("Layer " + i + ": " + layer.getName() + " - Type: " + layer.getClass().getSimpleName());


                if (layer instanceof TiledMapTileLayer) {
                    TiledMapTileLayer tileLayer = (TiledMapTileLayer) layer;
                    int tileCount = 0;
                    TiledMapTileLayer.Cell firstCell = null;
                    for (int x = 0; x < tileLayer.getWidth(); x++) {
                        for (int y = 0; y < tileLayer.getHeight(); y++) {
                            TiledMapTileLayer.Cell cell = tileLayer.getCell(x, y);
                            if (cell != null) {
                                tileCount++;
                                if (firstCell == null) {
                                    firstCell = cell;
                                }
                            }
                        }
                    }
                    System.out.println("  - Dimensions: " + tileLayer.getWidth() + "x" + tileLayer.getHeight());
                    System.out.println("  - Tile size: " + (int)tileLayer.getTileWidth() + "x" + (int)tileLayer.getTileHeight());
                    System.out.println("  - Non-empty cells: " + tileCount);

                    // Check if cells have tiles with textures
                    if (firstCell != null && firstCell.getTile() != null) {
                        TiledMapTile tile = firstCell.getTile();
                        System.out.println("  - First tile ID: " + tile.getId());
                        System.out.println("  - Has texture: " + (tile.getTextureRegion() != null));
                        if (tile.getTextureRegion() != null) {
                            System.out.println("  - Texture dimensions: " +
                                tile.getTextureRegion().getRegionWidth() + "x" +
                                tile.getTextureRegion().getRegionHeight());
                        }
                    } else if (tileCount > 0) {
                        System.err.println("  ✗ WARNING: Layer has cells but they have no tiles!");
                    }
                }
            }
            System.out.println("=====================\n");

        } catch (Exception e) {
            System.err.println("Failed to load map: " + e.getMessage());
            e.printStackTrace();
        }


        mapRenderer = new OrthogonalTiledMapRenderer(map, 1/32f);
        System.out.println("Map renderer created with unit scale: 1/32");

        lightingEnabled = enableLighting;

        if (enableLighting) {
            rayHandler = new RayHandler(world);

            rayHandler.setAmbientLight(0.02f, 0.02f, 0.05f, 0.3f);
            rayHandler.setShadows(true);


        }

        loadWalls();
        loadSpawns();
    }

    private void loadSpawns() {
        // Look for an "Objects" or "Spawns" layer
        MapLayer spawnLayer = map.getLayers().get("Spawns");
        if (spawnLayer == null) {
            spawnLayer = map.getLayers().get("Objects");
        }
        if (spawnLayer == null) {
            System.err.println("WARNING: No 'Spawns' or 'Objects' layer found in map!");
            return;
        }

        int spawnCount = 0;

        // Load rectangle objects (for zones, doors, etc)
        for (RectangleMapObject obj : spawnLayer.getObjects().getByType(RectangleMapObject.class)) {
            Rectangle r = obj.getRectangle();
            String type = obj.getName();
            if (type == null) {
                type = (String) obj.getProperties().get("type");
            }

            if (type == null) continue;

            // Convert pixel coordinates to game units
            float x = r.x / 32f;
            float y = r.y / 32f;
            float width = r.width / 32f;
            float height = r.height / 32f;

            handleSpawn(type, x, y, width, height, obj);
            spawnCount++;
        }

        System.out.println("Loaded " + spawnCount + " spawn points");
        System.out.println("Level contains:");
        System.out.println("  - " + generators.size() + " generators (need " + generators.size() + " to unlock exit)");
        System.out.println("  - " + doors.size() + " doors");
        System.out.println("  - " + enemies.size() + " enemies");
        System.out.println("  - " + items.size() + " items");
    }

    private void handleSpawn(String type, float x, float y, float width, float height, RectangleMapObject obj) {
        type = type.toLowerCase().trim();

        // Use center of the rectangle for spawn position
        float centerX = x + width / 2;
        float centerY = y + height / 2;

        switch (type) {
            case "player":
            case "playerspawn":
            case "player_spawn":
                // Store player spawn position
                this.playerSpawnX = centerX;
                this.playerSpawnY = centerY;
                System.out.println("Player spawn at: " + centerX + ", " + centerY);
                break;

            case "enemy":
            case "enemyspawn":
            case "enemy_spawn":
                spawnEnemy(centerX, centerY);
                System.out.println("Spawned enemy at: " + centerX + ", " + centerY);
                break;

            case "door":
                // Regular doors require keycard to open
                Door keycardDoor = new Door(world, centerX, centerY);
                // Note: Door class doesn't have setLocked, so these doors work like normal doors
                // You'll need to handle keycard logic in your game code
                doors.add(keycardDoor);
                System.out.println("Spawned door at: " + centerX + ", " + centerY + " (requires keycard)");
                break;

            case "locked_door":
            case "exit_door":
                // This is the main exit door - unlocks when all generators repaired
                exitDoor = new Door(world, centerX, centerY);
                // Note: Door will start closed, unlock it via open() when generators done
                doors.add(exitDoor);
                System.out.println("Spawned EXIT door at: " + centerX + ", " + centerY + " (unlocks when generators repaired)");
                break;

            case "generator":
                spawnGenerator(centerX, centerY);
                System.out.println("Spawned generator at: " + centerX + ", " + centerY);
                break;

            case "keycard":
            case "key":
                spawnItem(Item.Type.KEYCARD, centerX, centerY);
                System.out.println("Spawned keycard at: " + centerX + ", " + centerY);
                break;

            case "rock":
            case "stone":
                spawnItem(Item.Type.STONE, centerX, centerY);
                System.out.println("Spawned stone at: " + centerX + ", " + centerY);
                break;

            case "exit":
            case "exitzone":
            case "exit_zone":
            case "main_exit":
                // Create exit zone with the rectangle dimensions
                exitZone = new ExitZone(x, y, width, height);
                System.out.println("Exit zone at: " + centerX + ", " + centerY + " (unlocks when all generators repaired)");
                break;

            default:
                System.out.println("Unknown spawn type: " + type + " at " + centerX + ", " + centerY);
                break;
        }
    }

    private void loadWalls() {
        MapLayer layer = map.getLayers().get("Walls");
        if (layer == null) {
            System.err.println("WARNING: 'Walls' layer not found in map!");
            return;
        }

        int wallCount = 0;
        for (RectangleMapObject obj : layer.getObjects().getByType(RectangleMapObject.class)) {
            Rectangle r = obj.getRectangle();
            createWall(r.x / 32f, r.y / 32f, r.width / 32f, r.height / 32f);
            wallCount++;
        }
        System.out.println("Loaded " + wallCount + " walls");
    }

    public void spawnItem(Item.Type type, float x, float y) {
        items.add(new Item(type, x, y));
    }

    public void spawnDoor(float x, float y) {
        doors.add(new Door(world, x, y));
    }

    public void spawnEnemy(float x, float y) {
        enemies.add(new Enemy(world, x, y));
    }

    public void spawnGenerator(float x, float y) {
        generators.add(new Generator(x, y));
    }

    public ArrayList<Item> getItems() { return items; }
    public ArrayList<Door> getDoors() { return doors; }
    public ArrayList<Enemy> getEnemies() { return enemies; }
    public ArrayList<Generator> getGenerators() { return generators; }
    public ExitZone getExitZone() { return exitZone; }
    public Door getExitDoor() { return exitDoor; }
    public boolean isExitUnlocked() { return exitUnlocked; }
    public boolean isLightingEnabled() { return lightingEnabled; }
    public void setLightingEnabled(boolean enabled) { lightingEnabled = enabled; }

    public float getPlayerSpawnX() { return playerSpawnX; }
    public float getPlayerSpawnY() { return playerSpawnY; }
    public Vector2 getPlayerSpawnPosition() { return new Vector2(playerSpawnX, playerSpawnY); }

    /**
     * Call this in your update loop to check if generators are done and unlock exit door
     */
    public void checkGeneratorCompletion() {
        if (areAllGeneratorsRepaired() && !exitUnlocked) {
            exitUnlocked = true;

            // Open the exit door (use open() method since Door doesn't have setLocked)
            if (exitDoor != null) {
                exitDoor.open();
                System.out.println("All generators repaired! Exit door opened!");
            }

            System.out.println("All generators repaired! Exit is now unlocked!");
        }
    }

    private void createWall(float x, float y, float w, float h) {
        BodyDef bdef = new BodyDef();
        bdef.type = BodyDef.BodyType.StaticBody;
        bdef.position.set(x + w / 2, y + h / 2);
        Body body = world.createBody(bdef);
        PolygonShape shape = new PolygonShape();
        shape.setAsBox(w / 2, h / 2);
        body.createFixture(shape, 0);
        shape.dispose();
    }

    public void update(float delta) {
        world.step(1 / 60f, 6, 2);

        // Fade and remove old echoes
        for (int i = activeEchoes.size() - 1; i >= 0; i--) {
            PointLight echo = activeEchoes.get(i);
            Color color = echo.getColor();

            // Fade out over time
            color.a -= delta * 0.8f; // Adjust fade speed
            echo.setColor(color);

            // Remove when fully faded
            if (color.a <= 0.01f) {
                echo.remove();
                activeEchoes.remove(i);
            }
        }
    }

    public void dispose() {
        // Clean up echoes
        for (PointLight echo : activeEchoes) {
            echo.remove();
        }
        activeEchoes.clear();

        world.dispose();
        if (rayHandler != null) rayHandler.dispose();
        if (map != null) map.dispose();
        if (mapRenderer != null) mapRenderer.dispose();
    }

    public void addEcho(float x, float y, float radius, Color color) {
        if (rayHandler == null) return;
        Color adjusted = new Color(color);
        adjusted.a *= 0.6f;
        PointLight echo = new PointLight(rayHandler, 64, adjusted, radius, x, y);
        echo.setSoft(true);
        activeEchoes.add(echo);
    }

    public void updateClient(float delta) {}

    public boolean areAllGeneratorsRepaired() {
        if (generators.isEmpty()) return true;
        for (Generator g : generators) {
            if (!g.isRepaired()) return false;
        }
        return true;
    }

    public void setExitUnlocked(boolean unlocked) {
        exitUnlocked = unlocked;
    }
}
