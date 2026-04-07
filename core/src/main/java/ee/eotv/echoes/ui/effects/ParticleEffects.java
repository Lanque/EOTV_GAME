package ee.eotv.echoes.ui.effects;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import com.badlogic.gdx.math.MathUtils;
import ee.eotv.echoes.entities.Player;

import java.util.ArrayList;
import java.util.Iterator;

public class ParticleEffects {
    public enum ImpactType {
        WORLD_DUST,
        ENEMY_DARK
    }

    private static class Particle {
        float x;
        float y;
        float vx;
        float vy;
        float size;
        float life;
        float maxLife;
        float drag;
        float gravity;
        Color color;

        Particle(float x, float y, float vx, float vy, float size, float life, float drag, float gravity, Color color) {
            this.x = x;
            this.y = y;
            this.vx = vx;
            this.vy = vy;
            this.size = size;
            this.life = life;
            this.maxLife = life;
            this.drag = drag;
            this.gravity = gravity;
            this.color = new Color(color);
        }
    }

    private static class RingEffect {
        float x;
        float y;
        float radius;
        float growth;
        float delay;
        float life;
        float maxLife;
        Color color;

        RingEffect(float x, float y, float radius, float growth, float delay, float life, Color color) {
            this.x = x;
            this.y = y;
            this.radius = radius;
            this.growth = growth;
            this.delay = delay;
            this.life = life;
            this.maxLife = life;
            this.color = new Color(color);
        }
    }

    private static class FlashEffect {
        float x;
        float y;
        float radius;
        float life;
        float maxLife;
        Color color;

        FlashEffect(float x, float y, float radius, float life, Color color) {
            this.x = x;
            this.y = y;
            this.radius = radius;
            this.life = life;
            this.maxLife = life;
            this.color = new Color(color);
        }
    }

    private static class HallucinationRunner {
        float x;
        float y;
        float vx;
        float vy;
        float life;
        float maxLife;
        float size;
        Color color;

        HallucinationRunner(float x, float y, float vx, float vy, float life, float size, Color color) {
            this.x = x;
            this.y = y;
            this.vx = vx;
            this.vy = vy;
            this.life = life;
            this.maxLife = life;
            this.size = size;
            this.color = new Color(color);
        }
    }

    private final ArrayList<Particle> particles = new ArrayList<>();
    private final ArrayList<RingEffect> rings = new ArrayList<>();
    private final ArrayList<FlashEffect> flashes = new ArrayList<>();
    private final ArrayList<HallucinationRunner> runners = new ArrayList<>();
    private float flashlightDustLocalAccumulator = 0f;
    private float flashlightDustRemoteAccumulator = 0f;
    private float footDustLocalAccumulator = 0f;
    private float footDustRemoteAccumulator = 0f;

    public void update(float delta, Player localPlayer, Player remotePlayer) {
        updateParticles(delta);
        spawnFlashlightDust(localPlayer, true, delta);
        spawnFlashlightDust(remotePlayer, false, delta);
        spawnFootDust(localPlayer, true, delta);
        spawnFootDust(remotePlayer, false, delta);
    }

