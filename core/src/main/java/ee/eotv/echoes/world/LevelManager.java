package ee.eotv.echoes.world;

import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.maps.tiled.renderers.OrthogonalTiledMapRenderer;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.maps.MapLayer;
import com.badlogic.gdx.maps.objects.RectangleMapObject;
import com.badlogic.gdx.maps.tiled.TiledMap;
import com.badlogic.gdx.maps.tiled.TmxMapLoader;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.physics.box2d.*;
import box2dLight.PointLight;
import box2dLight.RayHandler;
import ee.eotv.echoes.entities.*;
import java.util.ArrayList;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.File;
import java.io.InputStream;

public class LevelManager {
    private static final float FIXED_STEP = 1f / 60f;
    private static final float MAX_FRAME_DELTA = 0.25f;

    public World world;
    public RayHandler rayHandler;
    public WorldContactListener contactListener;

    private String currentLevel = "level1";

    private ArrayList<PointLight> activeEchoes = new ArrayList<>();
    private ArrayList<Float> activeEchoTimers = new ArrayList<>();
    private ArrayList<Float> activeEchoBaseAlphas = new ArrayList<>();
    private static final float FOOTSTEP_ECHO_HOLD_TIME = 0.10f;
    private static final float FOOTSTEP_ECHO_FADE_TIME = 0.55f;

    private ArrayList<PointLight> stoneEchoes = new ArrayList<>();
    private ArrayList<Float>      stoneEchoTimers = new ArrayList<>();
    private ArrayList<Float>      stoneEchoBaseAlphas = new ArrayList<>();
    private static final float    STONE_ECHO_HOLD_TIME = 0.80f;
    private static final float    STONE_ECHO_FADE_TIME = 0.45f;

    private boolean lightingEnabled = true;

    private ArrayList<Item>      items      = new ArrayList<>();
    private ArrayList<Door>      doors      = new ArrayList<>();
    private ArrayList<Enemy>     enemies    = new ArrayList<>();
    private ArrayList<Generator> generators = new ArrayList<>();
    private ArrayList<Generator> computers  = new ArrayList<>(); // Level 2 — separate from generators
    private ArrayList<Rectangle> sanitySafeZones = new ArrayList<>();
    private ArrayList<Door> computerDoors = new ArrayList<>();
    private boolean hasExplicitSafeZones = false;
    private OrthogonalTiledMapRenderer mapRenderer;

    private ExitZone exitZone;
    private Door exitDoor;
    private boolean exitUnlocked = false;

    private float playerSpawnX = 5f;
    private float playerSpawnY = 5f;

    private TiledMap map;
    private float physicsAccumulator = 0f;

    private static final String[] VALID_RENDER_LAYERS = {
        // Level 1
        "floor", "wall", "dungeon", "doors",
        // Level 2
        "haigla", "põrand", "seinad", "nurgad", "surnukehad"
    };

    // -------------------------------------------------------------------------
    // Constructors
    // -------------------------------------------------------------------------

    public LevelManager() {
        this("level1", true);
    }

    public LevelManager(boolean enableLighting) {
        this("level1", enableLighting);
    }

    public LevelManager(String levelName, boolean enableLighting) {
        world = new World(new Vector2(0, 0), true);
        contactListener = new WorldContactListener();
        world.setContactListener(contactListener);

        currentLevel = levelName;
        lightingEnabled = enableLighting;

        if (enableLighting) {
            try {
                map = new TmxMapLoader().load("maps/" + levelName + ".tmx");
                System.out.println("Map loaded successfully: " + levelName);
            } catch (Exception e) {
                System.err.println("Failed to load map: " + e.getMessage());
                e.printStackTrace();
            }

            mapRenderer = new OrthogonalTiledMapRenderer(map, 1 / 32f);
            System.out.println("Map renderer created with unit scale: 1/32");

            rayHandler = new RayHandler(world);
            RayHandler.useDiffuseLight(true);
            RayHandler.setGammaCorrection(true);
            rayHandler.setAmbientLight(0.0f, 0.0f, 0.0f, 0.0f);
            rayHandler.setShadows(true);

            loadWalls();
            loadSpawns();
            loadSanityZonesClient();
            if (!hasExplicitSafeZones) addFallbackSafeZone();
        } else {
            loadMapServer("assets/maps/" + levelName + ".tmx");
            if (!hasExplicitSafeZones) addFallbackSafeZone();
        }
    }

