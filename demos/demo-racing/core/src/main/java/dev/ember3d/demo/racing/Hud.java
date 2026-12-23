package dev.ember3d.demo.racing;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.utils.Drawable;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.i18n.Strings;
import dev.ember3d.kit.vehicle.RaceSystem;
import dev.ember3d.kit.vehicle.Racer;
import dev.ember3d.kit.vehicle.Track;
import dev.ember3d.kit.vehicle.Vehicle;
import dev.ember3d.ui.Ui;
import java.util.Locale;

/** Place, laps, times, speed and a small map while one drives. */
final class Hud {

    private static final Color[] COLOURS = {new Color(0.95f, 0.25f, 0.2f, 1f), new Color(0.3f, 0.55f, 1f, 1f),
        new Color(1f, 0.85f, 0.2f, 1f), new Color(0.3f, 0.8f, 0.45f, 1f), new Color(1f, 1f, 1f, 1f),
        new Color(1f, 0.6f, 0.2f, 1f)};
    private static final float SAYS = 2.5f;
    private static final float GO = 1f;

    private final World world;
    private final Ui ui;
    private final Course course;
    private final Strings strings;
    private final int player;
    private final int laps;
    private final Table left = new Table();
    private final Table right = new Table();
    private final Table middle = new Table();
    private final Label place;
    private final Label lap;
    private final Label time;
    private final Label last;
    private final Label speed;
    private final Label big;
    private final Label small;
    private final String resetKey;
    private String said = "";
    private float says;
    private float went;
    private int shownPlace = -1;
    private int shownLap = -1;
    private int shownTenths = -1;
    private int shownSpeed = -1;
    private float shownBest = -1f;
    private String shownBig = "";
    private String shownSmall = "";

    /** @param resetKey what to press to get back on the track, as the player knows it */
    Hud(World world, Ui ui, Course course, Strings strings, int player, int laps, String resetKey) {
        this.world = world;
        this.ui = ui;
        this.course = course;
        this.strings = strings;
        this.player = player;
        this.laps = laps;
        this.resetKey = resetKey;
        place = new Label("", ui.skin(), "title");
        lap = new Label("", ui.skin());
        time = new Label("", ui.skin());
        last = new Label("", ui.skin());
        speed = new Label("", ui.skin(), "title");
        big = new Label("", ui.skin(), "title");
        small = new Label("", ui.skin());
        place.setFontScale(1.7f);
        speed.setFontScale(1.5f);
        big.setFontScale(2.5f);
        small.setColor(1f, 0.85f, 0.4f, 1f);
        for (Table each : new Table[] {left, right, middle}) {
            each.setFillParent(true);
            each.setTouchable(Touchable.disabled);
            ui.stage().addActor(each);
        }
        left.top().left();
        left.add(place).left().row();
        left.add(lap).left().row();
        left.add(time).left().row();
        left.add(last).left().row();
        left.add(new SmallMap()).size(110f, 110f).left().padTop(6f);
        right.bottom();
        right.add(speed);
        middle.top().padTop(60f);
        middle.add(big).row();
        middle.add(small);
    }

    void say(String line) {
        said = line;
        says = SAYS;
    }

    static String time(float seconds) {
        int hundredths = Math.round(seconds * 100f);
        return String.format(Locale.ROOT, "%d:%02d.%02d", hundredths / 6000, hundredths / 100 % 60, hundredths % 100);
    }

    void show(boolean on) {
        left.setVisible(on);
        right.setVisible(on);
        middle.setVisible(on);
    }