    public void spawnStoneImpact(float x, float y, ImpactType impactType) {
        boolean enemyHit = impactType == ImpactType.ENEMY_DARK;
        for (int i = 0; i < 12; i++) {
            float angle = MathUtils.random(0f, MathUtils.PI2);
            float speed = MathUtils.random(0.5f, 2.2f);
            float vx = MathUtils.cos(angle) * speed;
            float vy = MathUtils.sin(angle) * speed + MathUtils.random(0.08f, 0.35f);

            Color color = enemyHit
                ? new Color(0.16f, 0.03f, 0.03f, 0.9f)
                : new Color(0.38f, 0.38f, 0.38f, 0.45f);

            particles.add(new Particle(
                x + MathUtils.random(-0.08f, 0.08f),
                y + MathUtils.random(-0.06f, 0.06f),
                vx,
                vy,
                MathUtils.random(0.08f, 0.15f),
                MathUtils.random(0.25f, 0.5f),
                4.8f,
                6.0f,
                color
            ));
        }

        for (int i = 0; i < 10; i++) {
            float angle = MathUtils.random(0f, MathUtils.PI2);
            float speed = MathUtils.random(1.0f, 4.0f);
            float vx = MathUtils.cos(angle) * speed;
            float vy = MathUtils.sin(angle) * speed + MathUtils.random(0.15f, 0.9f);

            Color color;
            if (enemyHit) {
                color = new Color(0.22f, 0.05f, 0.05f, 0.9f);
            } else {
                color = (i % 5 == 0)
                    ? new Color(0.58f, 0.58f, 0.58f, 0.55f)
                    : new Color(0.43f, 0.43f, 0.43f, 0.5f);
            }

            particles.add(new Particle(
                x + MathUtils.random(-0.06f, 0.06f),
                y + MathUtils.random(-0.06f, 0.06f),
                vx,
                vy,
                MathUtils.random(0.03f, 0.1f),
                MathUtils.random(0.2f, 0.5f),
                2.2f,
                7.0f,
                color
            ));
        }

        int ringCount = enemyHit ? 6 : 5;
        for (int i = 0; i < ringCount; i++) {
            rings.add(new RingEffect(
                x,
                y,
                0.45f + i * 1.05f,
                enemyHit ? 10.5f : 9.2f,
                i * 0.055f,
                enemyHit ? 0.52f : 0.6f,
                enemyHit ? new Color(0.28f, 0.06f, 0.06f, 0.36f) : new Color(0.92f, 0.92f, 0.92f, 0.34f)
            ));
        }

        flashes.add(new FlashEffect(
            x,
            y,
            enemyHit ? 0.95f : 0.85f,
            enemyHit ? 0.24f : 0.2f,
            enemyHit ? new Color(0.45f, 0.1f, 0.1f, 0.28f) : new Color(1f, 1f, 1f, 0.24f)
        ));
    }

    public void spawnStoneFlightTrail(float x, float y, float vx, float vy) {
        float speed = (float) Math.sqrt(vx * vx + vy * vy);
        float nx = speed > 0.0001f ? vx / speed : 0f;
        float ny = speed > 0.0001f ? vy / speed : 0f;
        particles.add(new Particle(
            x - nx * 0.06f + MathUtils.random(-0.015f, 0.015f),
            y - ny * 0.06f + MathUtils.random(-0.015f, 0.015f),
            -nx * 0.35f + MathUtils.random(-0.08f, 0.08f),
            -ny * 0.35f + MathUtils.random(-0.08f, 0.08f),
            MathUtils.random(0.025f, 0.05f),
            MathUtils.random(0.12f, 0.22f),
            4.2f,
            2.0f,
            new Color(0.78f, 0.78f, 0.78f, 0.3f)
        ));
    }

    public void spawnStoneThrowEffect(float x, float y, float dirX, float dirY) {
        for (int i = 0; i < 8; i++) {
            float spread = MathUtils.random(-0.5f, 0.5f);
            float angle = MathUtils.atan2(dirY, dirX) + spread;
            float speed = MathUtils.random(0.6f, 2.2f);
            particles.add(new Particle(
                x + dirX * 0.35f + MathUtils.random(-0.05f, 0.05f),
                y + dirY * 0.35f + MathUtils.random(-0.05f, 0.05f),
                MathUtils.cos(angle) * speed,
                MathUtils.sin(angle) * speed,
                MathUtils.random(0.035f, 0.08f),
                MathUtils.random(0.16f, 0.35f),
                4.0f,
                4.5f,
                new Color(0.62f, 0.62f, 0.62f, 0.36f)
            ));
        }
        flashes.add(new FlashEffect(x + dirX * 0.25f, y + dirY * 0.25f, 0.12f, 0.08f, new Color(1f, 1f, 1f, 0.42f)));
    }

    public void spawnSanityScream(float x, float y) {
        for (int i = 0; i < 7; i++) {
            rings.add(new RingEffect(
                x + MathUtils.random(-0.08f, 0.08f),
                y + MathUtils.random(-0.08f, 0.08f),
                0.4f + i * 1.0f,
                10.5f + MathUtils.random(-1.8f, 2.2f),
                i * 0.05f,
                0.68f,
                new Color(0.95f, 0.2f, 0.2f, 0.45f)
            ));
        }
        flashes.add(new FlashEffect(x, y, 1.8f, 0.28f, new Color(1f, 0.25f, 0.25f, 0.4f)));
    }