    // -------------------------------------------------------------------------
    // Rendering
    // -------------------------------------------------------------------------

    public void renderMap(OrthographicCamera camera) {
        if (mapRenderer == null || map == null) {
            System.err.println("Cannot render: mapRenderer or map is null");
            return;
        }

        mapRenderer.setView(camera);

        int[] layers = new int[map.getLayers().getCount()];
        int layerCount = 0;

        for (int i = 0; i < map.getLayers().getCount(); i++) {
            String name = map.getLayers().get(i).getName();
            for (String valid : VALID_RENDER_LAYERS) {
                if (name.equals(valid)) {
                    layers[layerCount++] = i;
                    break;
                }
            }
        }

        if (layerCount > 0) {
            int[] finalLayers = new int[layerCount];
            System.arraycopy(layers, 0, finalLayers, 0, layerCount);
            mapRenderer.render(finalLayers);
        } else {
            mapRenderer.render();
        }
    }

    // -------------------------------------------------------------------------
    // Server-side map loading
    // -------------------------------------------------------------------------

    private void loadMapServer(String path) {
        try {
            File file = new File(path);
            Document doc = null;
            if (!file.exists()) {
                String[] alternates = {
                    "maps/" + currentLevel + ".tmx",
                    "../assets/maps/" + currentLevel + ".tmx",
                    "server/assets/maps/" + currentLevel + ".tmx"
                };
                for (String alt : alternates) {
                    File f = new File(alt);
                    if (f.exists()) { file = f; break; }
                }
            }

            DocumentBuilder builder = DocumentBuilderFactory.newInstance().newDocumentBuilder();
            if (file.exists()) {
                System.out.println("Loading server map from: " + file.getAbsolutePath());
                doc = builder.parse(file);
            } else {
                String[] classpathCandidates = {
                    "maps/" + currentLevel + ".tmx",
                    "assets/maps/" + currentLevel + ".tmx"
                };
                for (String cp : classpathCandidates) {
                    InputStream in = LevelManager.class.getClassLoader().getResourceAsStream(cp);
                    if (in != null) {
                        try {
                            System.out.println("Loading server map from classpath: " + cp);
                            doc = builder.parse(in);
                            break;
                        } finally {
                            in.close();
                        }
                    }
                }
                if (doc == null) {
                    System.err.println("Map file not found! Tried: " + path);
                    System.err.println("Working directory: " + new File(".").getAbsolutePath());
                    return;
                }
            }

            doc.getDocumentElement().normalize();

            Element mapElement = doc.getDocumentElement();
            int mapHeightTiles = Integer.parseInt(mapElement.getAttribute("height"));
            int tileHeight     = Integer.parseInt(mapElement.getAttribute("tileheight"));
            float mapHeightPx  = mapHeightTiles * tileHeight;

            System.out.println("Map: " + mapElement.getAttribute("width") + "x" + mapHeightTiles
                + " tiles, tilesize=" + mapElement.getAttribute("tilewidth") + "x" + tileHeight);

            NodeList allGroups = doc.getElementsByTagName("objectgroup");
            System.out.println("Found " + allGroups.getLength() + " objectgroup(s):");
            for (int g = 0; g < allGroups.getLength(); g++) {
                Element grp = (Element) allGroups.item(g);
                System.out.println("  -> '" + grp.getAttribute("name") + "'");
            }

            for (int g = 0; g < allGroups.getLength(); g++) {
                Element group = (Element) allGroups.item(g);
                String groupName = group.getAttribute("name");
                NodeList childNodes = group.getChildNodes();
                int objCount = 0;

                for (int i = 0; i < childNodes.getLength(); i++) {
                    Node node = childNodes.item(i);
                    if (node.getNodeType() != Node.ELEMENT_NODE) continue;
                    Element obj = (Element) node;
                    if (!obj.getTagName().equals("object")) continue;

                    String xStr = obj.getAttribute("x");
                    String yStr = obj.getAttribute("y");
                    if (xStr.isEmpty() || yStr.isEmpty()) continue;

                    float x = Float.parseFloat(xStr);
                    float y = Float.parseFloat(yStr);
                    float w = obj.hasAttribute("width")  ? Float.parseFloat(obj.getAttribute("width"))  : 0f;
                    float h = obj.hasAttribute("height") ? Float.parseFloat(obj.getAttribute("height")) : 0f;

                    String name = obj.getAttribute("name");
                    if (name == null || name.isEmpty()) name = obj.getAttribute("class");
                    if (name == null || name.isEmpty()) {
                        NodeList props = obj.getElementsByTagName("property");
                        for (int p = 0; p < props.getLength(); p++) {
                            Element prop = (Element) props.item(p);
                            String propName = prop.getAttribute("name");
                            if ("type".equalsIgnoreCase(propName) || "class".equalsIgnoreCase(propName)) {
                                name = prop.getAttribute("value");
                                break;
                            }
                        }
                    }

                    float wx = x / 32f;
                    float ww = w / 32f;
                    float wh = h / 32f;
                    float wy = (mapHeightPx - y - h) / 32f;

                    // FIX: case-insensitive wall layer name ("Walls" or "walls")
                    if (groupName.equalsIgnoreCase("walls")) {
                        createWall(wx, wy, ww, wh);
                        objCount++;
                    } else if (groupName.equals("SanityZones")) {
                        sanitySafeZones.add(new Rectangle(wx, wy, ww, wh));
                        hasExplicitSafeZones = true;
                        objCount++;
                    } else if (groupName.equals("Spawns")) {
                        if (name == null || name.isEmpty()) {
                            System.out.println("  [SKIP] id=" + obj.getAttribute("id")
                                + " at (" + x + "," + y + ") has no name");
                            continue;
                        }
                        float centerX = wx + ww / 2f;
                        float centerY = wy + wh / 2f;
                        System.out.println("  [SPAWN] '" + name + "' raw=("
                            + x + "," + y + ") size=" + w + "x" + h
                            + " -> world center=(" + centerX + "," + centerY + ")");
                        handleSpawn(name, wx, wy, ww, wh, null);
                        objCount++;
                    }
                }

                if (groupName.equalsIgnoreCase("walls") || groupName.equals("Spawns") || groupName.equals("SanityZones")) {
                    System.out.println("Processed " + objCount + " objects in group '" + groupName + "'");
                }
            }

            System.out.println("=== Server map loaded: " + currentLevel + " ===");
            System.out.println("  Player spawn: (" + playerSpawnX + ", " + playerSpawnY + ")");
            System.out.println("  Generators:   " + generators.size());
            System.out.println("  Computers:    " + computers.size());
            System.out.println("  Doors:        " + doors.size());
            System.out.println("  Enemies:      " + enemies.size());
            System.out.println("  Items:        " + items.size());
            System.out.println("  Exit zone:    " + (exitZone != null ? "YES" : "NO"));

        } catch (Exception e) {
            System.err.println("Failed to load map (server): " + e.getMessage());
            e.printStackTrace();
        }
    }

