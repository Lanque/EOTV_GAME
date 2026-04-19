package ee.eotv.echoes.entities;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.math.Vector2;

public class ExitZone {
    private static final float PLAYER_RADIUS = 0.4f;
    private final Rectangle bounds;

    public ExitZone(float x, float y, float width, float height) {
        this.bounds = new Rectangle(x, y, width, height);
    }

    public void render(ShapeRenderer shapeRenderer) {
        // Render the zone with transparency so it reads as an overlay, not a solid tile.
        Gdx.gl.glEnable(GL20.GL_BLEND);
        Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA);

        shapeRenderer.setColor(new Color(0f, 1f, 0f, 0.3f));
        shapeRenderer.rect(bounds.x, bounds.y, bounds.width, bounds.height);

        Gdx.gl.glDisable(GL20.GL_BLEND);
    }

    public Rectangle getBounds() {
        return bounds;
    }

    public boolean overlapsPlayer(Player player) {
        return player != null && overlapsCircle(player.getPosition(), PLAYER_RADIUS);
    }

    public void constrainPlayer(Player player) {
        if (player == null) {
            return;
        }

        float minX = bounds.width > PLAYER_RADIUS * 2f ? bounds.x + PLAYER_RADIUS : bounds.x + bounds.width * 0.5f;
        float maxX = bounds.width > PLAYER_RADIUS * 2f ? bounds.x + bounds.width - PLAYER_RADIUS : minX;
        float minY = bounds.height > PLAYER_RADIUS * 2f ? bounds.y + PLAYER_RADIUS : bounds.y + bounds.height * 0.5f;
        float maxY = bounds.height > PLAYER_RADIUS * 2f ? bounds.y + bounds.height - PLAYER_RADIUS : minY;

        float clampedX = MathUtils.clamp(player.getPosition().x, minX, maxX);
        float clampedY = MathUtils.clamp(player.getPosition().y, minY, maxY);
        if (Math.abs(clampedX - player.getPosition().x) > 0.001f || Math.abs(clampedY - player.getPosition().y) > 0.001f) {
            player.setPosition(clampedX, clampedY);
        }
    }

    public void blockAdvance(Player player) {
        if (player == null) {
            return;
        }

        Vector2 position = player.getPosition();
        Vector2 velocity = player.getVelocity();
        float minX = bounds.width > PLAYER_RADIUS * 2f ? bounds.x + PLAYER_RADIUS : bounds.x + bounds.width * 0.5f;
        float maxX = bounds.width > PLAYER_RADIUS * 2f ? bounds.x + bounds.width - PLAYER_RADIUS : minX;
        float minY = bounds.height > PLAYER_RADIUS * 2f ? bounds.y + PLAYER_RADIUS : bounds.y + bounds.height * 0.5f;
        float maxY = bounds.height > PLAYER_RADIUS * 2f ? bounds.y + bounds.height - PLAYER_RADIUS : minY;

        float distanceToLeft = Math.abs(position.x - minX);
        float distanceToRight = Math.abs(position.x - maxX);
        float distanceToBottom = Math.abs(position.y - minY);
        float distanceToTop = Math.abs(position.y - maxY);

        float nearestDistance = distanceToLeft;
        int nearestEdge = 0;
        if (distanceToRight < nearestDistance) {
            nearestDistance = distanceToRight;
            nearestEdge = 1;
        }
        if (distanceToBottom < nearestDistance) {
            nearestDistance = distanceToBottom;
            nearestEdge = 2;
        }
        if (distanceToTop < nearestDistance) {
            nearestEdge = 3;
        }

        float nextX = position.x;
        float nextY = position.y;
        switch (nearestEdge) {
            case 0:
                if (velocity.x > 0f) {
                    nextX = minX;
                }
                break;
            case 1:
                if (velocity.x < 0f) {
                    nextX = maxX;
                }
                break;
            case 2:
                if (velocity.y > 0f) {
                    nextY = minY;
                }
                break;
            case 3:
                if (velocity.y < 0f) {
                    nextY = maxY;
                }
                break;
            default:
                break;
        }

        if (Math.abs(nextX - position.x) > 0.001f || Math.abs(nextY - position.y) > 0.001f) {
            player.setPosition(nextX, nextY);
        }
    }

    private boolean overlapsCircle(Vector2 center, float radius) {
        float closestX = MathUtils.clamp(center.x, bounds.x, bounds.x + bounds.width);
        float closestY = MathUtils.clamp(center.y, bounds.y, bounds.y + bounds.height);
        float dx = center.x - closestX;
        float dy = center.y - closestY;
        return dx * dx + dy * dy <= radius * radius;
    }
}
