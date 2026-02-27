package ee.eotv.echoes.screens;

import com.badlogic.gdx.Screen;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.Texture.TextureFilter;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.freetype.FreeTypeFontGenerator;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener;
import com.badlogic.gdx.utils.viewport.FitViewport;
import com.badlogic.gdx.utils.Align;
import ee.eotv.echoes.Main;
import ee.eotv.echoes.entities.Player;
import ee.eotv.echoes.entities.Enemy;
import ee.eotv.echoes.entities.Item;
import ee.eotv.echoes.entities.Generator;
import ee.eotv.echoes.managers.StoneManager;
import ee.eotv.echoes.world.LevelManager;
import ee.eotv.echoes.ui.Hud;
import ee.eotv.echoes.ui.WorldRenderer;
import ee.eotv.echoes.managers.SoundManager;
import ee.eotv.echoes.managers.SaveManager;
import ee.eotv.echoes.managers.KeybindManager;
import ee.eotv.echoes.managers.SanitySystem;

import java.util.Iterator;

public class GameScreen implements Screen {

    private final Main game;

    private LevelManager levelManager;
    private WorldRenderer worldRenderer;
    private Player player;

    private StoneManager stoneManager;
    private OrthographicCamera camera;
    private Hud hud;
    private SoundManager soundManager;
    private BitmapFont overlayFont;
    private ShapeRenderer overlayRenderer;
    private float generatorRepairTime = 10f;
    private float generatorRepairRange = 1.2f;

    // --- MENÃƒÆ’Ã†â€™Ãƒâ€ Ã¢â‚¬â„¢ÃƒÆ’Ã¢â‚¬Â¦ÃƒÂ¢Ã¢â€šÂ¬Ã…â€œÃƒÆ’Ã†â€™Ãƒâ€ Ã¢â‚¬â„¢ÃƒÆ’Ã¢â‚¬Â¦ÃƒÂ¢Ã¢â€šÂ¬Ã…â€œD ---
    private boolean isPaused = false;
    private boolean debugDisableLighting = false;
    private boolean isVictory = false;
    private boolean isGameOverState = false;

    private Stage stage;
    private Table menuTable;
    private Table victoryTable;
    private Table gameOverTable;
    private Skin skin;
    private final SanitySystem sanitySystem = new SanitySystem();
    private final Hud.SanityHint sanityHint = new Hud.SanityHint();

    public GameScreen(Main game, boolean loadFromSave) {
        this.game = game;

        camera = new OrthographicCamera();
        camera.setToOrtho(false, 40, 30);

        levelManager = new LevelManager();

        // --- UUS: Loome renderdaja ---
        worldRenderer = new WorldRenderer(game.batch, levelManager);

        // MÃƒÆ’Ã†â€™Ãƒâ€ Ã¢â‚¬â„¢ÃƒÆ’Ã‚Â¢ÃƒÂ¢Ã¢â‚¬Å¡Ã‚Â¬Ãƒâ€¦Ã‚Â¾NGIJA START - Use spawn position from Tiled
        Vector2 spawnPos = levelManager.getPlayerSpawnPosition();
        player = new Player(levelManager.world, levelManager.rayHandler, spawnPos.x, spawnPos.y);
        player.setRole(Player.Role.ALL); // ÃƒÆ’Ã†â€™Ãƒâ€ Ã¢â‚¬â„¢ÃƒÆ’Ã¢â‚¬Â¦ÃƒÂ¢Ã¢â€šÂ¬Ã…â€œksikmÃƒÆ’Ã†â€™Ãƒâ€ Ã¢â‚¬â„¢ÃƒÆ’Ã¢â‚¬Å¡Ãƒâ€šÃ‚Â¤ngus on tal kÃƒÆ’Ã†â€™Ãƒâ€ Ã¢â‚¬â„¢ÃƒÆ’Ã¢â‚¬Å¡Ãƒâ€šÃ‚Âµik asjad

        // ZOMBID (Debug info Main klassile, nagu sul oli)
        if (!levelManager.getEnemies().isEmpty()) {
            Main.zombiInstance = levelManager.getEnemies().get(0);
        }

        soundManager = new SoundManager();
        stoneManager = new StoneManager(levelManager.world, levelManager, soundManager);
        stoneManager.setImpactListener((x, y, radius, color, enemyHit) -> {
            soundManager.playHit();
            worldRenderer.spawnStoneImpactParticles(x, y, enemyHit);
        });
        stoneManager.setThrowListener((x, y, dirX, dirY, power) -> {
            soundManager.playThrow();
            worldRenderer.spawnStoneThrowParticles(x, y, dirX, dirY);
        });
        stoneManager.setFlightListener((x, y, vx, vy) -> worldRenderer.spawnStoneFlightTrail(x, y, vx, vy));

        hud = new Hud();
        overlayFont = createUiFont(22);
        overlayRenderer = new ShapeRenderer();

        stage = new Stage(new FitViewport(1280, 720));
        skin = createBasicSkin();

        createPauseMenu();
        createVictoryMenu();
        createGameOverMenu();

        if (loadFromSave && SaveManager.hasSave()) {
            SaveManager.loadGame(player);
        }
    }

