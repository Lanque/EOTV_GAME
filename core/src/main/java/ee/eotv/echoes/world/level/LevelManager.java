package ee.eotv.echoes.world.level;

import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.maps.MapLayer;
import com.badlogic.gdx.maps.objects.RectangleMapObject;
import com.badlogic.gdx.maps.tiled.renderers.OrthogonalTiledMapRenderer;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.maps.tiled.TiledMap;
import com.badlogic.gdx.maps.tiled.TiledMapTileLayer;
import com.badlogic.gdx.maps.tiled.TmxMapLoader;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.physics.box2d.*;
import com.badlogic.gdx.utils.Array;
import box2dLight.PointLight;
import box2dLight.RayHandler;
import ee.eotv.echoes.entities.*;
import ee.eotv.echoes.config.GameConfig;
import ee.eotv.echoes.world.path.GridPathfinder;
import ee.eotv.echoes.util.GameLog;
import ee.eotv.echoes.world.io.LevelPersistenceApplier;
import ee.eotv.echoes.world.io.LevelSpawnLoader;
import ee.eotv.echoes.world.io.ServerMapLoader;
import ee.eotv.echoes.world.physics.WorldContactListener;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.Map;

public class LevelManager {
    private static final String LOG_SOURCE = "LevelManager";
    private static final float FIXED_STEP = 1f / 60f;
    private static final float MAX_FRAME_DELTA = 0.25f;
    private static final String DEFAULT_ASSET_MAP_PATH =
        GameLevelRegistry.getAssetPath(GameLevelRegistry.getFirstLevelIndex());
    private static final String DEFAULT_FILE_MAP_PATH =
        GameLevelRegistry.getFilePath(GameLevelRegistry.getFirstLevelIndex());
    private static final float GENERATOR_COMFORT_RADIUS = 4.75f;
    private static final int GENERATOR_LIGHT_RAYS = 48;
    private static final Color GENERATOR_LIGHT_COLOR = new Color(0.78f, 0.96f, 0.72f, 0.82f);
    private static final int THROWN_STONE_LIGHT_RAYS = 32;
    private static final float THROWN_STONE_LIGHT_RADIUS = 2.35f;
    private static final float THROWN_STONE_LIGHT_INTERVAL = 1.15f;
    private static final float THROWN_STONE_LIGHT_FLASH_DURATION = 0.18f;
    private static final Color THROWN_STONE_LIGHT_COLOR = new Color(0.92f, 0.97f, 1f, 0.78f);

    private static final int SLINGSHOT_LIGHT_RAYS = 40;
    private static final float SLINGSHOT_LIGHT_RADIUS = 3.5f;
    private static final Color SLINGSHOT_LIGHT_COLOR = new Color(0.95f, 0.85f, 0.35f, 0.65f);
    
    private static final int DECORATIVE_SLINGSHOT_GID = 10973;
    private static final int DECORATIVE_ANTIDOTE_GID = 10978;

    private World world;
    private RayHandler rayHandler;
    private WorldContactListener contactListener;
    private final LevelEchoSystem echoSystem = new LevelEchoSystem();
    private final LevelPersistenceApplier persistenceApplier = new LevelPersistenceApplier();
    private final GridPathfinder gridPathfinder = new GridPathfinder();
    private ArrayList<PointLight> activeEchoes = new ArrayList<>();
    private ArrayList<Float> activeEchoTimers = new ArrayList<>();
    private ArrayList<Float> activeEchoBaseAlphas = new ArrayList<>();
    private static final float FOOTSTEP_ECHO_HOLD_TIME = 0.10f;
    private static final float FOOTSTEP_ECHO_FADE_TIME = 0.55f;
    private ArrayList<PointLight> stoneEchoes = new ArrayList<>();
    private ArrayList<Float>      stoneEchoTimers = new ArrayList<>();
    private ArrayList<Float>      stoneEchoBaseAlphas = new ArrayList<>();
    private static final float    STONE_ECHO_HOLD_TIME = 0.80f;  // seconds at full brightness
    private static final float    STONE_ECHO_FADE_TIME = 0.45f;  // seconds to fade out after hold

    private boolean lightingEnabled = true;

