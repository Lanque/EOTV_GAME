package ee.eotv.echoes.world.io;

import ee.eotv.echoes.util.GameLog;
import ee.eotv.echoes.world.level.GameLevelRegistry;
import ee.eotv.echoes.world.level.LevelManager;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.File;
import java.io.InputStream;

public final class ServerMapLoader {
    private static final String LOG_SOURCE = "LevelManager";

    private final LevelSpawnLoader spawnLoader = new LevelSpawnLoader();
    private final String assetMapPath;
    private final String fileMapPath;

    public ServerMapLoader(String assetMapPath, String fileMapPath) {
        this.assetMapPath = assetMapPath;
        this.fileMapPath = fileMapPath;
    }

    public void load(String requestedPath, LevelManager levelManager) {
        try {
            spawnLoader.beginLoad();
            File file = resolveMapFile(requestedPath);
            DocumentBuilder builder = DocumentBuilderFactory.newInstance().newDocumentBuilder();
            Document doc = loadDocument(builder, file, requestedPath);
            if (doc == null) {
                return;
            }

            doc.getDocumentElement().normalize();

            Element mapElement = doc.getDocumentElement();
            int mapHeightTiles = Integer.parseInt(mapElement.getAttribute("height"));
            int tileHeight = Integer.parseInt(mapElement.getAttribute("tileheight"));
            float mapHeightPx = mapHeightTiles * tileHeight;

            GameLog.debug(LOG_SOURCE, "Map: " + mapElement.getAttribute("width") + "x" + mapHeightTiles
                + " tiles, tilesize=" + mapElement.getAttribute("tilewidth") + "x" + tileHeight
                + ", totalHeightPx=" + mapHeightPx);

            NodeList allGroups = doc.getElementsByTagName("objectgroup");
            GameLog.debug(LOG_SOURCE, "Found " + allGroups.getLength() + " object group(s).");
            for (int g = 0; g < allGroups.getLength(); g++) {
                Element group = (Element) allGroups.item(g);
                GameLog.debug(LOG_SOURCE, "Object group: " + group.getAttribute("name"));
            }

            for (int g = 0; g < allGroups.getLength(); g++) {
                parseGroup((Element) allGroups.item(g), mapHeightPx, levelManager);
            }

            GameLog.info(LOG_SOURCE, "Server map loaded. Spawn=(" + levelManager.getPlayerSpawnX() + ", " + levelManager.getPlayerSpawnY()
                + "), generators=" + levelManager.getGenerators().size()
                + ", doors=" + levelManager.getDoors().size()
                + ", enemies=" + levelManager.getEnemies().size()
                + ", items=" + levelManager.getItems().size()
                + ", soundPlates=" + levelManager.getSoundPlates().size()
                + ", levers=" + levelManager.getLevers().size()
                + ", exitZone=" + (levelManager.getExitZone() != null));
        } catch (Exception e) {
            GameLog.error(LOG_SOURCE, "Failed to load server map " + requestedPath, e);
            throw new IllegalStateException("Failed to load server map: " + requestedPath, e);
        }
    }

    private File resolveMapFile(String requestedPath) {
        File file = new File(requestedPath);
        if (file.exists()) {
            return file;
        }

        String[] alternates = {
            assetMapPath,
            fileMapPath,
            GameLevelRegistry.getFilePath(GameLevelRegistry.getFirstLevelIndex()),
            GameLevelRegistry.getAssetPath(GameLevelRegistry.getFirstLevelIndex()),
            "../" + GameLevelRegistry.getFilePath(GameLevelRegistry.getFirstLevelIndex()),
            "server/" + GameLevelRegistry.getFilePath(GameLevelRegistry.getFirstLevelIndex())
        };
        for (String alternate : alternates) {
            if (alternate == null || alternate.isEmpty()) {
                continue;
            }
            File candidate = new File(alternate);
            if (candidate.exists()) {
                return candidate;
            }
        }
        return file;
    }

