package dev.ember3d.demo.strategy.desktop;

import com.badlogic.gdx.ApplicationListener;
import com.badlogic.gdx.Files;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.PixmapIO;
import com.badlogic.gdx.utils.TimeUtils;

/**
 * Pictures of a dev run from inside, which also work with the screen locked: {@code -Dshots=4,9 -DshotDir=build/x}
 * saves {@code 4.png} and {@code 9.png} after so many seconds and ends the program.
 */
final class Shots implements ApplicationListener {

    private final ApplicationListener game;
    private final String[] seconds;
    private final String dir;
    private final long start = TimeUtils.millis();
    private int next;

    private Shots(ApplicationListener game, String seconds, String dir) {
        this.game = game;
        this.seconds = seconds.split(",");
        this.dir = dir;
    }

    static ApplicationListener wrap(ApplicationListener game) {
        String seconds = System.getProperty("shots");
        return seconds == null ? game : new Shots(game, seconds, System.getProperty("shotDir", "."));
    }

    @Override
    public void create() {
        game.create();
    }

    @Override
    public void render() {
        game.render();
        if (next == seconds.length) {
            Gdx.app.exit();
        } else if (TimeUtils.timeSinceMillis(start) > Float.parseFloat(seconds[next]) * 1000f) {
            Pixmap picture = Pixmap.createFromFrameBuffer(0, 0, Gdx.graphics.getBackBufferWidth(),
                    Gdx.graphics.getBackBufferHeight());
            PixmapIO.writePNG(Gdx.files.getFileHandle(dir + "/" + seconds[next++] + ".png", Files.FileType.Absolute),
                    picture, 6, true);
            picture.dispose();
        }
    }

    @Override
    public void resize(int width, int height) {
        game.resize(width, height);
    }

    @Override
    public void pause() {
        game.pause();
    }

    @Override
    public void resume() {
        game.resume();
    }

    @Override
    public void dispose() {
        game.dispose();
    }
}