    private ArrayList<Item> items = new ArrayList<>();
    private ArrayList<Door> doors = new ArrayList<>();
    private ArrayList<Enemy> enemies = new ArrayList<>();
    private ArrayList<Generator> generators = new ArrayList<>();
    private ArrayList<Lever> levers = new ArrayList<>();
    private ArrayList<SoundPlate> soundPlates = new ArrayList<>();
    private ArrayList<AntidoteStation> antidoteStations = new ArrayList<>();
    private ArrayList<PressurePlate> pressurePlates = new ArrayList<>();
    private ArrayList<Door> plateDoors = new ArrayList<>();
    private ArrayList<float[]> plateDoorMarkers = new ArrayList<>();
    private ArrayList<Rectangle> sanitySafeZones = new ArrayList<>();
    private final Map<Generator, PointLight> repairedGeneratorLights = new IdentityHashMap<>();
    private final Map<Item, PointLight> itemGlowLights = new IdentityHashMap<>();
    private final ArrayList<Vector2> ventilationSources = new ArrayList<>();
    private final ArrayList<Vector2> waterDropSources = new ArrayList<>();
    private final ArrayList<Vector2> waterPipeSources = new ArrayList<>();
    private final ArrayList<Vector2> ambientScareSources = new ArrayList<>();
    private final ArrayList<Rectangle> navigationWalls = new ArrayList<>();
    private final Array<Rectangle> navigationObstacles = new Array<>();
    private Rectangle navigationBounds = null;
    private boolean hasExplicitSafeZones = false;
    private OrthogonalTiledMapRenderer mapRenderer;
    private int totalLabEnemies = 0;

    private ExitZone exitZone;
    private Door exitDoor;
    private boolean exitUnlocked = false;

    private float playerSpawnX = 5f;
    private float playerSpawnY = 5f;
    private final String assetMapPath;
    private final String fileMapPath;
    private final int levelIndex;

    private TiledMap map;
    private float physicsAccumulator = 0f;
    private float thrownStoneLightTimer = 0f;

    public LevelManager() {
        this(DEFAULT_ASSET_MAP_PATH, DEFAULT_FILE_MAP_PATH, true);
    }

    public World getWorld() {
        return world;
    }

    public RayHandler getRayHandler() {
        return rayHandler;
    }

    public WorldContactListener getContactListener() {
        return contactListener;
    }

    public void renderMap(OrthographicCamera camera) {
        if (mapRenderer == null || map == null) {
            GameLog.warn(LOG_SOURCE, "Skipping map render because renderer or map is missing.");
            return;
        }

        mapRenderer.setView(camera);

        int[] layers = new int[4];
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
        this.levelIndex = GameLevelRegistry.findLevelIndexByAssetPath(assetMapPath);
        initializeAtmosphereSources();

        lightingEnabled = enableLighting;

        if (enableLighting) {
            // CLIENT: load with full graphics via libGDX (handles Y-flip automatically)
            try {
                map = new TmxMapLoader().load(this.assetMapPath);
            } catch (Exception e) {
                GameLog.error(LOG_SOURCE, "Failed to load map " + this.assetMapPath, e);
                throw new IllegalStateException("Failed to load map: " + this.assetMapPath, e);
            }

            mapRenderer = new OrthogonalTiledMapRenderer(map, 1 / 32f);
            GameLog.debug(LOG_SOURCE, "Created tiled map renderer with unit scale 1/32.");

            rayHandler = new RayHandler(world);
            RayHandler.useDiffuseLight(true);
            RayHandler.setGammaCorrection(true);
            // Keep unlit areas fully black for consistent gameplay visibility across displays.
            rayHandler.setAmbientLight(0f, 0f, 0f, 0f);
            rayHandler.setShadows(true);

            loadWalls();
            loadSpawns();
            replaceDecorativePickupTiles();
            loadSanityZonesClient();
            if (!hasExplicitSafeZones) addFallbackSafeZone();
        } else {
            // Server uses lightweight TMX parsing without graphical resources.
            loadServerMap(this.fileMapPath);
            if (!hasExplicitSafeZones) addFallbackSafeZone();
        }
    }

    private static String resolveFilePath(String assetMapPath) {
        if (assetMapPath == null || assetMapPath.isEmpty()) {
            return DEFAULT_FILE_MAP_PATH;
        }
        if (assetMapPath.startsWith("maps/")) {
            return "assets/" + assetMapPath;
        }
        return assetMapPath;
    }

    private void loadServerMap(String path) {
        new ServerMapLoader(assetMapPath, fileMapPath).load(path, this);
        matchPlateDoors();
    }

    private void loadSpawns() {
        new LevelSpawnLoader().load(map, this);
        matchPlateDoors();
    }

