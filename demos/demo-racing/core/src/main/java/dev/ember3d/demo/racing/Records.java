package dev.ember3d.demo.racing;

import dev.ember3d.save.SaveData;

/** The best lap on each track and the last choices, in the game's settings. */
final class Records {

    private static final String BEST = "racing.best.";
    private final SaveData settings;

    Records(SaveData settings) {
        this.settings = settings;
    }

    /** Seconds, or 0 without one. */
    float best(String map) {
        return settings.getFloat(BEST + map, 0f);
    }

    /** True when it is the best so far. */
    boolean lap(String map, float seconds) {
        float best = best(map);
        if (seconds <= 0f || best > 0f && seconds >= best) {
            return false;
        }
        settings.set(BEST + map, seconds);
        return true;
    }

    /** @param touch the usual for the first time: with fingers the car goes by itself */
    Setup chosen(boolean touch) {
        String map = settings.getString("racing.map", Setup.HARBOUR);
        return new Setup(Setup.PASS.equals(map) ? map : Setup.HARBOUR, choice("racing.car", 0, 2, 0),
                choice("racing.laps", 1, 9, 3), choice("racing.skill", 0, 2, 1),
                settings.getBool("racing.autogas", touch));
    }

    private int choice(String key, int low, int high, int usual) {
        return Math.min(high, Math.max(low, settings.getInt(key, usual)));
    }

    void choose(Setup setup) {
        settings.set("racing.map", setup.map()).set("racing.car", setup.car()).set("racing.laps", setup.laps())
                .set("racing.skill", setup.skill()).set("racing.autogas", setup.autoGas());
    }
}