    // -------------------------------------------------------------------------
    // Client-side spawn loading
    // -------------------------------------------------------------------------

    private void loadSpawns() {
        MapLayer spawnLayer = map.getLayers().get("Spawns");
        if (spawnLayer == null) spawnLayer = map.getLayers().get("Objects");
        if (spawnLayer == null) {
            System.err.println("WARNING: No 'Spawns' or 'Objects' layer found in map!");
            return;
        }

        int spawnCount = 0;
        for (RectangleMapObject obj : spawnLayer.getObjects().getByType(RectangleMapObject.class)) {
            Rectangle r = obj.getRectangle();

            String type = obj.getName();
            if (type == null || type.isEmpty()) type = (String) obj.getProperties().get("type");
            if (type == null || type.isEmpty()) type = (String) obj.getProperties().get("class");
            if (type == null) continue;

            float x      = r.x      / 32f;
            float y      = r.y      / 32f;
            float width  = r.width  / 32f;
            float height = r.height / 32f;

            handleSpawn(type, x, y, width, height, obj);
            spawnCount++;
        }

        System.out.println("Loaded " + spawnCount + " spawn points");
        System.out.println("  Player spawn: (" + playerSpawnX + ", " + playerSpawnY + ")");
        System.out.println("  Generators: " + generators.size());
        System.out.println("  Computers:  " + computers.size());
        System.out.println("  Doors: " + doors.size());
        System.out.println("  Enemies: " + enemies.size());
        System.out.println("  Items: " + items.size());
    }

