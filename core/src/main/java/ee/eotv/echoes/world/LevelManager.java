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
    private static final String DEFAULT_ASSET_MAP_PATH =
        GameLevelRegistry.getAssetPath(GameLevelRegistry.getFirstLevelIndex());
    private static final String DEFAULT_FILE_MAP_PATH =
        GameLevelRegistry.getFilePath(GameLevelRegistry.getFirstLevelIndex());

    public World world;
    public RayHandler rayHandler;
    public WorldContactListener contactListener;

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

    private ArrayList<Item>         items               = new ArrayList<>();
    private ArrayList<Door>         doors               = new ArrayList<>();
    private ArrayList<Enemy>        enemies             = new ArrayList<>();
    private ArrayList<Generator>    generators          = new ArrayList<>();
    private ArrayList<Lever>        levers              = new ArrayList<>();
    private ArrayList<SoundPlate>   soundPlates         = new ArrayList<>();
    private ArrayList<AntidoteStation> antidoteStations = new ArrayList<>();
    private ArrayList<Rectangle>    sanitySafeZones     = new ArrayList<>();
    private ArrayList<PressurePlate> pressurePlates     = new ArrayList<>();
    private ArrayList<Door>         plateDoors          = new ArrayList<>();
    private ArrayList<float[]>      plateDoorMarkers    = new ArrayList<>(); // temp, cleared after load
    private boolean hasExplicitSafeZones = false;
    private OrthogonalTiledMapRenderer mapRenderer;

    // [NEW] Level 3 — track how many LabEnemies exist and how many are dead
    private int totalLabEnemies = 0;

    private ExitZone exitZone;
    private Door exitDoor;
    private boolean exitUnlocked = false;

    private float playerSpawnX = 5f;
    private float playerSpawnY = 5f;
    private final String assetMapPath;
    private final String fileMapPath;

    private TiledMap map;
    private float physicsAccumulator = 0f;

    public LevelManager() {
        this(DEFAULT_ASSET_MAP_PATH, DEFAULT_FILE_MAP_PATH, true);
    }

    public LevelManager(boolean enableLighting) {
        this(DEFAULT_ASSET_MAP_PATH, DEFAULT_FILE_MAP_PATH, enableLighting);
    }

    public LevelManager(String assetMapPath) {
        this(assetMapPath, resolveFilePath(assetMapPath), true);
    }

    public LevelManager(String assetMapPath, String fileMapPath, boolean enableLighting) {
        world = new World(new Vector2(0, 0), true);
        contactListener = new WorldContactListener();
        world.setContactListener(contactListener);
        this.assetMapPath = assetMapPath;
        this.fileMapPath = fileMapPath;
        lightingEnabled = enableLighting;

        if (enableLighting) {
            try {
                map = new TmxMapLoader().load(this.assetMapPath);
                System.out.println("Map loaded successfully!");
            } catch (Exception e) {
                System.err.println("Failed to load map: " + e.getMessage());
                e.printStackTrace();
                throw new IllegalStateException("Failed to load map: " + this.assetMapPath, e);
            }

            mapRenderer = new OrthogonalTiledMapRenderer(map, 1 / 32f);
            System.out.println("Map renderer created with unit scale: 1/32");

            rayHandler = new RayHandler(world);
            RayHandler.useDiffuseLight(true);
            RayHandler.setGammaCorrection(true);
            rayHandler.setAmbientLight(0f, 0f, 0f, 0f);
            rayHandler.setShadows(true);

            loadWalls();
            loadSpawns();
            matchPlateDoors();
            loadSanityZonesClient();
            if (!hasExplicitSafeZones) addFallbackSafeZone();
        } else {
            loadMapServer(this.fileMapPath);
            if (!hasExplicitSafeZones) addFallbackSafeZone();
        }
    }

    private static String resolveFilePath(String assetMapPath) {
        if (assetMapPath == null || assetMapPath.isEmpty()) return DEFAULT_FILE_MAP_PATH;
        if (assetMapPath.startsWith("maps/")) return "assets/" + assetMapPath;
        return assetMapPath;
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
            if (name.equals("floor") || name.equals("wall") ||
                name.equals("dungeon") || name.equals("doors")) {
                layers[layerCount++] = i;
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
                    assetMapPath, fileMapPath, DEFAULT_FILE_MAP_PATH, DEFAULT_ASSET_MAP_PATH,
                    "../" + DEFAULT_FILE_MAP_PATH, "server/" + DEFAULT_FILE_MAP_PATH
                };
                for (String alt : alternates) {
                    if (alt == null || alt.isEmpty()) continue;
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
                    assetMapPath, fileMapPath, DEFAULT_ASSET_MAP_PATH, DEFAULT_FILE_MAP_PATH
                };
                for (String cp : classpathCandidates) {
                    if (cp == null || cp.isEmpty()) continue;
                    InputStream in = LevelManager.class.getClassLoader().getResourceAsStream(cp);
                    if (in != null) {
                        try {
                            System.out.println("Loading server map from classpath resource: " + cp);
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
                System.out.println("  -> '" + ((Element) allGroups.item(g)).getAttribute("name") + "'");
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

                    // Read pairing_id from XML properties
                    int pairingId = 0;
                    NodeList props = obj.getElementsByTagName("property");
                    String name = obj.getAttribute("name");
                    if (name == null || name.isEmpty()) name = obj.getAttribute("class");
                    for (int p = 0; p < props.getLength(); p++) {
                        Element prop = (Element) props.item(p);
                        String propName = prop.getAttribute("name");
                        if ("pairing_id".equalsIgnoreCase(propName)) {
                            try { pairingId = Integer.parseInt(prop.getAttribute("value")); } catch (NumberFormatException ignored) {}
                        }
                        if ((name == null || name.isEmpty()) &&
                            ("type".equalsIgnoreCase(propName) || "class".equalsIgnoreCase(propName))) {
                            name = prop.getAttribute("value");
                        }
                    }

                    float wx = x / 32f;
                    float ww = w / 32f;
                    float wh = h / 32f;
                    float wy = (mapHeightPx - y - h) / 32f;

                    if (groupName.equals("Walls")) {
                        createWall(wx, wy, ww, wh);
                        objCount++;
                    } else if (groupName.equals("SanityZones")) {
                        sanitySafeZones.add(new Rectangle(wx, wy, ww, wh));
                        hasExplicitSafeZones = true;
                        objCount++;
                    } else if (groupName.equals("Spawns")) {
                        if (name == null || name.isEmpty()) {
                            System.out.println("  [SKIP] id=" + obj.getAttribute("id") + " at (" + x + "," + y + ") has no name");
                            continue;
                        }
                        float centerX = wx + ww / 2f;
                        float centerY = wy + wh / 2f;
                        System.out.println("  [SPAWN] '" + name + "' raw=(" + x + "," + y + ") -> world center=(" + centerX + "," + centerY + ") pairingId=" + pairingId);
                        handleSpawnWithPairing(name, wx, wy, ww, wh, null, pairingId);
                        objCount++;
                    }
                }
                if (groupName.equals("Walls") || groupName.equals("Spawns") || groupName.equals("SanityZones")) {
                    System.out.println("Processed " + objCount + " objects in group '" + groupName + "'");
                }
            }

            matchPlateDoors();

            System.out.println("=== Server map loaded ===");
            System.out.println("  Player spawn:    (" + playerSpawnX + ", " + playerSpawnY + ")");
            System.out.println("  Generators:      " + generators.size());
            System.out.println("  Doors:           " + doors.size());
            System.out.println("  Plate doors:     " + plateDoors.size());
            System.out.println("  Pressure plates: " + pressurePlates.size());
            System.out.println("  Enemies:         " + enemies.size());
            System.out.println("  Lab enemies:     " + totalLabEnemies);
            System.out.println("  Items:           " + items.size());
            System.out.println("  Sound plates:    " + soundPlates.size());
            System.out.println("  Levers:          " + levers.size());
            System.out.println("  Exit zone:       " + (exitZone != null ? "YES" : "NO"));

        } catch (Exception e) {
            System.err.println("Failed to load map (server): " + e.getMessage());
            e.printStackTrace();
            throw new IllegalStateException("Failed to load server map: " + path, e);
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

            // Read pairing_id from LibGDX map properties
            int pairingId = 0;
            Object pid = obj.getProperties().get("pairing_id");
            if (pid instanceof Integer) pairingId = (Integer) pid;
            else if (pid instanceof String) { try { pairingId = Integer.parseInt((String) pid); } catch (NumberFormatException ignored) {} }

            float x      = r.x      / 32f;
            float y      = r.y      / 32f;
            float width  = r.width  / 32f;
            float height = r.height / 32f;

            handleSpawnWithPairing(type, x, y, width, height, obj, pairingId);
            spawnCount++;
        }

        System.out.println("Loaded " + spawnCount + " spawn points");
        System.out.println("  Generators:      " + generators.size());
        System.out.println("  Doors:           " + doors.size());
        System.out.println("  Pressure plates: " + pressurePlates.size());
        System.out.println("  Lab enemies:     " + totalLabEnemies);
        System.out.println("  Sound plates:    " + soundPlates.size());
        System.out.println("  Levers:          " + levers.size());
    }

    // -------------------------------------------------------------------------
    // Unified spawn handler — replaces old handleSpawn(), carries pairingId
    // -------------------------------------------------------------------------

    private void handleSpawnWithPairing(String type, float x, float y, float width, float height,
                                        RectangleMapObject obj, int pairingId) {
        type = type.toLowerCase().trim();
        float centerX = x + width  / 2f;
        float centerY = y + height / 2f;

        switch (type) {
            case "player":
            case "playerspawn":
            case "player_spawn":
                playerSpawnX = centerX;
                playerSpawnY = centerY;
                System.out.println("Player spawn set to: " + centerX + ", " + centerY);
                break;

            case "enemy":
            case "enemyspawn":
            case "enemy_spawn":
                spawnEnemy(centerX, centerY);
                break;

            case "lab_enemy":
                spawnLabEnemy(centerX, centerY);
                break;

            case "door":
                doors.add(new Door(world, x, y, width, height));
                break;

            case "locked_door":
            case "exit_door":
                exitDoor = new Door(world, x, y, width, height);
                doors.add(exitDoor);
                break;

            case "generator":
                spawnGenerator(centerX, centerY);
                break;

            case "computer":
            case "terminal":
                // [NEW] Computers on level 3 are generators with a pairing_id
                Generator comp = new Generator(centerX, centerY);
                comp.setPairingId(pairingId);
                generators.add(comp);
                System.out.println("Spawned computer at: " + centerX + ", " + centerY + " pairingId=" + pairingId);
                break;

            case "lever":
            case "switch_lever":
                spawnLever(centerX, centerY);
                break;

            case "keycard":
            case "key":
                spawnItem(Item.Type.KEYCARD, centerX, centerY);
                break;

            case "rock":
            case "stone":
                spawnItem(Item.Type.STONE, centerX, centerY);
                break;

            case "slingshot":
                spawnItem(Item.Type.SLINGSHOT, centerX, centerY);
                break;

            case "antidote":
                spawnItem(Item.Type.ANTIDOTE, centerX, centerY);
                break;

            case "exit":
            case "exitzone":
            case "exit_zone":
            case "main_exit":
                exitZone = new ExitZone(x, y, width, height);
                break;

            case "sound_plate":
            case "soundplate":
            case "sound_plate_a":
            case "sound_plate_b":
                spawnSoundPlate(x, y, width, height);
                break;

            case "antidote_machine":
                spawnAntidoteStation(centerX, centerY);
                break;

            case "pressure_plate":
                pressurePlates.add(new PressurePlate(x, y, width, height, pairingId));
                System.out.println("Spawned pressure plate at: " + centerX + ", " + centerY + " pairingId=" + pairingId);
                break;

            case "plate_door":
                // Store marker — matched to nearest real door after all spawns finish
                plateDoorMarkers.add(new float[]{ centerX, centerY, pairingId });
                System.out.println("Registered plate_door marker at: " + centerX + ", " + centerY + " pairingId=" + pairingId);
                break;

            case "safezone":
            case "safe_zone":
            case "sanity_safe":
                sanitySafeZones.add(new Rectangle(x, y, width, height));
                hasExplicitSafeZones = true;
                break;

            default:
                System.out.println("Unknown spawn type: '" + type + "' at " + centerX + ", " + centerY);
                break;
        }
    }

    // Legacy wrapper so any existing callers compile without changes
    private void handleSpawn(String type, float x, float y, float width, float height, RectangleMapObject obj) {
        handleSpawnWithPairing(type, x, y, width, height, obj, 0);
    }

    // -------------------------------------------------------------------------
    // Match plate_door markers to nearest real Door after all spawns are loaded
    // -------------------------------------------------------------------------

    private void matchPlateDoors() {
        for (float[] marker : plateDoorMarkers) {
            float mx = marker[0], my = marker[1];
            int pairingId = (int) marker[2];
            Door closest = null;
            float bestDist = 2f; // world-unit tolerance
            for (Door d : doors) {
                float dist = Vector2.dst(d.getCenter().x, d.getCenter().y, mx, my);
                if (dist < bestDist) { bestDist = dist; closest = d; }
            }
            if (closest != null) {
                closest.setPairingId(pairingId);
                if (!plateDoors.contains(closest)) plateDoors.add(closest);
                System.out.println("plate_door matched: pairingId=" + pairingId + " door at " + closest.getCenter());
            } else {
                System.err.println("plate_door marker at (" + mx + "," + my + ") matched no door within 2 units!");
            }
        }
        plateDoorMarkers.clear();
    }

    // -------------------------------------------------------------------------
    // Wall loading
    // -------------------------------------------------------------------------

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
    // Spawn helpers
    // -------------------------------------------------------------------------

    public void spawnItem(Item.Type type, float x, float y) {
        items.add(new Item(type, x, y));
    }

    public void spawnDoor(float x, float y) {
        doors.add(new Door(world, x, y));
    }

    public void spawnEnemy(float x, float y) {
        enemies.add(new Enemy(world, x, y));
    }

    public void spawnLabEnemy(float x, float y) {
        enemies.add(new LabEnemy(world, x, y));
        totalLabEnemies++;
    }

    public void spawnGenerator(float x, float y) {
        generators.add(new Generator(x, y));
    }

    public void spawnLever(float x, float y) {
        levers.add(new Lever(x, y));
    }

    public void spawnSoundPlate(float x, float y, float width, float height) {
        soundPlates.add(new SoundPlate(x, y, width, height));
    }

    public void spawnAntidoteStation(float x, float y) {
        antidoteStations.add(new AntidoteStation(x, y));
    }

    // -------------------------------------------------------------------------
    // Getters
    // -------------------------------------------------------------------------

    public ArrayList<Item>          getItems()                  { return items; }
    public ArrayList<Door>          getDoors()                  { return doors; }
    public ArrayList<Enemy>         getEnemies()                { return enemies; }
    public ArrayList<Generator>     getGenerators()             { return generators; }
    public ArrayList<Lever>         getLevers()                 { return levers; }
    public ArrayList<SoundPlate>    getSoundPlates()            { return soundPlates; }
    public ArrayList<AntidoteStation> getAntidoteStations() { return antidoteStations; }
    public ArrayList<PressurePlate> getPressurePlates()         { return pressurePlates; }
    public ArrayList<Door>          getPlateDoors()             { return plateDoors; }
    public ExitZone                 getExitZone()               { return exitZone; }
    public Door                     getExitDoor()               { return exitDoor; }
    public boolean                  isExitUnlocked()            { return exitUnlocked; }
    public boolean                  isLightingEnabled()         { return lightingEnabled; }
    public void                     setLightingEnabled(boolean e) { lightingEnabled = e; }
    public int                      getTotalLabEnemies()        { return totalLabEnemies; }

    public float   getPlayerSpawnX()        { return playerSpawnX; }
    public float   getPlayerSpawnY()        { return playerSpawnY; }
    public Vector2 getPlayerSpawnPosition() { return new Vector2(playerSpawnX, playerSpawnY); }

    public boolean isInSafeZone(float x, float y) {
        for (Rectangle r : sanitySafeZones) {
            if (r.contains(x, y)) return true;
        }
        return false;
    }

    // -------------------------------------------------------------------------
    // Objective completion
    // [NEW] Level 3 wins by killing all LabEnemies, not by repairing generators
    // -------------------------------------------------------------------------

    public void checkGeneratorCompletion() {
        checkObjectiveCompletion();
    }

    public void checkObjectiveCompletion() {
        if (areAllObjectivesCompleted() && !exitUnlocked) {
            setExitUnlocked(true);
            System.out.println("All objectives completed! Exit is now unlocked!");
        }
    }

    public boolean areAllGeneratorsRepaired() {
        if (generators.isEmpty()) return true;
        for (Generator g : generators) {
            if (!g.isRepaired()) return false;
        }
        return true;
    }

    public boolean areAllSoundPlatesActivated() {
        if (soundPlates.isEmpty()) return true;
        for (SoundPlate plate : soundPlates) {
            if (!plate.isActivated()) return false;
        }
        return true;
    }

    public boolean areAllLeversActivated() {
        if (levers.isEmpty()) return true;
        for (Lever lever : levers) {
            if (!lever.isActivated()) return false;
        }
        return true;
    }

    // [NEW] Count dead LabEnemies among all enemies
    public boolean areAllLabEnemiesKilled() {
        if (totalLabEnemies == 0) return false; // no lab enemies = not a lab level
        for (Enemy e : enemies) {
            if (e instanceof LabEnemy) {
                LabEnemy lab = (LabEnemy) e;
                if (!lab.isDead()) return false;
            }
        }
        return true;
    }

    /**
     * Level 3: exit unlocks when all LabEnemies are killed.
     * Other levels: exit unlocks when generators + sound plates + levers are all done.
     */
    public boolean areAllObjectivesCompleted() {
        if (totalLabEnemies > 0) {
            // Level 3 — killing all lab enemies is the win condition
            return areAllLabEnemiesKilled();
        }
        return areAllGeneratorsRepaired() && areAllSoundPlatesActivated() && areAllLeversActivated();
    }

    public boolean registerSoundPlatePulse(float x, float y, float radius) {
        boolean activatedAny = false;
        for (SoundPlate plate : soundPlates) {
            if (plate.tryActivate(x, y, radius)) activatedAny = true;
        }
        if (activatedAny) checkObjectiveCompletion();
        return activatedAny;
    }

    public void repairAllGenerators() {
        for (Generator generator : generators) {
            generator.setRepaired(true);
            generator.setRepairProgress(0f);
        }
        checkObjectiveCompletion();
    }

    public void activateAllLevers() {
        for (Lever lever : levers) {
            lever.setActivated(true);
            lever.setProgress(0f);
        }
        checkObjectiveCompletion();
    }

    public void activateAllSoundPlates() {
        for (SoundPlate plate : soundPlates) {
            plate.setActivated(true);
        }
        checkObjectiveCompletion();
    }

    public void setExitUnlocked(boolean unlocked) {
        exitUnlocked = unlocked;
        if (unlocked && exitDoor != null && !exitDoor.isOpen()) {
            exitDoor.open();
        }
    }

    // -------------------------------------------------------------------------
    // Physics
    // -------------------------------------------------------------------------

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

        for (Enemy enemy : enemies) enemy.dispose();
        enemies.clear();

        if (rayHandler  != null) rayHandler.dispose();
        if (mapRenderer != null) mapRenderer.dispose();
        if (map         != null) map.dispose();
        if (world       != null) world.dispose();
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
}
