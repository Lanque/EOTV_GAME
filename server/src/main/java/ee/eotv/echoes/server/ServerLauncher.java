package ee.eotv.echoes.server;

import com.badlogic.gdx.backends.headless.HeadlessApplication;
import com.badlogic.gdx.backends.headless.HeadlessApplicationConfiguration;

public class ServerLauncher {
    /**
     * Starts the dedicated server with fixed update frequency.
     */
    public static void main(String[] args) {
        HeadlessApplicationConfiguration config = new HeadlessApplicationConfiguration();
        // Fixed server update rate.
        config.updatesPerSecond = 60;

        // Start dedicated server instance.
        new HeadlessApplication(new DedicatedServer(), config);
    }
}
