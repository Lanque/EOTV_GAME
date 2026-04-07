package ee.eotv.echoes.world.physics;

import com.badlogic.gdx.physics.box2d.*;
import ee.eotv.echoes.util.GameLog;

public class WorldContactListener implements ContactListener {
    private boolean gameOver = false;

    @Override
    public void beginContact(Contact contact) {
        Fixture fixA = contact.getFixtureA();
        Fixture fixB = contact.getFixtureB();

        if (fixA.getBody().getUserData() == null || fixB.getBody().getUserData() == null) return;

        if (isEnemyCollision(fixA, fixB)) {
            GameLog.info("WorldContactListener", "Enemy caught the player. Game over.");
            gameOver = true;
        }
    }

    public boolean isGameOver() {
        return gameOver;
    }

    public void clearGameOver() {
        gameOver = false;
    }

    private boolean isEnemyCollision(Fixture a, Fixture b) {
        return isCollision(a, b, "PLAYER", "ENEMY")
            || isCollision(a, b, "PLAYER", "LAB_ENEMY");
    }

    private boolean isCollision(Fixture a, Fixture b, String type1, String type2) {
        Object userDataA = a.getBody().getUserData();
        Object userDataB = b.getBody().getUserData();
        if (!(userDataA instanceof String) || !(userDataB instanceof String)) {
            return false;
        }
        String dataA = (String) userDataA;
        String dataB = (String) userDataB;
        return (dataA.equals(type1) && dataB.equals(type2)) || (dataA.equals(type2) && dataB.equals(type1));
    }

    @Override public void endContact(Contact contact) { }
    @Override public void preSolve(Contact contact, Manifold oldManifold) { }
    @Override public void postSolve(Contact contact, ContactImpulse impulse) { }
}
