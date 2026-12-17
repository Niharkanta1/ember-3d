package dev.ember3d.render.internal;

/**
 * Takes what an environment says about the air (F3-074), once a frame: {@link #beginAir}, every effect, {@link #endAir}
 * and the wind. {@code ember.particles} fulfils it and {@code ember.app} joins the two, because {@code ember.render}
 * does not know particles.
 */
public interface AirSink {

    void beginAir();

    /**
     * @param effect its name
     * @param amount how many particles, already blended
     * @param box width, height and depth in metres
     * @param direction the way they fly
     */
    void air(String effect, float amount, float[] box, float[] direction);

    /** What was not named since {@link #beginAir} is gone. */
    void endAir();

    /**
     * The wind in metres per second along X and Z, and the share of it that gusts change; {@code has} is false when
     * the environment says nothing about wind.
     */
    void wind(boolean has, float x, float z, float gusts);
}
