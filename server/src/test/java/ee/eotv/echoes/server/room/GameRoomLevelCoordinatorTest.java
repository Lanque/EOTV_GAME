package ee.eotv.echoes.server.room;

import com.badlogic.gdx.ApplicationAdapter;
import com.badlogic.gdx.backends.headless.HeadlessApplication;
import com.badlogic.gdx.backends.headless.HeadlessApplicationConfiguration;
import ee.eotv.echoes.entities.Generator;
import ee.eotv.echoes.entities.Player;
import ee.eotv.echoes.world.level.GameLevelRegistry;
import ee.eotv.echoes.world.level.LevelManager;
import org.junit.AfterClass;
import org.junit.BeforeClass;
import org.junit.Test;

import com.badlogic.gdx.math.Vector2;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public class GameRoomLevelCoordinatorTest {
    private static HeadlessApplication application;

    @BeforeClass
    public static void setUpRuntime() {
        HeadlessApplicationConfiguration config = new HeadlessApplicationConfiguration();
        config.updatesPerSecond = 60;
        application = new HeadlessApplication(new ApplicationAdapter() { }, config);
    }

    @AfterClass
    public static void tearDownRuntime() {
        if (application != null) {
            application.exit();
            application = null;
        }
    }

    @Test
    public void loadNextLevelResetsKeycardButKeepsGodMode() {
        GameRoomLevelCoordinator coordinator = new GameRoomLevelCoordinator(this::createPlayer, levelManager -> null);
        LevelManager currentLevel = coordinator.createLevelManager(GameLevelRegistry.getFirstLevelIndex());

        Player hostPlayer = createPlayer(
            currentLevel,
            currentLevel.getPlayerSpawnX(),
            currentLevel.getPlayerSpawnY(),
            Player.Role.FLASHLIGHT,
            null
        );
        hostPlayer.setHasKeycard(true);
        hostPlayer.setGodMode(true);
        hostPlayer.setSanity(42f);

        GameRoomLevelCoordinator.LevelTransition transition = coordinator.loadNextLevel(
            GameLevelRegistry.getFirstLevelIndex(),
            currentLevel,
            hostPlayer,
            null,
            Player.Role.FLASHLIGHT,
            null
        );

        Player nextHost = transition.getHostPlayer();
        assertNotNull(nextHost);
        assertFalse(nextHost.hasKeycard());
        assertTrue(nextHost.isGodMode());
        assertTrue(nextHost.getSanity() > 40f && nextHost.getSanity() < 44f);

        nextHost.dispose();
        transition.getLevelManager().dispose();
    }

    @Test
    public void repairedGeneratorCreatesComfortSafeZone() {
        LevelManager levelManager = new LevelManager(
            GameLevelRegistry.getAssetPath(GameLevelRegistry.getFirstLevelIndex()),
            GameLevelRegistry.getFilePath(GameLevelRegistry.getFirstLevelIndex()),
            false
        );
        try {
            Generator generator = levelManager.getGenerators().isEmpty() ? null : levelManager.getGenerators().get(0);
            assertNotNull(generator);

            Vector2 comfortPoint = findUnsafePointNearGenerator(levelManager, generator);
            assertNotNull(comfortPoint);
            assertFalse(levelManager.isInSafeZone(comfortPoint.x, comfortPoint.y));

            generator.setRepaired(true);

            assertTrue(levelManager.isInSafeZone(comfortPoint.x, comfortPoint.y));
        } finally {
            levelManager.dispose();
        }
    }

    private Player createPlayer(LevelManager levelManager, float x, float y, Player.Role role,
                                GameRoomLevelCoordinator.PlayerStateSnapshot snapshot) {
        Player player = new Player(levelManager.getWorld(), levelManager.getRayHandler(), x, y);
        if (role != null) {
            player.setRole(role);
        }
        if (snapshot != null) {
            snapshot.apply(player);
        }
        return player;
    }

    private Vector2 findUnsafePointNearGenerator(LevelManager levelManager, Generator generator) {
        float[][] offsets = new float[][]{
            {3.75f, 0f},
            {-3.75f, 0f},
            {0f, 3.75f},
            {0f, -3.75f},
            {2.6f, 2.6f},
            {-2.6f, 2.6f},
            {2.6f, -2.6f},
            {-2.6f, -2.6f}
        };
        for (float[] offset : offsets) {
            float x = generator.getPosition().x + offset[0];
            float y = generator.getPosition().y + offset[1];
            if (!levelManager.isInSafeZone(x, y)) {
                return new Vector2(x, y);
            }
        }
        return null;
    }
}