    private void replaceDecorativePickupTiles() {
        if (map == null) {
            return;
        }
        for (MapLayer rawLayer : map.getLayers()) {
            if (!(rawLayer instanceof TiledMapTileLayer)) {
                continue;
            }
            replaceDecorativePickupTiles((TiledMapTileLayer) rawLayer);
        }
    }

    private void replaceDecorativePickupTiles(TiledMapTileLayer layer) {
        for (int y = 0; y < layer.getHeight(); y++) {
            for (int x = 0; x < layer.getWidth(); x++) {
                TiledMapTileLayer.Cell targetCell = layer.getCell(x, y);
                if (targetCell == null || targetCell.getTile() == null) {
                    continue;
                }
                int tileId = targetCell.getTile().getId();
                if (tileId != DECORATIVE_SLINGSHOT_GID && tileId != DECORATIVE_ANTIDOTE_GID) {
                    continue;
                }
                TiledMapTileLayer.Cell replacementCell = findNeighborCellCopy(layer, x, y);
                layer.setCell(x, y, replacementCell);
            }
        }
    }

    private void replaceDecorativeTileAt(float worldX, float worldY) {
        int tileX = (int) Math.floor(worldX);
        int tileY = (int) Math.floor(worldY);
        for (MapLayer rawLayer : map.getLayers()) {
            if (!(rawLayer instanceof TiledMapTileLayer)) {
                continue;
            }
            TiledMapTileLayer layer = (TiledMapTileLayer) rawLayer;
            TiledMapTileLayer.Cell targetCell = layer.getCell(tileX, tileY);
            if (targetCell == null) {
                continue;
            }
            TiledMapTileLayer.Cell replacementCell = findNeighborCellCopy(layer, tileX, tileY);
            layer.setCell(tileX, tileY, replacementCell);
        }
    }

    private TiledMapTileLayer.Cell findNeighborCellCopy(TiledMapTileLayer layer, int tileX, int tileY) {
        int[][] offsets = new int[][]{
            {-1, 0},
            {1, 0},
            {0, -1},
            {0, 1}
        };
        for (int[] offset : offsets) {
            TiledMapTileLayer.Cell sourceCell = layer.getCell(tileX + offset[0], tileY + offset[1]);
            if (sourceCell == null) {
                continue;
            }
            TiledMapTileLayer.Cell copy = new TiledMapTileLayer.Cell();
            copy.setTile(sourceCell.getTile());
            copy.setFlipHorizontally(sourceCell.getFlipHorizontally());
            copy.setFlipVertically(sourceCell.getFlipVertically());
            copy.setRotation(sourceCell.getRotation());
            return copy;
        }
        return null;
    }

