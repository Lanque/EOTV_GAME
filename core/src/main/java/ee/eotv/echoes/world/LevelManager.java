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
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.File;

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

    private float playerSpawnX = 5f;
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

        lightingEnabled = enableLighting;

        if (enableLighting) {
            // CLIENT: load with full graphics
            try {
                map = new TmxMapLoader().load("maps/level1.tmx");
                System.out.println("Map loaded successfully!");
            } catch (Exception e) {
                System.err.println("Failed to load map: " + e.getMessage());
                e.printStackTrace();
            }

            mapRenderer = new OrthogonalTiledMapRenderer(map, 1/32f);
            System.out.println("Map renderer created with unit scale: 1/32");

            rayHandler = new RayHandler(world);
            rayHandler.setAmbientLight(0.02f, 0.02f, 0.05f, 0.3f);
            rayHandler.setShadows(true);

            loadWalls();
            loadSpawns();
        } else {
            // SERVER: parse TMX directly, no textures
            loadMapServer("assets/maps/level1.tmx");
        }
    }

    // SERVER-SIDE: parse TMX with plain XML, no LibGDX graphics
    private void loadMapServer(String path) {
        try {
            File file = new File(path);
            if (!file.exists()) {
                System.err.println("Map file not found: " + path);
                return;
            }

            DocumentBuilder builder = DocumentBuilderFactory.newInstance().newDocumentBuilder();
            Document doc = builder.parse(file);
            doc.getDocumentElement().normalize();

            float mapHeightPx = 40 * 32f; // 40 tiles * 32px = 1280px

            NodeList objectGroups = doc.getElementsByTagName("objectgroup");
            for (int g = 0; g < objectGroups.getLength(); g++) {
                Element group = (Element) objectGroups.item(g);
                String groupName = group.getAttribute("name");

                NodeList objects = group.getElementsByTagName("object");
                for (int i = 0; i < objects.getLength(); i++) {
                    Element obj = (Element) objects.item(i);

                    float x = Float.parseFloat(obj.getAttribute("x"));
                    float y = Float.parseFloat(obj.getAttribute("y"));
                    float w = obj.hasAttribute("width") ? Float.parseFloat(obj.getAttribute("width")) : 0;
                    float h = obj.hasAttribute("height") ? Float.parseFloat(obj.getAttribute("height")) : 0;
                    String name = obj.getAttribute("name");

                    float ww = w / 32f;
                    float wh = h / 32f;
                    float wx = x / 32f;
                    float wy;

                    if (groupName.equals("Walls")) {
                        wy = (mapHeightPx - y - h) / 32f;
                        createWall(wx, wy, ww, wh);
                    } else if (groupName.equals("Spawns")) {
                        wy = (mapHeightPx - y) / 32f;
                        if (name != null && !name.isEmpty()) {
                            handleSpawn(name, wx, wy, ww, wh, null);
                        }
                    }
                }
            }

            System.out.println("Server map loaded successfully!");
            System.out.println("  - " + generators.size() + " generators");
            System.out.println("  - " + doors.size() + " doors");
            System.out.println("  - " + enemies.size() + " enemies");
            System.out.println("  - " + items.size() + " items");

        } catch (Exception e) {
            System.err.println("Failed to load map (server): " + e.getMessage());
            e.printStackTrace();
        }
    }

    private void loadSpawns() {
        MapLayer spawnLayer = map.getLayers().get("Spawns");
        if (spawnLayer == null) {
            spawnLayer = map.getLayers().get("Objects");
        }
        if (spawnLayer == null) {
            System.err.println("WARNING: No 'Spawns' or 'Objects' layer found in map!");
            return;
        }

        int spawnCount = 0;

        for (RectangleMapObject obj : spawnLayer.getObjects().getByType(RectangleMapObject.class)) {
            Rectangle r = obj.getRectangle();
            String type = obj.getName();
            if (type == null) {
                type = (String) obj.getProperties().get("type");
            }

            if (type == null) continue;

            float x = r.x / 32f;
            float y = r.y / 32f;
            float width = r.width / 32f;
            float height = r.height / 32f;

            handleSpawn(type, x, y, width, height, obj);
            spawnCount++;
        }

        System.out.println("Loaded " + spawnCount + " spawn points");
        System.out.println("Level contains:");
        System.out.println("  - " + generators.size() + " generators");
        System.out.println("  - " + doors.size() + " doors");
        System.out.println("  - " + enemies.size() + " enemies");
        System.out.println("  - " + items.size() + " items");
    }

    private void handleSpawn(String type, float x, float y, float width, float height, RectangleMapObject obj) {
        type = type.toLowerCase().trim();

        float centerX = x + width / 2;
        float centerY = y + height / 2;

        switch (type) {
            case "player":
            case "playerspawn":
            case "player_spawn":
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
                Door keycardDoor = new Door(world, centerX, centerY);
                doors.add(keycardDoor);
                System.out.println("Spawned door at: " + centerX + ", " + centerY);
                break;

            case "locked_door":
            case "exit_door":
                exitDoor = new Door(world, centerX, centerY);
                doors.add(exitDoor);
                System.out.println("Spawned EXIT door at: " + centerX + ", " + centerY);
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
                exitZone = new ExitZone(x, y, width, height);
                System.out.println("Exit zone at: " + centerX + ", " + centerY);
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

    public void checkGeneratorCompletion() {
        if (areAllGeneratorsRepaired() && !exitUnlocked) {
            exitUnlocked = true;
            if (exitDoor != null) {
                exitDoor.open();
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

        if (rayHandler != null) {
            for (int i = activeEchoes.size() - 1; i >= 0; i--) {
                PointLight echo = activeEchoes.get(i);
                Color color = echo.getColor();
                color.a -= delta * 0.8f;
                echo.setColor(color);
                if (color.a <= 0.01f) {
                    echo.remove();
                    activeEchoes.remove(i);
                }
            }
        }
    }

    public void dispose() {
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