    public void spawnHallucinationRush(float fromX, float fromY, float targetX, float targetY) {
        float dx = targetX - fromX;
        float dy = targetY - fromY;
        float len = (float) Math.sqrt(dx * dx + dy * dy);
        if (len < 0.001f) return;
        float speed = 8.5f;
        runners.add(new HallucinationRunner(
            fromX, fromY,
            dx / len * speed,
            dy / len * speed,
            0.9f,
            0.85f,
            new Color(0.9f, 0.15f, 0.15f, 0.85f)
        ));
    }

    public void render(OrthographicCamera camera, ShapeRenderer shapeRenderer) {
        if (particles.isEmpty() && rings.isEmpty() && flashes.isEmpty() && runners.isEmpty()) return;

        com.badlogic.gdx.Gdx.gl.glEnable(GL20.GL_BLEND);
        com.badlogic.gdx.Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA);

        shapeRenderer.setProjectionMatrix(camera.combined);
        shapeRenderer.begin(ShapeRenderer.ShapeType.Filled);

        for (Particle particle : particles) {
            float t = particle.life / particle.maxLife;
            float alpha = particle.color.a * t * t;
            float size = particle.size * (0.6f + t * 0.7f);
            shapeRenderer.setColor(particle.color.r, particle.color.g, particle.color.b, alpha);
            shapeRenderer.circle(particle.x, particle.y, size, 8);
        }

        for (FlashEffect flash : flashes) {
            float t = flash.life / flash.maxLife;
            float alpha = flash.color.a * t * t;
            float size = flash.radius * (1.1f + (1f - t) * 0.5f);
            shapeRenderer.setColor(flash.color.r, flash.color.g, flash.color.b, alpha);
            shapeRenderer.circle(flash.x, flash.y, size, 12);
        }

        for (HallucinationRunner runner : runners) {
            float t = runner.life / runner.maxLife;
            float alpha = runner.color.a * t;
            float body = runner.size * (0.85f + (1f - t) * 0.25f);
            shapeRenderer.setColor(runner.color.r, runner.color.g, runner.color.b, alpha);
            shapeRenderer.circle(runner.x, runner.y, body, 16);
            shapeRenderer.setColor(1f, 0.35f, 0.35f, alpha * 0.65f);
            shapeRenderer.circle(runner.x - 0.16f, runner.y - 0.22f, body * 0.35f, 10);
            shapeRenderer.circle(runner.x + 0.16f, runner.y - 0.22f, body * 0.35f, 10);
        }

        shapeRenderer.end();

        if (!rings.isEmpty()) {
            shapeRenderer.begin(ShapeRenderer.ShapeType.Line);
            for (RingEffect ring : rings) {
                if (ring.delay > 0f) continue;
                float t = ring.life / ring.maxLife;
                float alpha = ring.color.a * t * t;
                shapeRenderer.setColor(ring.color.r, ring.color.g, ring.color.b, alpha);
                float wobble = MathUtils.sin((ring.maxLife - ring.life) * 30f + ring.x * 2.3f + ring.y * 1.7f) * 0.22f;
                shapeRenderer.circle(ring.x, ring.y, Math.max(0.05f, ring.radius + wobble), 48);
            }
            shapeRenderer.end();
        }

