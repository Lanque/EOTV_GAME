package ee.eotv.echoes.managers;

import com.badlogic.gdx.ApplicationAdapter;
import com.badlogic.gdx.backends.headless.HeadlessApplication;
import com.badlogic.gdx.backends.headless.HeadlessApplicationConfiguration;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.physics.box2d.World;
import ee.eotv.echoes.entities.Player;
import org.junit.AfterClass;
import org.junit.BeforeClass;
import org.junit.Test;

import static org.junit.Assert.assertTrue;

public class SanitySystemTest {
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
    public void threatAddsMuchMoreSanityPressureThanPassiveDarkness() {
        World world = new World(new Vector2(0f, 0f), true);
        try {
            Player player = new Player(world, null, 0f, 0f);
            SanitySystem sanitySystem = new SanitySystem();

            player.setSanity(100f);
            player.setLightOn(false);
            sanitySystem.update(player, 5f, new SanitySystem.Context()
                .setHasTeammate(false)
                .setInDarkness(true)
                .setNearTeammate(false)
                .setTeammateLightOn(false)
                .setInSafeZone(false)
                .setUnderThreat(false));
            float passiveDarknessSanity = player.getSanity();

            player.setSanity(100f);
            sanitySystem.update(player, 5f, new SanitySystem.Context()
                .setHasTeammate(false)
                .setInDarkness(true)
                .setNearTeammate(false)
                .setTeammateLightOn(false)
                .setInSafeZone(false)
                .setUnderThreat(true));
            float threatSanity = player.getSanity();

            assertTrue(passiveDarknessSanity > 90f);
            assertTrue(threatSanity <= passiveDarknessSanity - 15f);

            player.dispose();
        } finally {
            world.dispose();
        }
    }

    @Test
    public void safeZoneRestoresSanityWithoutFlashlight() {
        World world = new World(new Vector2(0f, 0f), true);
        try {
            Player player = new Player(world, null, 0f, 0f);
            SanitySystem sanitySystem = new SanitySystem();

            player.setSanity(40f);
            player.setLightOn(false);
            sanitySystem.update(player, 5f, new SanitySystem.Context()
                .setHasTeammate(false)
                .setInDarkness(true)
                .setNearTeammate(false)
                .setTeammateLightOn(false)
                .setInSafeZone(true)
                .setUnderThreat(false));

            assertTrue(player.getSanity() > 60f);

            player.dispose();
        } finally {
            world.dispose();
        }
    }
}
