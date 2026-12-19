package dev.ember3d.render;

import dev.ember3d.core.PublicApi;
import java.nio.ByteBuffer;

/**
 * Writes and reads the records of a {@link ModelInstances} (F3-080). The packed units are kept here, in one place:
 * <table>
 *   <caption>One record, {@value ModelInstances#RECORD_BYTES} bytes</caption>
 *   <tr><th>Bytes</th><th>Value</th><th>Packed as</th></tr>
 *   <tr><td>0–1</td><td>x</td><td>signed 16-bit, centimetres from the entity (±327.67 m)</td></tr>
 *   <tr><td>2–3</td><td>z</td><td>signed 16-bit, centimetres from the entity</td></tr>
 *   <tr><td>4–5</td><td>y</td><td>signed 16-bit, millimetres from the entity (±32.767 m)</td></tr>
 *   <tr><td>6–7</td><td>spare</td><td>0</td></tr>
 *   <tr><td>8</td><td>size</td><td>0.5 to 1.5 in 255 steps</td></tr>
 *   <tr><td>9</td><td>turn</td><td>256 steps of a full turn</td></tr>
 *   <tr><td>10</td><td>tint</td><td>0 to 7, an index into the material's palette</td></tr>
 *   <tr><td>11</td><td>sway</td><td>0 to 1 in 255 steps</td></tr>
 *   <tr><td>12–14</td><td>root colour</td><td>red, green, blue in 255 steps</td></tr>
 *   <tr><td>15</td><td>root colour set</td><td>255, or 0 for the tint's own, darker</td></tr>
 * </table>
 * In the shader the record arrives as {@code a_i_place} (x, z, y, spare), {@code a_i_look} (size, turn, tint, sway)
 * and {@code a_i_root} (the root colour, 0 to 1). Yaw 0 faces +Z.
 */
@PublicApi
public final class InstanceRecord {

    /** The most a copy may stand from its entity along X or Z, in metres. */
    public static final float MAX_ACROSS = 327.67f;
    /** The most a copy may stand above or below its entity, in metres. */
    public static final float MAX_UP = 32.767f;
    /** The number of tints in a palette. */
    public static final int TINTS = 8;

    private InstanceRecord() {
    }

    /**
     * Writes record {@code index}: a copy at (x, y, z) metres from the entity, {@code size} 0.5 to 1.5 (clamped),
     * turned by {@code turnDegrees}, with palette tint {@code tint} and {@code sway} 0 to 1 (clamped); the root colour
     * is the tint's own.
     *
     * @throws IllegalArgumentException if the position is out of range ({@link #MAX_ACROSS}, {@link #MAX_UP}) or the
     *     tint is not 0 to 7
     */
    public static void put(ByteBuffer to, int index, float x, float y, float z, float size, float turnDegrees,
            int tint, float sway) {
        if (!(Math.abs(x) <= MAX_ACROSS) || !(Math.abs(z) <= MAX_ACROSS) || !(Math.abs(y) <= MAX_UP)) {
            throw new IllegalArgumentException("A copy must stand within " + MAX_ACROSS + " m across and " + MAX_UP
                    + " m up or down of its entity (was " + x + ", " + y + ", " + z + ")");
        }
        if (tint < 0 || tint >= TINTS) {
            throw new IllegalArgumentException("A tint is 0 to " + (TINTS - 1) + " (was " + tint + ")");
        }
        int at = index * ModelInstances.RECORD_BYTES;
        to.putShort(at, (short) Math.round(x * 100f));
        to.putShort(at + 2, (short) Math.round(z * 100f));
        to.putShort(at + 4, (short) Math.round(y * 1000f));
        to.putShort(at + 6, (short) 0);
        to.put(at + 8, (byte) Math.round(Math.max(0f, Math.min(1f, size - 0.5f)) * 255f));
        to.put(at + 9, (byte) (Math.round(turnDegrees / 360f * 256f) & 255));
        to.put(at + 10, (byte) tint);
        to.put(at + 11, (byte) Math.round(Math.max(0f, Math.min(1f, sway)) * 255f));
        to.putInt(at + 12, 0);
    }

    /** Sets record {@code index}'s root colour (0 to 1 each, clamped): the colour of the ground under the copy. */
    public static void putRoot(ByteBuffer to, int index, float r, float g, float b) {
        int at = index * ModelInstances.RECORD_BYTES + 12;
        to.put(at, unit(r));
        to.put(at + 1, unit(g));
        to.put(at + 2, unit(b));
        to.put(at + 3, (byte) 255);
    }

    public static float x(ByteBuffer from, int index) {
        return from.getShort(index * ModelInstances.RECORD_BYTES) / 100f;
    }

    public static float z(ByteBuffer from, int index) {
        return from.getShort(index * ModelInstances.RECORD_BYTES + 2) / 100f;
    }

    public static float y(ByteBuffer from, int index) {
        return from.getShort(index * ModelInstances.RECORD_BYTES + 4) / 1000f;
    }

    public static float size(ByteBuffer from, int index) {
        return 0.5f + (from.get(index * ModelInstances.RECORD_BYTES + 8) & 255) / 255f;
    }

    public static float turnDegrees(ByteBuffer from, int index) {
        return (from.get(index * ModelInstances.RECORD_BYTES + 9) & 255) * 360f / 256f;
    }

    public static int tint(ByteBuffer from, int index) {
        return from.get(index * ModelInstances.RECORD_BYTES + 10) & 255;
    }

    public static float sway(ByteBuffer from, int index) {
        return (from.get(index * ModelInstances.RECORD_BYTES + 11) & 255) / 255f;
    }

    /** The root colour's red, green and blue, 0 to 1 each, into {@code out}; false if none was set. */
    public static boolean root(ByteBuffer from, int index, float[] out) {
        int at = index * ModelInstances.RECORD_BYTES + 12;
        for (int i = 0; i < 3; i++) {
            out[i] = (from.get(at + i) & 255) / 255f;
        }
        return (from.get(at + 3) & 255) == 255;
    }

    private static byte unit(float v) {
        return (byte) Math.round(Math.max(0f, Math.min(1f, v)) * 255f);
    }
}