    // -------------------------------------------------------------------------
    // Spawn handler
    // -------------------------------------------------------------------------

    private void handleSpawn(String type, float x, float y, float width, float height, RectangleMapObject obj) {
        type = type.toLowerCase().trim();

        float centerX = x + width  / 2f;
        float centerY = y + height / 2f;

        switch (type) {

            case "player":
            case "playerspawn":
            case "player_spawn":
                this.playerSpawnX = centerX;
                this.playerSpawnY = centerY;
                System.out.println("Player spawn set to: " + centerX + ", " + centerY);
                break;

            case "enemy":
            case "enemyspawn":
            case "enemy_spawn":
                spawnEnemy(centerX, centerY);
                System.out.println("Spawned enemy at: " + centerX + ", " + centerY);
                break;

            // FIX: pass actual width/height so door colliders match map rectangles
            case "door":
                doors.add(new Door(world, x, y, width, height));
                System.out.println("Spawned door at: " + centerX + ", " + centerY);
                break;

            case "locked_door":
            case "exit_door":
                exitDoor = new Door(world, x, y, width, height);
                doors.add(exitDoor);
                System.out.println("Spawned EXIT door at: " + centerX + ", " + centerY);
                break;

            case "computer_door":
                Door computerDoor = new Door(world, x, y, width, height);
                doors.add(computerDoor);
                computerDoors.add(computerDoor); // track separately
                if (exitDoor == null) exitDoor = computerDoor;
                break;

            // Level 1 generators — repair all to unlock exit
            case "generator":
                spawnGenerator(centerX, centerY);
                System.out.println("Spawned generator at: " + centerX + ", " + centerY);
                break;

            // FIX: Level 2 computers — tracked in separate list, don't spawn generator visuals
            case "computer":
            case "terminal":
                Generator comp = new Generator(centerX, centerY);
                computers.add(comp);
                System.out.println("Spawned computer at: " + centerX + ", " + centerY);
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
            case "lift":
            case "elevator":
                exitZone = new ExitZone(x, y, width, height);
                System.out.println("Exit zone at: " + centerX + ", " + centerY);
                break;

            case "safezone":
            case "safe_zone":
            case "sanity_safe":
                sanitySafeZones.add(new Rectangle(x, y, width, height));
                hasExplicitSafeZones = true;
                System.out.println("Sanity safe zone at: " + centerX + ", " + centerY);
                break;

            default:
                System.out.println("Unknown spawn type: '" + type + "' at " + centerX + ", " + centerY);
                break;
        }
    }

    // -------------------------------------------------------------------------
    // Wall loading — FIX: supports both "Walls" (level 1) and "walls" (level 2)
    // -------------------------------------------------------------------------