    private Document loadDocument(DocumentBuilder builder, File file, String requestedPath) throws Exception {
        if (file.exists()) {
            GameLog.debug(LOG_SOURCE, "Loading server map from " + file.getAbsolutePath());
            return builder.parse(file);
        }

        String[] classpathCandidates = {
            assetMapPath,
            fileMapPath,
            GameLevelRegistry.getAssetPath(GameLevelRegistry.getFirstLevelIndex()),
            GameLevelRegistry.getFilePath(GameLevelRegistry.getFirstLevelIndex())
        };
        for (String classpathCandidate : classpathCandidates) {
            if (classpathCandidate == null || classpathCandidate.isEmpty()) {
                continue;
            }
            InputStream in = LevelManager.class.getClassLoader().getResourceAsStream(classpathCandidate);
            if (in == null) {
                continue;
            }
            try {
                GameLog.debug(LOG_SOURCE, "Loading server map from classpath resource " + classpathCandidate);
                return builder.parse(in);
            } finally {
                in.close();
            }
        }

        GameLog.error(LOG_SOURCE, "Map file not found for path " + requestedPath);
        GameLog.debug(LOG_SOURCE, "Working directory: " + new File(".").getAbsolutePath());
        return null;
    }

    private void parseGroup(Element group, float mapHeightPx, LevelManager levelManager) {
        String groupName = group.getAttribute("name");
        NodeList childNodes = group.getChildNodes();
        int objectCount = 0;

        for (int i = 0; i < childNodes.getLength(); i++) {
            Node node = childNodes.item(i);
            if (node.getNodeType() != Node.ELEMENT_NODE) {
                continue;
            }
            Element object = (Element) node;
            if (!object.getTagName().equals("object")) {
                continue;
            }

            String xStr = object.getAttribute("x");
            String yStr = object.getAttribute("y");
            if (xStr.isEmpty() || yStr.isEmpty()) {
                continue;
            }

            float x = Float.parseFloat(xStr);
            float y = Float.parseFloat(yStr);
            float width = object.hasAttribute("width") ? Float.parseFloat(object.getAttribute("width")) : 0f;
            float height = object.hasAttribute("height") ? Float.parseFloat(object.getAttribute("height")) : 0f;
            String name = resolveObjectType(object);
            int pairingId = resolvePairingId(object);

            float worldX = x / 32f;
            float worldWidth = width / 32f;
            float worldHeight = height / 32f;
            float worldY = (mapHeightPx - y - height) / 32f;

            if (groupName.equals("Walls")) {
                levelManager.createWall(worldX, worldY, worldWidth, worldHeight);
                objectCount++;
            } else if (groupName.equals("SanityZones")) {
                levelManager.addSafeZone(worldX, worldY, worldWidth, worldHeight);
                objectCount++;
            } else if (groupName.equals("Spawns")) {
                if (name == null || name.isEmpty()) {
                    GameLog.debug(LOG_SOURCE, "Skipping unnamed spawn object id=" + object.getAttribute("id"));
                    continue;
                }
                float centerX = worldX + worldWidth / 2f;
                float centerY = worldY + worldHeight / 2f;
                GameLog.debug(LOG_SOURCE, "Spawn '" + name + "' at (" + centerX + ", " + centerY + ")");
                spawnLoader.loadSpawn(levelManager, name, worldX, worldY, worldWidth, worldHeight, pairingId);
                objectCount++;
            }
        }

        if (groupName.equals("Walls") || groupName.equals("Spawns") || groupName.equals("SanityZones")) {
            GameLog.debug(LOG_SOURCE, "Processed " + objectCount + " objects in group '" + groupName + "'.");
        }
    }

    private String resolveObjectType(Element object) {
        String name = object.getAttribute("name");
        if (name == null || name.isEmpty()) {
            name = object.getAttribute("class");
        }
        if (name != null && !name.isEmpty()) {
            return name;
        }

        NodeList props = object.getElementsByTagName("property");
        for (int p = 0; p < props.getLength(); p++) {
            Element prop = (Element) props.item(p);
            String propName = prop.getAttribute("name");
            if ("type".equalsIgnoreCase(propName) || "class".equalsIgnoreCase(propName)) {
                return prop.getAttribute("value");
            }
        }
        return null;
    }

    private int resolvePairingId(Element object) {
        NodeList props = object.getElementsByTagName("property");
        for (int p = 0; p < props.getLength(); p++) {
            Element prop = (Element) props.item(p);
            if (!"pairing_id".equalsIgnoreCase(prop.getAttribute("name"))) {
                continue;
            }
            try {
                return Integer.parseInt(prop.getAttribute("value"));
            } catch (NumberFormatException ignored) {
                return 0;
            }
        }
        return 0;
    }
}