    private void loadWalls() {
        MapLayer layer = map.getLayers().get("Walls");
        if (layer == null) {
            GameLog.warn(LOG_SOURCE, "'Walls' layer not found in map.");
            return;
        }

        int wallCount = 0;
        for (RectangleMapObject obj : layer.getObjects().getByType(RectangleMapObject.class)) {
            Rectangle r = obj.getRectangle();
            createWall(r.x / 32f, r.y / 32f, r.width / 32f, r.height / 32f);
            wallCount++;
        }
        GameLog.debug(LOG_SOURCE, "Loaded " + wallCount + " walls.");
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

    public void addSafeZone(float x, float y, float width, float height) {
        sanitySafeZones.add(new Rectangle(x, y, width, height));
        hasExplicitSafeZones = true;
    }

    public void addDoor(Door door) {
        doors.add(door);
        registerNavigationBounds(door.getPosition().x, door.getPosition().y, door.getWidth(), door.getHeight());
    }

    void addPlateDoorMarker(float x, float y, int pairingId) {
        plateDoorMarkers.add(new float[]{x, y, pairingId});
    }

    public void setExitZone(ExitZone exitZone) {
        this.exitZone = exitZone;
    }

    public void setExitDoor(Door exitDoor) {
        this.exitDoor = exitDoor;
    }

    public void setPlayerSpawn(float playerSpawnX, float playerSpawnY) {
        this.playerSpawnX = playerSpawnX;
        this.playerSpawnY = playerSpawnY;
    }

    public boolean isInSafeZone(float x, float y) {
        for (Rectangle r : sanitySafeZones) {
            if (r.contains(x, y)) return true;
        }
        return isWithinGeneratorComfortZone(x, y);
    }

    public Item spawnItem(Item.Type type, float x, float y) {
        return spawnItem(type, x, y, false);
    }

    public Item spawnItem(Item.Type type, float x, float y, boolean glowsInDarkness) {
        Item item = new Item(type, x, y, glowsInDarkness);
        items.add(item);
        return item;
    }

    public void spawnDoor(float x, float y) {
        addDoor(new Door(world, x, y));
    }

    public void spawnEnemy(float x, float y) {
        Enemy enemy = new Enemy(world, x, y);
        enemy.setNavigationSource(createNavigationSource());
        enemies.add(enemy);
    }

    public void spawnLabEnemy(float x, float y) {
        Enemy enemy = new LabEnemy(world, x, y);
        enemy.setNavigationSource(createNavigationSource());
        enemies.add(enemy);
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

    public void spawnPressurePlate(float x, float y, float width, float height, int pairingId) {
        pressurePlates.add(new PressurePlate(x, y, width, height, pairingId));
    }

    void matchPlateDoors() {
        for (float[] marker : plateDoorMarkers) {
            float markerX = marker[0];
            float markerY = marker[1];
            int pairingId = (int) marker[2];
            Door closest = null;
            float bestDistance = 2f;
            for (Door door : doors) {
                float distance = Vector2.dst(door.getCenter().x, door.getCenter().y, markerX, markerY);
                if (distance < bestDistance) {
                    bestDistance = distance;
                    closest = door;
                }
            }
            if (closest != null) {
                closest.setPairingId(pairingId);
                if (!plateDoors.contains(closest)) {
                    plateDoors.add(closest);
                }
            }
        }
        plateDoorMarkers.clear();
    }

    public void alertEnemies(float x, float y, float radius) {
        alertEnemies(x, y, radius, 0f);
    }

    public void alertEnemies(float x, float y, float radius, float aggroDuration) {
        alertEnemies(x, y, radius, aggroDuration, false);
    }

    public void alertEnemies(float x, float y, float radius, float aggroDuration, boolean overrideChase) {
        if (radius <= 0f) {
            return;
        }

        float radiusSquared = radius * radius;
        for (Enemy enemy : enemies) {
            if (enemy == null || !enemy.isActive()) {
                continue;
            }
            if (enemy.getPosition().dst2(x, y) > radiusSquared) {
                continue;
            }
            if (overrideChase) {
                enemy.redirectToSound(x, y, aggroDuration);
            } else {
                enemy.investigate(x, y);
                if (aggroDuration > 0f) {
                    enemy.triggerAggro(aggroDuration);
                }
            }
        }
    }

    public void alertEnemiesSilently(float x, float y, float radius, float aggroDuration, Enemy sourceEnemy) {
        if (radius <= 0f) {
            return;
        }

        float radiusSquared = radius * radius;
        for (Enemy enemy : enemies) {
            if (enemy == null || !enemy.isActive() || enemy == sourceEnemy) {
                continue;
            }
            if (enemy.getPosition().dst2(x, y) > radiusSquared) {
                continue;
            }
            enemy.receivePropagatedAlert(x, y, aggroDuration);
        }
    }

    public void applyPersistenceState(boolean[] itemActiveStates,
                                      boolean[] doorOpenStates,
                                      boolean[] generatorRepairedStates,
                                      float[] generatorProgressStates,
                                      boolean[] leverActivatedStates,
                                      float[] leverProgressStates,
                                      boolean[] soundPlateActivatedStates,
                                      boolean[] enemyActiveStates,
                                      boolean[] pressurePlatePressedStates,
                                      boolean[] pressurePlateLockedStates,
                                      boolean[] antidoteStationUsedStates,
                                      float[] antidoteStationProgressStates,
                                      boolean exitUnlockedState) {
        persistenceApplier.apply(
            this,
            itemActiveStates,
            doorOpenStates,
            generatorRepairedStates,
            generatorProgressStates,
            leverActivatedStates,
            leverProgressStates,
            soundPlateActivatedStates,
            enemyActiveStates,
            pressurePlatePressedStates,
            pressurePlateLockedStates,
            antidoteStationUsedStates,
            antidoteStationProgressStates,
            exitUnlockedState
        );
    }

    public ArrayList<Item>      getItems()          { return items; }
    public ArrayList<Door>      getDoors()           { return doors; }
    public ArrayList<Enemy>     getEnemies()         { return enemies; }
    public ArrayList<Generator> getGenerators()      { return generators; }
    public ArrayList<Generator> getInteractiveRepairTargets() {
        return new ArrayList<>(generators);
    }
    public ArrayList<Generator> getRepairTargets() {
        ArrayList<Generator> repairTargets = new ArrayList<>();
        boolean computerObjectiveLevel = GameLevelRegistry.isComputerObjectiveLevel(levelIndex);
        for (Generator generator : generators) {
            if (!computerObjectiveLevel || !generator.isPaired()) {
                repairTargets.add(generator);
            }
        }
        return repairTargets;
    }
    public ArrayList<Lever>     getLevers()          { return levers; }
    public ArrayList<SoundPlate> getSoundPlates()    { return soundPlates; }
    public ArrayList<AntidoteStation> getAntidoteStations() { return antidoteStations; }
    public ArrayList<PressurePlate> getPressurePlates() { return pressurePlates; }
    public ArrayList<Door> getPlateDoors() { return plateDoors; }
    public int getLevelIndex() { return levelIndex; }
    public ArrayList<Vector2> getVentilationSources() { return ventilationSources; }
    public ArrayList<Vector2> getWaterDropSources() { return waterDropSources; }
    public ArrayList<Vector2> getWaterPipeSources() { return waterPipeSources; }
    public ArrayList<Vector2> getAmbientScareSources() { return ambientScareSources; }
    public ExitZone             getExitZone()        { return exitZone; }
    public Door                 getExitDoor()        { return exitDoor; }
    public boolean              isExitUnlocked()     { return exitUnlocked; }
    public boolean              isLightingEnabled()  { return lightingEnabled; }
    public void                 setLightingEnabled(boolean e) { lightingEnabled = e; }
    public int                  getTotalLabEnemies() { return totalLabEnemies; }

    public float   getPlayerSpawnX()        { return playerSpawnX; }
    public float   getPlayerSpawnY()        { return playerSpawnY; }
    public Vector2 getPlayerSpawnPosition() { return new Vector2(playerSpawnX, playerSpawnY); }

    public void checkGeneratorCompletion() {
        checkObjectiveCompletion();
    }

    public void checkObjectiveCompletion() {
        if (areAllObjectivesCompleted() && !exitUnlocked) {
            setExitUnlocked(true);
            GameLog.info(LOG_SOURCE, "All objectives completed. Exit unlocked.");
        }
    }

    public void createWall(float x, float y, float w, float h) {
        navigationWalls.add(new Rectangle(x, y, w, h));
        registerNavigationBounds(x, y, w, h);
        BodyDef bdef = new BodyDef();
        bdef.type = BodyDef.BodyType.StaticBody;
        bdef.position.set(x + w / 2f, y + h / 2f);
        Body body = world.createBody(bdef);
        PolygonShape shape = new PolygonShape();
        shape.setAsBox(w / 2f, h / 2f);
        body.createFixture(shape, 0);
        shape.dispose();
    }

    public Array<Vector2> findPath(Vector2 start, Vector2 target, float clearance) {
        rebuildNavigationObstacles();
        return gridPathfinder.findPath(start, target, navigationObstacles, navigationBounds, clearance);
    }

    public boolean isNavigationLineClear(Vector2 from, Vector2 to, float clearance) {
        rebuildNavigationObstacles();
        return gridPathfinder.isSegmentClear(from, to, navigationObstacles, clearance);
    }

    private void registerNavigationBounds(float x, float y, float width, float height) {
        if (navigationBounds == null) {
            navigationBounds = new Rectangle(x, y, width, height);
            return;
        }
        float minX = Math.min(navigationBounds.x, x);
        float minY = Math.min(navigationBounds.y, y);
        float maxX = Math.max(navigationBounds.x + navigationBounds.width, x + width);
        float maxY = Math.max(navigationBounds.y + navigationBounds.height, y + height);
        navigationBounds.set(minX, minY, maxX - minX, maxY - minY);
    }

    private void rebuildNavigationObstacles() {
        navigationObstacles.clear();
        for (Rectangle wall : navigationWalls) {
            navigationObstacles.add(wall);
        }
        for (Door door : doors) {
            if (!door.isOpen()) {
                navigationObstacles.add(new Rectangle(
                    door.getPosition().x,
                    door.getPosition().y,
                    door.getWidth(),
                    door.getHeight()
                ));
            }
        }
    }

    private Enemy.NavigationSource createNavigationSource() {
        return new Enemy.NavigationSource() {
            @Override
            public Array<Vector2> findPath(Vector2 start, Vector2 target, float clearance) {
                return LevelManager.this.findPath(start, target, clearance);
            }

            @Override
            public boolean isLineClear(Vector2 from, Vector2 to, float clearance) {
                return LevelManager.this.isNavigationLineClear(from, to, clearance);
            }
        };
    }

    public void update(float delta) {
        float frameDelta = Math.min(delta, MAX_FRAME_DELTA);
        physicsAccumulator += frameDelta;
        while (physicsAccumulator >= FIXED_STEP) {
            world.step(FIXED_STEP, 6, 2);
            physicsAccumulator -= FIXED_STEP;
        }
        updateGeneratorComfortLights();
        updateItemGlowLights(delta);
        if (rayHandler != null) {
            echoSystem.update(delta, activeEchoes, activeEchoTimers, activeEchoBaseAlphas,
                stoneEchoes, stoneEchoTimers, stoneEchoBaseAlphas);
        }
    }

    public void dispose() {
        for (PointLight pointLight : repairedGeneratorLights.values()) {
            if (pointLight != null) {
                pointLight.remove();
            }
        }
        repairedGeneratorLights.clear();
        clearItemGlowLights();
        echoSystem.dispose(activeEchoes, activeEchoTimers, activeEchoBaseAlphas,
            stoneEchoes, stoneEchoTimers, stoneEchoBaseAlphas, enemies);

        if (rayHandler != null) rayHandler.dispose();
        if (mapRenderer != null) mapRenderer.dispose();
        if (map != null) map.dispose();
        if (world != null) world.dispose();
    }

    // Called for footstep echoes and appears briefly with no trail.
    public void addEcho(float x, float y, float radius, Color color) {
        echoSystem.addFootstepEcho(rayHandler, lightingEnabled, x, y, radius, color,
            activeEchoes, activeEchoTimers, activeEchoBaseAlphas);
    }

    public void addStoneEcho(float x, float y, float radius, Color color) {
        echoSystem.addStoneEcho(rayHandler, lightingEnabled, x, y, radius, color,
            stoneEchoes, stoneEchoTimers, stoneEchoBaseAlphas);
    }

    public void updateClient(float delta) {
        update(delta);
    }

    public boolean areAllGeneratorsRepaired() {
        ArrayList<Generator> repairTargets = getRepairTargets();
        if (repairTargets.isEmpty()) return true;
        for (Generator g : repairTargets) {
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

    public int getRepairedGeneratorCount() {
        int count = 0;
        for (Generator generator : getRepairTargets()) {
            if (generator.isRepaired()) {
                count++;
            }
        }
        return count;
    }

    public int getActivatedLeverCount() {
        int count = 0;
        for (Lever lever : levers) {
            if (lever.isActivated()) {
                count++;
            }
        }
        return count;
    }

    public int getActivatedSoundPlateCount() {
        int count = 0;
        for (SoundPlate plate : soundPlates) {
            if (plate.isActivated()) {
                count++;
            }
        }
        return count;
    }

    public int getLockedPressurePlateCount() {
        int count = 0;
        for (PressurePlate plate : pressurePlates) {
            if (plate.isLockedOpen()) {
                count++;
            }
        }
        return count;
    }

    public int getKilledLabEnemyCount() {
        int count = 0;
        for (Enemy enemy : enemies) {
            if (enemy instanceof LabEnemy && ((LabEnemy) enemy).isDead()) {
                count++;
            }
        }
        return count;
    }

    public int getCompletedObjectiveCount() {
        if (totalLabEnemies > 0) {
            return getKilledLabEnemyCount();
        }
        return getRepairedGeneratorCount() + getActivatedLeverCount() + getActivatedSoundPlateCount();
    }

    public int getTotalObjectiveCount() {
        if (totalLabEnemies > 0) {
            return totalLabEnemies;
        }
        return getRepairTargets().size() + levers.size() + soundPlates.size();
    }

    public boolean areAllObjectivesCompleted() {
        if (totalLabEnemies > 0) {
            return areAllLabEnemiesKilled();
        }
        return areAllGeneratorsRepaired() && areAllSoundPlatesActivated() && areAllLeversActivated();
    }

    public boolean areAllLabEnemiesKilled() {
        if (totalLabEnemies <= 0) {
            return false;
        }
        for (Enemy enemy : enemies) {
            if (enemy instanceof LabEnemy && !((LabEnemy) enemy).isDead()) {
                return false;
            }
        }
        return true;
    }

    public boolean registerSoundPlatePulse(float x, float y, float radius) {
        boolean activatedAny = false;
        for (SoundPlate plate : soundPlates) {
            if (plate.tryActivate(x, y, radius)) {
                activatedAny = true;
            }
        }
        if (activatedAny) {
            checkObjectiveCompletion();
        }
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

    public boolean isPlayerUnderThreat(Player player) {
        if (player == null) {
            return false;
        }
        Vector2 playerPosition = player.getPosition();
        final float immediateThreatRadius = 1.6f;
        final float chaseThreatRadius = 8f;
        float immediateThreatRadiusSquared = immediateThreatRadius * immediateThreatRadius;
        float chaseThreatRadiusSquared = chaseThreatRadius * chaseThreatRadius;
        for (Enemy enemy : enemies) {
            if (enemy == null || !enemy.isActive() || enemy.isStunned()) {
                continue;
            }
            float distanceSquared = enemy.getPosition().dst2(playerPosition);
            if (distanceSquared <= immediateThreatRadiusSquared) {
                return true;
            }
            if (!enemy.isChasing() || distanceSquared > chaseThreatRadiusSquared) {
                continue;
            }
            if (enemy.hasLineOfSightTo(playerPosition)) {
                return true;
            }
        }
        return false;
    }

    private boolean isWithinGeneratorComfortZone(float x, float y) {
        float comfortRadiusSquared = GENERATOR_COMFORT_RADIUS * GENERATOR_COMFORT_RADIUS;
        for (Generator generator : generators) {
            if (generator == null || !generator.isRepaired()) {
                continue;
            }
            if (generator.getPosition().dst2(x, y) <= comfortRadiusSquared) {
                return true;
            }
        }
        return false;
    }

    private void updateGeneratorComfortLights() {
        if (rayHandler == null) {
            repairedGeneratorLights.clear();
            return;
        }
        for (Generator generator : generators) {
            if (generator == null) {
                continue;
            }
            PointLight light = repairedGeneratorLights.get(generator);
            if (generator.isRepaired()) {
                if (light == null) {
                    light = new PointLight(
                        rayHandler,
                        GENERATOR_LIGHT_RAYS,
                        GENERATOR_LIGHT_COLOR,
                        GENERATOR_COMFORT_RADIUS,
                        generator.getPosition().x,
                        generator.getPosition().y
                    );
                    light.setSoft(true);
                    light.setXray(false);
                    repairedGeneratorLights.put(generator, light);
                } else {
                    light.setPosition(generator.getPosition().x, generator.getPosition().y);
                    light.setDistance(GENERATOR_COMFORT_RADIUS);
                    light.setColor(GENERATOR_LIGHT_COLOR);
                    light.setActive(true);
                }
            } else if (light != null) {
                light.remove();
                repairedGeneratorLights.remove(generator);
            }
        }
    }

    private void updateItemGlowLights(float delta) {
        thrownStoneLightTimer += delta;
        if (rayHandler == null || !lightingEnabled) {
            clearItemGlowLights();
            return;
        }

        for (Item item : items) {
            if (item == null || !item.isActive()) {
                continue;
            }

            boolean isStone = item.getType() == Item.Type.STONE && item.glowsInDarkness();
            boolean isSlingshot = item.getType() == Item.Type.SLINGSHOT;

            if (!isStone && !isSlingshot) {
                continue;
            }

            PointLight light = itemGlowLights.get(item);
            if (light == null) {
                int rays = isStone ? THROWN_STONE_LIGHT_RAYS : SLINGSHOT_LIGHT_RAYS;
                float radius = isStone ? THROWN_STONE_LIGHT_RADIUS : SLINGSHOT_LIGHT_RADIUS;
                Color color = isStone ? new Color(THROWN_STONE_LIGHT_COLOR) : new Color(SLINGSHOT_LIGHT_COLOR);

                light = new PointLight(
                    rayHandler,
                    rays,
                    color,
                    radius,
                    item.getPosition().x,
                    item.getPosition().y
                );
                light.setContactFilter((short) 0x0001, (short) 0, (short) ~Player.CATEGORY_PLAYER);
                light.setSoft(true);
                light.setXray(false);
                itemGlowLights.put(item, light);
            }

            light.setPosition(item.getPosition().x, item.getPosition().y);

            if (isStone) {
                float phaseOffset = item.getPosition().x * 0.11f + item.getPosition().y * 0.07f;
                float phase = (thrownStoneLightTimer + phaseOffset) % THROWN_STONE_LIGHT_INTERVAL;
                if (phase < THROWN_STONE_LIGHT_FLASH_DURATION) {
                    float pulse = (float) Math.sin((phase / THROWN_STONE_LIGHT_FLASH_DURATION) * Math.PI);
                    light.setDistance(THROWN_STONE_LIGHT_RADIUS * (0.72f + pulse * 0.28f));
                    light.setColor(
                        THROWN_STONE_LIGHT_COLOR.r,
                        THROWN_STONE_LIGHT_COLOR.g,
                        THROWN_STONE_LIGHT_COLOR.b,
                        THROWN_STONE_LIGHT_COLOR.a * pulse
                    );
                    light.setActive(true);
                } else {
                    light.setActive(false);
                }
            } else {
                // Slingshot: subtle golden pulse
                float pulse = 0.85f + 0.15f * (float) Math.sin(thrownStoneLightTimer * 2.5f);
                light.setDistance(SLINGSHOT_LIGHT_RADIUS * pulse);
                light.setColor(
                    SLINGSHOT_LIGHT_COLOR.r,
                    SLINGSHOT_LIGHT_COLOR.g,
                    SLINGSHOT_LIGHT_COLOR.b,
                    SLINGSHOT_LIGHT_COLOR.a * (0.6f + 0.4f * pulse)
                );
                light.setActive(true);
            }
        }

        Iterator<Map.Entry<Item, PointLight>> iterator = itemGlowLights.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<Item, PointLight> entry = iterator.next();
            Item item = entry.getKey();
            if (items.contains(item) && item.isActive()) {
                boolean isStone = item.getType() == Item.Type.STONE && item.glowsInDarkness();
                boolean isSlingshot = item.getType() == Item.Type.SLINGSHOT;
                if (isStone || isSlingshot) continue;
            }
            if (entry.getValue() != null) {
                entry.getValue().remove();
            }
            iterator.remove();
        }
    }

    private void clearItemGlowLights() {
        for (PointLight pointLight : itemGlowLights.values()) {
            if (pointLight != null) {
                pointLight.remove();
            }
        }
        itemGlowLights.clear();
    }

    private void initializeAtmosphereSources() {
        ventilationSources.clear();
        waterDropSources.clear();
        waterPipeSources.clear();
        ambientScareSources.clear();
        switch (levelIndex) {
            case 1:
                ventilationSources.add(new Vector2(16f, 31f));
                ventilationSources.add(new Vector2(48f, 20f));
                ventilationSources.add(new Vector2(82f, 10f));
                waterDropSources.add(new Vector2(22f, 26f));
                waterDropSources.add(new Vector2(57f, 15f));
                waterPipeSources.add(new Vector2(12f, 29f));
                waterPipeSources.add(new Vector2(70f, 11f));
                ambientScareSources.add(new Vector2(9f, 33f));
                ambientScareSources.add(new Vector2(38f, 22f));
                ambientScareSources.add(new Vector2(76f, 8f));
                break;
            case 2:
                ventilationSources.add(new Vector2(14f, 33f));
                ventilationSources.add(new Vector2(52f, 18f));
                ventilationSources.add(new Vector2(86f, 9f));
                waterDropSources.add(new Vector2(18f, 28f));
                waterDropSources.add(new Vector2(63f, 12f));
                waterPipeSources.add(new Vector2(10f, 35f));
                waterPipeSources.add(new Vector2(58f, 19f));
                ambientScareSources.add(new Vector2(20f, 32f));
                ambientScareSources.add(new Vector2(46f, 14f));
                ambientScareSources.add(new Vector2(90f, 7f));
                break;
            case 3:
                ventilationSources.add(new Vector2(12f, 33f));
                ventilationSources.add(new Vector2(46f, 17f));
                ventilationSources.add(new Vector2(84f, 25f));
                waterDropSources.add(new Vector2(16f, 27f));
                waterDropSources.add(new Vector2(51f, 9f));
                waterPipeSources.add(new Vector2(24f, 35f));
                waterPipeSources.add(new Vector2(74f, 24f));
                ambientScareSources.add(new Vector2(14f, 34f));
                ambientScareSources.add(new Vector2(41f, 17f));
                ambientScareSources.add(new Vector2(88f, 28f));
                break;
            default:
                ventilationSources.add(new Vector2(18f, 30f));
                ventilationSources.add(new Vector2(50f, 18f));
                ventilationSources.add(new Vector2(82f, 10f));
                waterDropSources.add(new Vector2(20f, 26f));
                waterPipeSources.add(new Vector2(54f, 18f));
                ambientScareSources.add(new Vector2(80f, 12f));
                break;
        }
    }
}
