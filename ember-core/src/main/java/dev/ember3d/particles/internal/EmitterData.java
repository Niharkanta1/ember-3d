package dev.ember3d.particles.internal;

import com.badlogic.gdx.graphics.Color;
import dev.ember3d.particles.ParticleEffect;
import dev.ember3d.render.DecalStyle;

/** One emitter of an effect as its file says it (F3-120); not changed once it is read. */
final class EmitterData {

    enum Shape { POINT, BALL, HALF_BALL, CONE, BOX, RING, LINE, MODEL }

    enum Draw { FACING, STRETCHED, FLAT, UPRIGHT, MODEL, NONE }

    enum Hit { BOUNCE, STICK, DIE }

    /** What happens at a particle's birth, hit or death. */
    static final class Event {
        String start;             // another emitter of the effect
        int emitter = -1;         // its number
        DecalStyle decal;
        String sound;
        float volume = 1f;
        float chance = 1f;
    }

    String name = "";
    boolean onlyByEvent;
    // when
    float delay;
    float length = 1f;
    boolean loop;
    float rate;
    Curve rateOver;               // over the emitter's length, or null
    float perMetre;
    /** For each burst: its time, the least and the most particles. */
    float[] bursts = new float[0];
    int max;
    boolean withSource;
    float inherit;
    // where from
    Shape shape = Shape.POINT;
    float radius = 0.5f;
    float angle = 25f;
    float sizeX = 1f;
    float sizeY = 1f;
    float sizeZ = 1f;
    float long1 = 1f;
    float wide;
    boolean edge;
    float spread;
    String shapeModel;
    final float[] offset = new float[3];
    /** Turns the shape's up to the emitter's direction: 9 numbers, row by row, or null. */
    float[] turned;
    // over a life
    float minLife = 0.5f;
    float maxLife = 1f;
    float minSpeed = 1f;
    float maxSpeed = 1f;
    Curve speed;                  // times the start speed, or null
    float minSize = 1f;
    float maxSize = 1f;
    Curve size = Curve.of(0.2f);  // times the size between the two
    float minTurn;
    float maxTurn = 360f;
    float minSpin;
    float maxSpin;
    Curve spin;
    Curve color = Curve.of(Color.WHITE, Color.WHITE);
    Curve color2;                 // each particle is somewhere between both
    // forces
    float gravity;
    float drag;
    float wind;
    float wander;
    float turbulence;
    float turbulenceScale = 2f;
    float turbulenceSpeed = 1f;
    float swirl;                  // degrees a second
    float swirlX;
    float swirlY = 1f;
    float swirlZ;
    float pull;
    final float[] pullTo = new float[3];
    float pullEnd;
    float floor = Float.NEGATIVE_INFINITY;
    // what is hit
    String collide;
    float plane;
    Hit onHit = Hit.BOUNCE;
    float bounce = 0.4f;
    float friction = 0.2f;
    float thick = 0.02f;
    int hits = Integer.MAX_VALUE;
    Event birth;
    Event hit;
    Event death;
    // how it looks
    Draw draw = Draw.FACING;
    String texture;
    boolean additive = true;
    float stretch = 0.05f;
    float soft;
    boolean sort;
    float lit;
    int columns = 1;
    int rows = 1;
    int frames = 1;
    boolean randomFrame;
    float framesPerSecond;        // 0 plays the sheet once over a life
    String model;
    String material;
    /** What each particle leaves behind (F3-121): a trail of the file's own, or one by name. */
    TrailData trail;
    String trailName;
    // its light
    float lightRange;
    float lightIntensity;
    float lightFlicker;
    final Color lightColor = new Color(Color.WHITE);

    /** How many live at once when nothing holds them back. */
    int typical() {
        float most = rate * (rateOver == null ? 1f : rateOver.highest()) * maxLife;
        for (int i = 0; i < bursts.length; i += 3) {
            most += bursts[i + 2] * (loop && length > 0f ? (float) Math.ceil(maxLife / length) : 1f);
        }
        return (int) Math.ceil(most);
    }

    /** An effect of version 1, or one that a game defined, as an emitter that bursts once. */
    static EmitterData of(ParticleEffect e) {
        EmitterData out = new EmitterData();
        out.name = "burst";
        out.length = 0f;
        out.bursts = new float[] {0f, e.count, e.count};
        out.max = Math.max(1, e.count);
        out.spread = e.spread;
        out.minLife = e.minLifetime;
        out.maxLife = e.maxLifetime;
        out.minSpeed = e.minSpeed;
        out.maxSpeed = e.maxSpeed;
        out.size = Curve.of(java.util.List.of(new float[] {0f, e.startSize}, new float[] {1f, e.endSize}));
        out.maxTurn = e.randomRotation ? 360f : 0f;
        out.minSpin = e.minSpin;
        out.maxSpin = e.maxSpin;
        out.color = Curve.of(e.startColor, e.endColor);
        if (e.fadeIn > 0f) {
            out.color.times(3, Curve.of(java.util.List.of(new float[] {0f, 0f}, new float[] {e.fadeIn, 1f},
                    new float[] {1f, 1f})));
        }
        out.gravity = e.gravity;
        out.drag = e.drag;
        out.wind = e.windShare;
        out.wander = e.wander;
        out.floor = e.floor;
        out.texture = e.texture;
        out.additive = e.additive;
        out.stretch = e.stretch;
        out.draw = e.stretch > 0f ? Draw.STRETCHED : Draw.FACING;
        return out;
    }
}