    void update(float delta) {
        left.pad(10f).padLeft(10f + ui.safeInsets().left()).padTop(8f + ui.safeInsets().top());
        right.padBottom(8f + ui.safeInsets().bottom());
        Racer r = course.racer(player);
        if (r.place != shownPlace) {
            shownPlace = r.place;
            place.setText(r.place < 1 ? "" : r.place + "/" + course.cars.size);
        }
        int now = Math.min(laps, Math.max(1, r.lap));
        if (now != shownLap) {
            shownLap = now;
            lap.setText(strings.format("lap", now, laps));
        }
        int tenths = (int) (r.time * 10f);
        if (tenths != shownTenths) {
            shownTenths = tenths;
            time.setText(String.format(Locale.ROOT, "%d:%02d.%d", tenths / 600, tenths / 10 % 60, tenths % 10));
        }
        if (r.bestLap != shownBest) {
            shownBest = r.bestLap;
            last.setText(r.bestLap <= 0f ? "" : strings.format("best", time(r.bestLap)));
        }
        int kmh = Math.round(Math.abs(world.get(player, Vehicle.class).speed) * 3.6f);
        if (kmh != shownSpeed) {
            shownSpeed = kmh;
            speed.setText(kmh + " km/h");
        }
        says -= delta;
        RaceSystem.State state = course.race.state();
        String now2 = "";
        if (state == RaceSystem.State.COUNTDOWN) {
            now2 = Integer.toString((int) Math.ceil(course.race.countdown()));
            went = 0f;
        } else if (state == RaceSystem.State.RUNNING && went < GO) {
            went += delta;
            now2 = strings.get("go");
        }
        if (!now2.equals(shownBig)) {
            shownBig = now2;
            big.setText(now2);
        }
        String line = r.finished ? "" : r.wrongWay ? strings.get("wrong") : r.cut ? strings.format("cut", resetKey)
                : says > 0f ? said : "";
        if (!line.equals(shownSmall)) {
            shownSmall = line;
            small.setText(line);
        }
    }

    /** The way round from above, as wide as it is, with a dot for each car. */
    private final class SmallMap extends Actor {

        private static final float EVERY = 6f;
        private final float[] points;
        private final Drawable dot = ui.skin().getDrawable("white");
        private float lowX = Float.MAX_VALUE;
        private float lowZ = Float.MAX_VALUE;
        private float size;

        SmallMap() {
            Track track = course.track;
            int count = (int) (track.length() / EVERY);
            points = new float[count * 2];
            Vector3 at = new Vector3();
            float highX = -Float.MAX_VALUE;
            float highZ = -Float.MAX_VALUE;
            for (int i = 0; i < count; i++) {
                track.at(track.length() * i / count, 0f, at);
                points[2 * i] = at.x;
                points[2 * i + 1] = at.z;
                lowX = Math.min(lowX, at.x);
                lowZ = Math.min(lowZ, at.z);
                highX = Math.max(highX, at.x);
                highZ = Math.max(highZ, at.z);
            }
            size = Math.max(highX - lowX, highZ - lowZ);
        }

        @Override
        public void draw(Batch batch, float parentAlpha) {
            batch.setColor(0f, 0f, 0f, 0.45f * parentAlpha);
            for (int i = 0; i < points.length; i += 2) {
                dot(batch, points[i], points[i + 1], 6f);
            }
            batch.setColor(1f, 1f, 1f, 0.85f * parentAlpha);
            for (int i = 0; i < points.length; i += 2) {
                dot(batch, points[i], points[i + 1], 3f);
            }
            for (int i = course.cars.size - 1; i >= 0; i--) {
                Vector3 at = world.get(course.cars.get(i), Transform.class).position;
                batch.setColor(0f, 0f, 0f, parentAlpha);
                dot(batch, at.x, at.z, 9f);
                Color c = COLOURS[i];
                batch.setColor(c.r, c.g, c.b, parentAlpha);
                dot(batch, at.x, at.z, 7f);
            }
            batch.setColor(Color.WHITE);
        }

        /** +Z is up and right is -X, as one sees it at the start. */
        private void dot(Batch batch, float x, float z, float wide) {
            float scale = (getWidth() - 10f) / size;
            float px = getX() + getWidth() - 5f - (x - lowX) * scale;
            float py = getY() + 5f + (z - lowZ) * scale;
            dot.draw(batch, px - wide / 2f, py - wide / 2f, wide, wide);
        }
    }
}
