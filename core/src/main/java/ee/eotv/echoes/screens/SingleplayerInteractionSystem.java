package ee.eotv.echoes.screens;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.math.Rectangle;
import ee.eotv.echoes.entities.Enemy;
import ee.eotv.echoes.entities.Generator;
import ee.eotv.echoes.entities.Item;
import ee.eotv.echoes.entities.Lever;
import ee.eotv.echoes.entities.Player;
import ee.eotv.echoes.gameplay.GameplayRules;
import ee.eotv.echoes.managers.SoundManager;
import ee.eotv.echoes.ui.InteractionPromptOverlay;
import ee.eotv.echoes.world.LevelManager;

import java.util.Iterator;

final class SingleplayerInteractionSystem {
    interface ExitHandler {
        void onExitReached();
    }

    static final class InteractionTargets {
        private final Lever leverTarget;
        private final Generator repairTarget;

        InteractionTargets(Lever leverTarget, Generator repairTarget) {
            this.leverTarget = leverTarget;
            this.repairTarget = repairTarget;
        }

        Lever getLeverTarget() {
            return leverTarget;
        }

        Generator getRepairTarget() {
            return repairTarget;
        }

        boolean hasBlockingInteraction() {
            return leverTarget != null || repairTarget != null;
        }
    }

    private final LevelManager levelManager;
    private final Player player;
    private final SoundManager soundManager;
    private final ExitHandler exitHandler;
    private final float generatorRepairTime;
    private final float generatorRepairRange;
    private final float leverPullTime;
    private final float leverInteractRange;

    SingleplayerInteractionSystem(LevelManager levelManager, Player player, SoundManager soundManager,
                                  ExitHandler exitHandler, float generatorRepairTime, float generatorRepairRange,
                                  float leverPullTime, float leverInteractRange) {
        this.levelManager = levelManager;
        this.player = player;
        this.soundManager = soundManager;
        this.exitHandler = exitHandler;
        this.generatorRepairTime = generatorRepairTime;
        this.generatorRepairRange = generatorRepairRange;
        this.leverPullTime = leverPullTime;
        this.leverInteractRange = leverInteractRange;
    }

    InteractionTargets resolveTargets(boolean holdRepair) {
        Lever leverTarget = (!player.isDowned() && holdRepair) ? findLeverTarget() : null;
        Generator repairTarget = (!player.isDowned() && holdRepair && leverTarget == null) ? findRepairTarget() : null;
        return new InteractionTargets(leverTarget, repairTarget);
    }

    void updateWorld(float delta, InteractionTargets targets) {
        updateEnemies(delta);
        updateCollectibles();
        updateDoors();
        updateLevers(delta, targets.getLeverTarget());
        updateGenerators(delta, targets.getRepairTarget());
        handleExitOverlap();
    }

    void renderInteractionPrompt(InteractionPromptOverlay overlay, boolean paused, boolean victory,
                                 boolean gameOver, boolean developerMenuVisible, boolean holdingRepair) {
        if (paused || victory || gameOver || developerMenuVisible || player.isDowned()) {
            return;
        }

        Lever leverTarget = findLeverTarget();
        if (leverTarget != null && !leverTarget.isActivated()) {
            String text = holdingRepair ? "Pulling lever..." : "Hold E to pull lever";
            float progress = Math.min(leverTarget.getProgress() / leverPullTime, 1f);
            if (!holdingRepair && progress <= 0f) {
                return;
            }
            overlay.renderPrompt(text, progress, true, new Color(0.9f, 0.72f, 0.24f, 0.95f));
            return;
        }

        Generator target = findRepairTarget();
        if (target == null || target.isRepaired()) {
            return;
        }

        String text = holdingRepair ? "Repairing generator..." : "Hold E to repair";
        float progress = Math.min(target.getRepairProgress() / generatorRepairTime, 1f);
        if (!holdingRepair && progress <= 0f) {
            return;
        }
        overlay.renderPrompt(text, progress, true, new Color(0.2f, 0.8f, 0.3f, 0.9f));
    }