    private void loadWalls() {
        MapLayer layer = map.getLayers().get("Walls");
        if (layer == null) layer = map.getLayers().get("walls");
        if (layer == null) {
            System.err.println("WARNING: No 'Walls' or 'walls' layer found in map!");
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

    private void loadSanityZonesClient() {
        if (map == null) return;
        MapLayer layer = map.getLayers().get("SanityZones");
        if (layer == null) return;
        for (RectangleMapObject obj : layer.getObjects().getByType(RectangleMapObject.class)) {
            Rectangle r = obj.getRectangle();
            sanitySafeZones.add(new Rectangle(r.x / 32f, r.y / 32f, r.width / 32f, r.height / 32f));
            hasExplicitSafeZones = true;
        }
    }

    private void addFallbackSafeZone() {
        float size = 5.0f;
        sanitySafeZones.add(new Rectangle(playerSpawnX - size * 0.5f, playerSpawnY - size * 0.5f, size, size));
    }

    // -------------------------------------------------------------------------
    // Public helpers
    // -------------------------------------------------------------------------

    public boolean isInSafeZone(float x, float y) {
        for (Rectangle r : sanitySafeZones) {
            if (r.contains(x, y)) return true;
        }
        return false;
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

    public String getCurrentLevel() { return currentLevel; }

    public ArrayList<Item>      getItems()      { return items; }
    public ArrayList<Door>      getDoors()       { return doors; }
    public ArrayList<Enemy>     getEnemies()     { return enemies; }
    public ArrayList<Generator> getGenerators()  { return generators; }
    public ArrayList<Generator> getComputers()   { return computers; }
    public ArrayList<Door> getComputerDoors() { return computerDoors; }
    public ExitZone             getExitZone()    { return exitZone; }
    public Door                 getExitDoor()    { return exitDoor; }
    public boolean              isExitUnlocked() { return exitUnlocked; }
    public boolean              isLightingEnabled()  { return lightingEnabled; }
    public void                 setLightingEnabled(boolean e) { lightingEnabled = e; }

    public float   getPlayerSpawnX()        { return playerSpawnX; }
    public float   getPlayerSpawnY()        { return playerSpawnY; }
    public Vector2 getPlayerSpawnPosition() { return new Vector2(playerSpawnX, playerSpawnY); }

    /**
     * FIX: level-aware completion check.
     * Level 1 — all generators repaired → unlock exit.
     * Level 2 — all computers activated → unlock computer_door.
     */
    public void checkGeneratorCompletion() {
        // Computer doors — each computer opens its paired door
        if (currentLevel.equals("level2")) {
            int[] computerToDoor = { 1, 2, 0 };
            for (int i = 0; i < computers.size(); i++) {
                if (computers.get(i).isRepaired()) {
                    int doorIndex = computerToDoor[i];
                    if (doorIndex < computerDoors.size() && !computerDoors.get(doorIndex).isOpen()) {
                        computerDoors.get(doorIndex).open();
                        System.out.println("Computer " + i + " activated — door " + doorIndex + " unlocked!");
                    }
                }
            }
        }

        // Generators unlock the exit door on both levels
        if (!exitUnlocked && areAllGeneratorsRepaired()) {
            exitUnlocked = true;
            if (exitDoor != null) exitDoor.open();
            System.out.println("All generators repaired! Exit unlocked!");
        }
    }

    private void createWall(float x, float y, float w, float h) {
        BodyDef bdef = new BodyDef();
        bdef.type = BodyDef.BodyType.StaticBody;
        bdef.position.set(x + w / 2f, y + h / 2f);
        Body body = world.createBody(bdef);
        PolygonShape shape = new PolygonShape();
        shape.setAsBox(w / 2f, h / 2f);
        body.createFixture(shape, 0);
        shape.dispose();
    }

    // -------------------------------------------------------------------------
    // Update loop
    // -------------------------------------------------------------------------

    public void update(float delta) {
        float frameDelta = Math.min(delta, MAX_FRAME_DELTA);
        physicsAccumulator += frameDelta;
        while (physicsAccumulator >= FIXED_STEP) {
            world.step(FIXED_STEP, 6, 2);
            physicsAccumulator -= FIXED_STEP;
        }

        if (rayHandler != null) {
            for (int i = activeEchoes.size() - 1; i >= 0; i--) {
                float timer = activeEchoTimers.get(i) - delta;
                activeEchoTimers.set(i, timer);

                if (timer <= 0f) {
                    activeEchoes.get(i).remove();
                    activeEchoes.remove(i);
                    activeEchoTimers.remove(i);
                    activeEchoBaseAlphas.remove(i);
                    continue;
                }

                if (timer <= FOOTSTEP_ECHO_FADE_TIME) {
                    PointLight echo = activeEchoes.get(i);
                    float baseAlpha = activeEchoBaseAlphas.get(i);
                    float alpha = Math.max(0f, baseAlpha * (timer / FOOTSTEP_ECHO_FADE_TIME));
                    Color c = echo.getColor();
                    echo.setColor(c.r, c.g, c.b, alpha);
                }
            }

            for (int i = stoneEchoes.size() - 1; i >= 0; i--) {
                float timer = stoneEchoTimers.get(i) - delta;
                stoneEchoTimers.set(i, timer);

                if (timer <= 0f) {
                    stoneEchoes.get(i).remove();
                    stoneEchoes.remove(i);
                    stoneEchoTimers.remove(i);
                    stoneEchoBaseAlphas.remove(i);
                } else if (timer <= STONE_ECHO_FADE_TIME) {
                    PointLight echo = stoneEchoes.get(i);
                    float baseAlpha = stoneEchoBaseAlphas.get(i);
                    float alpha = Math.max(0f, baseAlpha * (timer / STONE_ECHO_FADE_TIME));
                    Color c = echo.getColor();
                    echo.setColor(c.r, c.g, c.b, alpha);
                }
            }
        }
    }

    public void updateClient(float delta) {
        update(delta);
    }

    // -------------------------------------------------------------------------
    // Dispose
    // -------------------------------------------------------------------------

    public void dispose() {
        for (PointLight echo : activeEchoes) echo.remove();
        activeEchoes.clear();
        activeEchoTimers.clear();
        activeEchoBaseAlphas.clear();

        for (PointLight echo : stoneEchoes) echo.remove();
        stoneEchoes.clear();
        stoneEchoTimers.clear();
        stoneEchoBaseAlphas.clear();

        world.dispose();
        if (rayHandler  != null) rayHandler.dispose();
        if (map         != null) map.dispose();
        if (mapRenderer != null) mapRenderer.dispose();
    }

    // -------------------------------------------------------------------------
    // Echo lighting
    // -------------------------------------------------------------------------

    public void addEcho(float x, float y, float radius, Color color) {
        if (rayHandler == null || !lightingEnabled) return;
        Color adjusted = new Color(color);
        adjusted.a = Math.max(0.55f, adjusted.a);
        PointLight echo = new PointLight(rayHandler, 48, adjusted, radius, x, y);
        echo.setContactFilter((short) 0x0001, (short) 0, (short) ~Player.CATEGORY_PLAYER);
        echo.setSoft(true);
        echo.setXray(false);
        activeEchoes.add(echo);
        activeEchoTimers.add(FOOTSTEP_ECHO_HOLD_TIME + FOOTSTEP_ECHO_FADE_TIME);
        activeEchoBaseAlphas.add(adjusted.a);
    }

    public void addStoneEcho(float x, float y, float radius, Color color) {
        if (rayHandler == null || !lightingEnabled) return;
        Color adjusted = new Color(color);
        adjusted.a = 0.85f;
        PointLight echo = new PointLight(rayHandler, 64, adjusted, radius, x, y);
        echo.setContactFilter((short) 0x0001, (short) 0, (short) ~Player.CATEGORY_PLAYER);
        echo.setSoft(true);
        echo.setXray(false);
        stoneEchoes.add(echo);
        stoneEchoTimers.add(STONE_ECHO_HOLD_TIME + STONE_ECHO_FADE_TIME);
        stoneEchoBaseAlphas.add(adjusted.a);
    }

    // -------------------------------------------------------------------------
    // Completion checks
    // -------------------------------------------------------------------------

    public boolean areAllGeneratorsRepaired() {
        if (generators.isEmpty()) return true;
        for (Generator g : generators) {
            if (!g.isRepaired()) return false;
        }
        return true;
    }

    public boolean areAllComputersActivated() {
        if (computers.isEmpty()) return false;
        for (Generator c : computers) {
            if (!c.isRepaired()) return false;
        }
        return true;
    }

    public void setExitUnlocked(boolean unlocked) {
        exitUnlocked = unlocked;
    }
}
