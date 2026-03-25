package ee.eotv.echoes.world;

import ee.eotv.echoes.entities.Generator;
import ee.eotv.echoes.entities.Lever;

import java.util.List;

final class LevelPersistenceApplier {
    void apply(LevelManager levelManager,
               boolean[] itemActiveStates,
               boolean[] doorOpenStates,
               boolean[] generatorRepairedStates,
               float[] generatorProgressStates,
               boolean[] leverActivatedStates,
               float[] leverProgressStates,
               boolean[] soundPlateActivatedStates,
               boolean exitUnlockedState) {
        applyItemStates(levelManager, itemActiveStates);
        applyDoorStates(levelManager, doorOpenStates);
        applyGeneratorStates(levelManager.getGenerators(), generatorRepairedStates, generatorProgressStates);
        applyLeverStates(levelManager.getLevers(), leverActivatedStates, leverProgressStates);
        applySoundPlateStates(levelManager, soundPlateActivatedStates);
        levelManager.setExitUnlocked(exitUnlockedState);
        levelManager.checkObjectiveCompletion();
    }

    private void applyItemStates(LevelManager levelManager, boolean[] itemActiveStates) {
        if (itemActiveStates == null) {
            return;
        }
        int limit = Math.min(itemActiveStates.length, levelManager.getItems().size());
        for (int i = 0; i < limit; i++) {
            levelManager.getItems().get(i).setActive(itemActiveStates[i]);
        }
    }

    private void applyDoorStates(LevelManager levelManager, boolean[] doorOpenStates) {
        if (doorOpenStates == null) {
            return;
        }
        int limit = Math.min(doorOpenStates.length, levelManager.getDoors().size());
        for (int i = 0; i < limit; i++) {
            if (doorOpenStates[i]) {
                levelManager.getDoors().get(i).open();
            }
        }
    }

    private void applyGeneratorStates(List<Generator> generators, boolean[] repairedStates, float[] progressStates) {
        if (repairedStates == null && progressStates == null) {
            return;
        }
        for (int i = 0; i < generators.size(); i++) {
            Generator generator = generators.get(i);
            boolean repaired = repairedStates != null && i < repairedStates.length && repairedStates[i];
            float progress = progressStates != null && i < progressStates.length ? progressStates[i] : 0f;
            generator.setRepaired(repaired);
            if (!repaired) {
                generator.setRepairProgress(progress);
            }
        }
    }

    private void applyLeverStates(List<Lever> levers, boolean[] activatedStates, float[] progressStates) {
        if (activatedStates == null && progressStates == null) {
            return;
        }
        for (int i = 0; i < levers.size(); i++) {
            Lever lever = levers.get(i);
            boolean activated = activatedStates != null && i < activatedStates.length && activatedStates[i];
            float progress = progressStates != null && i < progressStates.length ? progressStates[i] : 0f;
            lever.setActivated(activated);
            if (!activated) {
                lever.setProgress(progress);
            }
        }
    }

    private void applySoundPlateStates(LevelManager levelManager, boolean[] soundPlateActivatedStates) {
        if (soundPlateActivatedStates == null) {
            return;
        }
        int limit = Math.min(soundPlateActivatedStates.length, levelManager.getSoundPlates().size());
        for (int i = 0; i < limit; i++) {
            levelManager.getSoundPlates().get(i).setActivated(soundPlateActivatedStates[i]);
        }
    }
}