    @Override
    public void render(float delta) {
        if (!isVictory && !isGameOverState && KeybindManager.isJustPressed(KeybindManager.Action.PAUSE)) {
            togglePause();
        }
        if (Gdx.input.isKeyJustPressed(Input.Keys.L)) {
            debugDisableLighting = !debugDisableLighting;
            levelManager.setLightingEnabled(!debugDisableLighting);
        }

        // --- 1. GAME LOOP (LOOGIKA) ---
        if (!isPaused && !isVictory && !isGameOverState) {

            if (levelManager.contactListener.isGameOver) {
                isGameOverState = true;
                gameOverTable.setVisible(true);
                Gdx.input.setInputProcessor(stage);
            } else {
                boolean holdRepair = KeybindManager.isPressed(KeybindManager.Action.INTERACT);
                Generator repairTarget = (!player.isDowned() && holdRepair) ? findRepairTarget(player) : null;
                player.setFrozen(repairTarget != null);

                player.update(delta, levelManager, camera, soundManager);
                updateSanityEffects(delta);
                if (repairTarget == null) {
                    stoneManager.handleInput(player, camera);
                }
                levelManager.update(delta);

                // CHECK IF GENERATORS ARE DONE AND AUTO-OPEN EXIT DOOR
                levelManager.checkGeneratorCompletion();

                stoneManager.update(delta);

                // Vaenlaste AI
                for (Enemy enemy : levelManager.getEnemies()) {
                    if (!enemy.isActive()) continue;
                    enemy.update(player, delta);
                }

                // Esemed
                Iterator<Item> itemIter = levelManager.getItems().iterator();
                while (itemIter.hasNext()) {
                    Item item = itemIter.next();
                    if (item.isActive()) {
                        if (player.getPosition().dst(item.getPosition()) < 0.8f) {
                            player.collectItem(item);
                            soundManager.playCollect();
                            item.collect();
                            itemIter.remove();
                        }
                    }
                }

                // Uksed
                for (ee.eotv.echoes.entities.Door door : levelManager.getDoors()) {
                    if (!door.isOpen()) {
                        if (player.getPosition().dst(door.getCenter()) < 1.5f) {
                            if (player.hasKeycard) {
                                door.open();
                                soundManager.playDoor();
                            }
                        }
                    }
                }

                // VÃƒÆ’Ã†â€™Ãƒâ€ Ã¢â‚¬â„¢ÃƒÆ’Ã¢â‚¬Å¡Ãƒâ€šÃ‚Âµit
                updateGenerators(delta, repairTarget);
                if (levelManager.isExitUnlocked() && levelManager.getExitZone() != null) {
                    Rectangle playerRect = new Rectangle(player.getPosition().x - 0.2f, player.getPosition().y - 0.2f, 0.4f, 0.4f);
                    if (playerRect.overlaps(levelManager.getExitZone().getBounds())) {
                        isVictory = true;
                        victoryTable.setVisible(true);
                        Gdx.input.setInputProcessor(stage);
                    }
                }
            }
        }

        // --- 2. RENDERDAMINE (KÃƒÆ’Ã†â€™Ãƒâ€ Ã¢â‚¬â„¢ÃƒÆ’Ã‚Â¢ÃƒÂ¢Ã¢â‚¬Å¡Ã‚Â¬Ãƒâ€šÃ‚Â¢IK UUS!) ---
        // Vana kood (levelManager.drawWorld jne) on kustutatud.
        // Kasutame WorldRendererit. Teise mÃƒÆ’Ã†â€™Ãƒâ€ Ã¢â‚¬â„¢ÃƒÆ’Ã¢â‚¬Å¡Ãƒâ€šÃ‚Â¤ngija asemel on 'null', sest see on ÃƒÆ’Ã†â€™Ãƒâ€ Ã¢â‚¬â„¢ÃƒÆ’Ã¢â‚¬Å¡Ãƒâ€šÃ‚Â¼ksikmÃƒÆ’Ã†â€™Ãƒâ€ Ã¢â‚¬â„¢ÃƒÆ’Ã¢â‚¬Å¡Ãƒâ€šÃ‚Â¤ng.
        worldRenderer.render(camera, player, null, stoneManager, true);

        // --- 3. UI JA Overlay ---
        hud.render(player, camera, sanityHint);
        renderGeneratorPrompt();

        if (isPaused || isVictory || isGameOverState) {
            Gdx.gl.glEnable(GL20.GL_BLEND);
            Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA);
            stage.act(delta);
            stage.draw();
        }
    }

    // --- MENÃƒÆ’Ã†â€™Ãƒâ€ Ã¢â‚¬â„¢ÃƒÆ’Ã¢â‚¬Â¦ÃƒÂ¢Ã¢â€šÂ¬Ã…â€œÃƒÆ’Ã†â€™Ãƒâ€ Ã¢â‚¬â„¢ÃƒÆ’Ã¢â‚¬Â¦ÃƒÂ¢Ã¢â€šÂ¬Ã…â€œDE LOOGIKA (See on sama, mis sul enne oli) ---

    private void createPauseMenu() {
        menuTable = new Table();
        menuTable.setFillParent(true);
        menuTable.setVisible(false);

        TextButton resumeBtn = new TextButton("RESUME", skin);
        resumeBtn.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                soundManager.playClick();
                togglePause();
            }
        });

        TextButton saveBtn = new TextButton("SAVE GAME", skin);
        saveBtn.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                soundManager.playClick();
                SaveManager.saveGame(player);
            }
        });

        TextButton loadBtn = new TextButton("LOAD GAME", skin);
        loadBtn.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                if (SaveManager.hasSave()) {
                    soundManager.playClick();
                    SaveManager.loadGame(player);
                    togglePause();
                }
            }
        });
        TextButton settingsBtn = new TextButton("SETTINGS", skin);
        settingsBtn.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                soundManager.playClick();
                game.setScreen(new SettingsScreen(game, soundManager, GameScreen.this));
            }
        });
        TextButton exitBtn = new TextButton("EXIT TO MENU", skin);
        exitBtn.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                soundManager.playClick();
                soundManager.stopMenuMusic();
                game.setScreen(new MainMenuScreen(game));
            }
        });

        menuTable.add(resumeBtn).width(200).height(50).pad(10).row();
        menuTable.add(saveBtn).width(200).height(50).pad(10).row();
        menuTable.add(loadBtn).width(200).height(50).pad(10).row();
        menuTable.add(settingsBtn).width(200).height(50).pad(10).row();
        menuTable.add(exitBtn).width(200).height(50).pad(10);
        stage.addActor(menuTable);
    }

    private void createVictoryMenu() {
        victoryTable = new Table();
        victoryTable.setFillParent(true);
        victoryTable.setVisible(false);

        Label winLabel = new Label("VICTORY!", new Label.LabelStyle(skin.getFont("default"), Color.GREEN));
        winLabel.setFontScale(2.0f);

        TextButton restartBtn = new TextButton("PLAY AGAIN", skin);
        restartBtn.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                soundManager.playClick();
                game.setScreen(new GameScreen(game, false));
            }
        });
        TextButton exitBtn = new TextButton("EXIT TO MENU", skin);
        exitBtn.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                soundManager.playClick();
                game.setScreen(new MainMenuScreen(game));
            }
        });

        victoryTable.add(winLabel).padBottom(50).row();
        victoryTable.add(restartBtn).width(200).height(50).pad(10).row();
        victoryTable.add(exitBtn).width(200).height(50).pad(10);
        stage.addActor(victoryTable);
    }

    private void createGameOverMenu() {
        gameOverTable = new Table();
        gameOverTable.setFillParent(true);
        gameOverTable.setVisible(false);

        Label loseLabel = new Label("GAME OVER", new Label.LabelStyle(skin.getFont("default"), Color.RED));
        loseLabel.setFontScale(2.0f);

        TextButton restartBtn = new TextButton("TRY AGAIN", skin);
        restartBtn.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                soundManager.playClick();
                game.setScreen(new GameScreen(game, false));
            }
        });
        TextButton exitBtn = new TextButton("EXIT TO MENU", skin);
        exitBtn.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                soundManager.playClick();
                game.setScreen(new MainMenuScreen(game));
            }
        });

        gameOverTable.add(loseLabel).padBottom(50).row();
        gameOverTable.add(restartBtn).width(200).height(50).pad(10).row();
        gameOverTable.add(exitBtn).width(200).height(50).pad(10);
        stage.addActor(gameOverTable);
    }

    private void togglePause() {
        if (isVictory || isGameOverState) return;
        isPaused = !isPaused;
        menuTable.setVisible(isPaused);
        if (isPaused) Gdx.input.setInputProcessor(stage);
        else Gdx.input.setInputProcessor(null);
    }

    private Skin createBasicSkin() {
        Skin skin = new Skin();
        Pixmap pixmap = new Pixmap(1, 1, Pixmap.Format.RGBA8888);
        pixmap.setColor(1, 1, 1, 1);
        pixmap.fill();
        skin.add("white", new Texture(pixmap));
        pixmap.dispose();
        skin.add("default", createUiFont(18));
        TextButton.TextButtonStyle s = new TextButton.TextButtonStyle();
        s.up = skin.newDrawable("white", 0.3f, 0.3f, 0.3f, 0.9f);
        s.down = skin.newDrawable("white", 0.5f, 0.5f, 0.5f, 0.9f);
        s.over = skin.newDrawable("white", 0.4f, 0.4f, 0.4f, 0.9f);
        s.font = skin.getFont("default");
        skin.add("default", s);
        return skin;
    }

    private Generator findRepairTarget(Player player) {
        Generator closest = null;
        float bestDist = generatorRepairRange;
        for (Generator generator : levelManager.getGenerators()) {
            if (generator.isRepaired()) continue;
            float dist = player.getPosition().dst(generator.getPosition());
            if (dist <= bestDist) {
                bestDist = dist;
                closest = generator;
            }
        }
        return closest;
    }

    private void updateGenerators(float delta, Generator repairTarget) {
        for (Generator generator : levelManager.getGenerators()) {
            if (generator.isRepaired()) continue;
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

        if (!levelManager.isExitUnlocked() && levelManager.areAllGeneratorsRepaired()) {
            levelManager.setExitUnlocked(true);
        }
        if (levelManager.isExitUnlocked()) {
            clearEnemiesInSafeZone();
        }
    }

    private void clearEnemiesInSafeZone() {
        if (levelManager.getExitZone() == null) return;
        Rectangle bounds = levelManager.getExitZone().getBounds();
        for (Enemy enemy : levelManager.getEnemies()) {
            if (enemy.isActive() && bounds.contains(enemy.getPosition())) {
                enemy.setActive(false);
            }
        }
    }

    private void renderGeneratorPrompt() {
        if (isPaused || isVictory || isGameOverState || player.isDowned()) return;
        boolean isHoldingRepair = KeybindManager.isPressed(KeybindManager.Action.INTERACT);
        Generator target = findRepairTarget(player);
        if (target == null || target.isRepaired()) return;

        float viewportWidth = stage.getViewport().getWorldWidth();
        float viewportHeight = stage.getViewport().getWorldHeight();
        String text = isHoldingRepair ? "Repairing generator..." : "Hold E to repair";
        float textY = viewportHeight * 0.085f;

        game.batch.setProjectionMatrix(stage.getCamera().combined);
        game.batch.begin();
        overlayFont.setColor(1f, 1f, 1f, 1f);
        overlayFont.draw(game.batch, text, 0f, textY, viewportWidth, Align.center, false);
        game.batch.end();

        float progress = Math.min(target.getRepairProgress() / generatorRepairTime, 1f);
        if (!isHoldingRepair && progress <= 0f) return;

        float barWidth = Math.max(140f, viewportWidth * 0.22f);
        float barHeight = Math.max(6f, viewportHeight * 0.008f);
        float barX = viewportWidth * 0.5f - barWidth * 0.5f;
        float barY = viewportHeight * 0.058f;

        overlayRenderer.setProjectionMatrix(stage.getCamera().combined);
        overlayRenderer.begin(ShapeRenderer.ShapeType.Filled);
        overlayRenderer.setColor(0.2f, 0.2f, 0.2f, 0.8f);
        overlayRenderer.rect(barX, barY, barWidth, barHeight);
        overlayRenderer.setColor(0.2f, 0.8f, 0.3f, 0.9f);
        overlayRenderer.rect(barX, barY, barWidth * progress, barHeight);
        overlayRenderer.end();
    }

    private void updateSanityEffects(float delta) {
        SanitySystem.Context context = new SanitySystem.Context();
        context.hasTeammate = false;
        context.inDarkness = !player.isLightOn;
        context.nearTeammate = false;
        context.teammateLightOn = false;
        context.inSafeZone = levelManager.isInSafeZone(player.getPosition().x, player.getPosition().y);
        SanitySystem.Outcome outcome = sanitySystem.update(player, delta, context);
        sanityHint.inDarkness = context.inDarkness;
        sanityHint.alone = false;
        sanityHint.teamRegen = false;
        sanityHint.teamLightBonus = false;
        sanityHint.safeZone = context.inSafeZone;
        if (outcome.playHallucinationStep) {
            int pick = MathUtils.random(0, 2);
            if (pick == 0) soundManager.playStep(0.18f);
            else if (pick == 1) soundManager.playDoor(0.15f);
            else soundManager.playLightOff(0.2f);
            if (MathUtils.randomBoolean(0.25f)) {
                float fx = player.getPosition().x + MathUtils.random(-5f, 5f);
                float fy = player.getPosition().y + MathUtils.random(-5f, 5f);
                worldRenderer.spawnStoneImpactParticles(fx, fy, false, false);
            }
        }
        if (outcome.triggerPhantomRush) {
            spawnSanityPhantomRush(player.getPosition().x, player.getPosition().y);
        }
        if (outcome.triggerScream) {
            // Placeholder scream audio until dedicated asset is available.
            soundManager.playHit(0.35f);
            worldRenderer.spawnSanityScreamEffect(player.getPosition().x, player.getPosition().y);
            levelManager.addEcho(player.getPosition().x, player.getPosition().y, outcome.screamRadius, new Color(1f, 0.2f, 0.2f, 0.95f));
            for (Enemy enemy : levelManager.getEnemies()) {
                if (enemy.isActive()) {
                    enemy.investigate(player.getPosition().x, player.getPosition().y);
                    enemy.triggerAggro(4.0f);
                }
            }
        }
    }

    private void spawnSanityPhantomRush(float targetX, float targetY) {
        float angle = MathUtils.random(0f, MathUtils.PI2);
        float dist = MathUtils.random(6f, 10f);
        float fromX = targetX + MathUtils.cos(angle) * dist;
        float fromY = targetY + MathUtils.sin(angle) * dist;
        worldRenderer.spawnHallucinationRunner(fromX, fromY, targetX, targetY);
    }


    private BitmapFont createUiFont(int size) {
        int oversample = 2;
        int rasterSize = size * oversample;

        String[] assetCandidates = { "fonts/Inter-Regular.ttf", "fonts/Roboto-Regular.ttf", "fonts/NotoSans-Regular.ttf" };
        for (String path : assetCandidates) {
            if (Gdx.files.internal(path).exists()) return generateFont(Gdx.files.internal(path), rasterSize, size);
        }
        if (Gdx.files.absolute("C:/Windows/Fonts/segoeui.ttf").exists()) {
            return generateFont(Gdx.files.absolute("C:/Windows/Fonts/segoeui.ttf"), rasterSize, size);
        }
        BitmapFont fallback = new BitmapFont();
        fallback.getRegion().getTexture().setFilter(TextureFilter.Linear, TextureFilter.Linear);
        fallback.setUseIntegerPositions(false);
        return fallback;
    }

    private BitmapFont generateFont(com.badlogic.gdx.files.FileHandle file, int rasterSize, int visualSize) {
        FreeTypeFontGenerator gen = new FreeTypeFontGenerator(file);
        FreeTypeFontGenerator.FreeTypeFontParameter p = new FreeTypeFontGenerator.FreeTypeFontParameter();
        p.size = rasterSize;
        p.hinting = FreeTypeFontGenerator.Hinting.AutoMedium;
        p.minFilter = TextureFilter.Linear;
        p.magFilter = TextureFilter.Linear;
        p.genMipMaps = false;
        p.characters = FreeTypeFontGenerator.DEFAULT_CHARS;
        BitmapFont font = gen.generateFont(p);
        font.getData().setScale((float) visualSize / rasterSize);
        font.setUseIntegerPositions(false);
        gen.dispose();
        return font;
    }

    @Override public void resize(int width, int height) { stage.getViewport().update(width, height, true); }
    @Override
    public void show() {
        if (isPaused || isVictory || isGameOverState) {
            Gdx.input.setInputProcessor(stage);
        } else {
            Gdx.input.setInputProcessor(null);
        }
    }
    @Override public void pause() {}
    @Override public void resume() {}
    @Override public void hide() {}

    @Override
    public void dispose() {
        levelManager.dispose();
        hud.dispose();
        soundManager.dispose();
        stage.dispose();
        skin.dispose();
        player.dispose();
        overlayFont.dispose();
        overlayRenderer.dispose();

        // Renderdaja sulgemine on oluline!
        if (worldRenderer != null) worldRenderer.dispose();

        // Vaenlaste tekstuurid
        for (ee.eotv.echoes.entities.Enemy enemy : levelManager.getEnemies()) {
            enemy.dispose();
        }
    }
}