        com.badlogic.gdx.Gdx.gl.glDisable(GL20.GL_BLEND);
    }

    private void spawnFlashlightDust(Player player, boolean localPlayer, float delta) {
        float accumulator = localPlayer ? flashlightDustLocalAccumulator : flashlightDustRemoteAccumulator;
        boolean canSpawn = player != null && player.canUseFlashlight() && player.isLightOn();
        if (!canSpawn) {
            if (localPlayer) flashlightDustLocalAccumulator = Math.min(accumulator, 1f);
            else flashlightDustRemoteAccumulator = Math.min(accumulator, 1f);
            return;
        }

        accumulator += delta * 18f;
        while (accumulator >= 1f) {
            accumulator -= 1f;
            float baseAngle = player.getAimAngle() * MathUtils.degreesToRadians;
            float spread = MathUtils.random(-0.28f, 0.28f);
            float distance = MathUtils.random(0.9f, 9.5f);
            float angle = baseAngle + spread;

            particles.add(new Particle(
                player.getPosition().x + MathUtils.cos(angle) * distance,
                player.getPosition().y + MathUtils.sin(angle) * distance,
                MathUtils.random(-0.12f, 0.12f),
                MathUtils.random(-0.06f, 0.12f),
                MathUtils.random(0.018f, 0.05f),
                MathUtils.random(0.8f, 1.9f),
                0.9f,
                0.15f,
                new Color(0.95f, 0.9f, 0.78f, 0.22f)
            ));
        }

        if (localPlayer) flashlightDustLocalAccumulator = accumulator;
        else flashlightDustRemoteAccumulator = accumulator;
    }

    private void spawnFootDust(Player player, boolean localPlayer, float delta) {
        float accumulator = localPlayer ? footDustLocalAccumulator : footDustRemoteAccumulator;
        boolean canSpawn = player != null && player.isMoving() && !player.isDowned();
        if (!canSpawn) {
            if (localPlayer) footDustLocalAccumulator = Math.min(accumulator, 1f);
            else footDustRemoteAccumulator = Math.min(accumulator, 1f);
            return;
        }

        float rate = player.isRunning() ? 13f : 8f;
        accumulator += delta * rate;
        while (accumulator >= 1f) {
            accumulator -= 1f;
            particles.add(new Particle(
                player.getPosition().x + MathUtils.random(-0.26f, 0.26f),
                player.getPosition().y - 0.34f + MathUtils.random(-0.03f, 0.05f),
                MathUtils.random(-0.35f, 0.35f),
                MathUtils.random(0.15f, 0.8f),
                MathUtils.random(0.04f, 0.09f),
                MathUtils.random(0.2f, 0.45f),
                3.2f,
                4.5f,
                new Color(0.72f, 0.72f, 0.68f, 0.26f)
            ));
        }

        if (localPlayer) footDustLocalAccumulator = accumulator;
        else footDustRemoteAccumulator = accumulator;
    }

    private void updateParticles(float delta) {
        Iterator<Particle> iter = particles.iterator();
        while (iter.hasNext()) {
            Particle particle = iter.next();
            particle.life -= delta;
            if (particle.life <= 0f) {
                iter.remove();
                continue;
            }

            particle.vx *= Math.max(0f, 1f - particle.drag * delta);
            particle.vy *= Math.max(0f, 1f - particle.drag * delta);
            particle.vy -= particle.gravity * delta;
            particle.x += particle.vx * delta;
            particle.y += particle.vy * delta;
        }

        Iterator<RingEffect> ringIter = rings.iterator();
        while (ringIter.hasNext()) {
            RingEffect ring = ringIter.next();
            if (ring.delay > 0f) {
                ring.delay -= delta;
                if (ring.delay < 0f) ring.delay = 0f;
                continue;
            }
            ring.life -= delta;
            if (ring.life <= 0f) {
                ringIter.remove();
                continue;
            }
            ring.radius += ring.growth * delta;
        }

        Iterator<FlashEffect> flashIter = flashes.iterator();
        while (flashIter.hasNext()) {
            FlashEffect flash = flashIter.next();
            flash.life -= delta;
            if (flash.life <= 0f) {
                flashIter.remove();
            }
        }

        Iterator<HallucinationRunner> runnerIter = runners.iterator();
        while (runnerIter.hasNext()) {
            HallucinationRunner runner = runnerIter.next();
            runner.life -= delta;
            if (runner.life <= 0f) {
                runnerIter.remove();
                continue;
            }
            runner.x += runner.vx * delta;
            runner.y += runner.vy * delta;
            for (int i = 0; i < 2; i++) {
                particles.add(new Particle(
                    runner.x + MathUtils.random(-0.12f, 0.12f),
                    runner.y + MathUtils.random(-0.1f, 0.1f),
                    MathUtils.random(-0.45f, 0.45f),
                    MathUtils.random(-0.2f, 0.5f),
                    MathUtils.random(0.03f, 0.06f),
                    MathUtils.random(0.12f, 0.2f),
                    3.8f,
                    2.0f,
                    new Color(1f, 0.2f, 0.2f, 0.35f)
                ));
            }
        }
    }
}
