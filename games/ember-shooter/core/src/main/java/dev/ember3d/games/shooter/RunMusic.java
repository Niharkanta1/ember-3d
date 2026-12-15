package dev.ember3d.games.shooter;

import dev.ember3d.audio.Audio;

/** The run's music (F3-051): exploring, a fight or the Warden, crossfaded when that changes. */
final class RunMusic {

    static final String TITLE = "music.title";
    static final String EXPLORE = "music.explore";
    static final String FIGHT = "music.fight";
    static final String BOSS = "music.boss";
    /** Into a fight quickly, out of it slowly. */
    static final float FADE_IN = 0.6f;
    static final float FADE_OUT = 2.5f;

    private String playing;

    static String track(boolean fighting, boolean warden) {
        return !fighting ? EXPLORE : warden ? BOSS : FIGHT;
    }

    void update(Audio audio, boolean fighting, boolean warden) {
        String track = track(fighting, warden);
        if (!track.equals(playing)) {
            playing = track;
            audio.playMusic(track, fighting ? FADE_IN : FADE_OUT);
        }
    }
}