    private Generator findRepairTarget() {
        return GameplayRules.findRepairTarget(player, levelManager.getGenerators(), generatorRepairRange);
    }

    private Lever findLeverTarget() {
        return GameplayRules.findLeverTarget(player, levelManager.getLevers(), leverInteractRange);
    }

    private void updateEnemies(float delta) {
        for (Enemy enemy : levelManager.getEnemies()) {
            if (!enemy.isActive()) {
                continue;
            }
            enemy.update(player, delta);
        }
    }

    private void updateCollectibles() {
        Iterator<Item> itemIter = levelManager.getItems().iterator();
        while (itemIter.hasNext()) {
            Item item = itemIter.next();
            if (!item.isActive()) {
                continue;
            }
            if (player.getPosition().dst(item.getPosition()) < 0.8f) {
                player.collectItem(item);
                soundManager.playCollectAt(item.getPosition().x, item.getPosition().y,
                    player.getPosition().x, player.getPosition().y, 0.7f, 9f);
                item.collect();
            }
        }
    }

    private void updateDoors() {
        for (ee.eotv.echoes.entities.Door door : levelManager.getDoors()) {
            if (!door.isOpen() && player.getPosition().dst(door.getCenter()) < 1.5f && player.hasKeycard()) {
                door.open();
                soundManager.playDoorAt(door.getCenter().x, door.getCenter().y,
                    player.getPosition().x, player.getPosition().y, 1.0f, 16f);
            }
        }
    }

    private void updateLevers(float delta, Lever leverTarget) {
        for (Lever lever : levelManager.getLevers()) {
            if (lever.isActivated()) {
                lever.setProgress(0f);
                continue;
            }
            if (lever == leverTarget) {
                float next = lever.getProgress() + delta;
                if (next >= leverPullTime) {
                    lever.setActivated(true);
                    soundManager.playDoorAt(lever.getPosition().x, lever.getPosition().y,
                        player.getPosition().x, player.getPosition().y, 0.85f, 16f);
                    levelManager.addEcho(lever.getPosition().x, lever.getPosition().y, 12f, new Color(0.95f, 0.8f, 0.35f, 0.9f));
                    for (Enemy enemy : levelManager.getEnemies()) {
                        if (enemy.isActive()) {
                            enemy.investigate(lever.getPosition().x, lever.getPosition().y);
                        }
                    }
                } else {
                    lever.setProgress(next);
                }
            } else {
                lever.setProgress(0f);
            }
        }
        levelManager.checkObjectiveCompletion();
    }

    private void updateGenerators(float delta, Generator repairTarget) {
        for (Generator generator : levelManager.getGenerators()) {
            if (generator.isRepaired()) {
                continue;
            }
            if (generator == repairTarget) {
                float next = generator.getRepairProgress() + delta;
                if (next >= generatorRepairTime) {
                    generator.setRepaired(true);
                } else {
                    generator.setRepairProgress(next);
                }
            } else {
                generator.setRepairProgress(0f);
            }
        }

        levelManager.checkObjectiveCompletion();
        if (levelManager.isExitUnlocked()) {
            clearEnemiesInSafeZone();
        }
    }

    private void clearEnemiesInSafeZone() {
        if (levelManager.getExitZone() == null) {
            return;
        }
        Rectangle bounds = levelManager.getExitZone().getBounds();
        for (Enemy enemy : levelManager.getEnemies()) {
            if (enemy.isActive() && bounds.contains(enemy.getPosition())) {
                enemy.setActive(false);
            }
        }
    }

    private void handleExitOverlap() {
        if (levelManager.isExitUnlocked() && levelManager.getExitZone() != null
            && levelManager.getExitZone().overlapsPlayer(player)) {
            levelManager.getExitZone().constrainPlayer(player);
            exitHandler.onExitReached();
        }
    }
}
