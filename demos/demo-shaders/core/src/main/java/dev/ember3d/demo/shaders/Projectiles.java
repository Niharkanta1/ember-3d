package dev.ember3d.demo.shaders;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.math.MathUtils;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.audio.Audio;
import dev.ember3d.audio.SoundEmitter;
import dev.ember3d.particles.ParticleEffect;
import dev.ember3d.particles.ParticleEmitter;
import dev.ember3d.particles.Particles;
import dev.ember3d.render.DecalStyle;
import dev.ember3d.render.Decals;
import dev.ember3d.render.Model;

/**
 * Instancing and decals (F3-018): {@link #COUNT} glowing bolts, all {@link Model#instanced}, fly in arcs from the sea
 * onto the island; where one in {@link #SCORCH_EVERY} lands it leaves a scorch decal that fades after {@link #SCORCH_SECONDS} and flies again.
 * Particles (F3-031): every landing throws stretched sparks, one in {@link #SMOKE_EVERY} a puff of smoke, and a
 * smouldering crater ({@link ParticleEmitter}) smokes steadily. Positional sound (F3-032): each landing is heard
 * where it lands, and the crater crackles ({@link SoundEmitter}). Key 9 hides them (and stops new scorch marks,
 * particles and sounds).
 */
final class Projectiles {

    static final int COUNT = 300;
    static final String MODEL = "model.rock";
    static final String MATERIAL = "material.bolt";
    static final String SCORCH = "texture.scorch";
    static final float SCALE = 0.35f;
    /** One bolt in this many leaves a scorch mark, so the island is not covered. */
    static final int SCORCH_EVERY = 4;
    static final float SCORCH_SECONDS = 8f;
    static final float SCORCH_FADE = 2f;
    /** Half the island's side, less a margin: where bolts land. */
    static final float LAND = 10.5f;
    static final float START_RADIUS = 20f;
    static final float MIN_FLIGHT = 2.5f;
    static final float MAX_FLIGHT = 4.5f;
    static final float ARC_HEIGHT = 6f;
    /** Particle effects (F3-031), defined in {@link #enter}. */
    static final String SPARKS = "sparks";
    static final String SMOKE = "smoke";
    /** Mono sounds (F3-032): a landing, and the crater's crackle. */
    static final String IMPACT_SOUND = "sfx.impact";
    static final String FIRE_SOUND = "sfx.fire";
    /** One landing in this many is heard (300 bolts land about a hundred times a second). */
    static final int SOUND_EVERY = 20;
    /** One landing in this many also puffs smoke. */
    static final int SMOKE_EVERY = 3;

    private final Transform[] transforms = new Transform[COUNT];
    private final Model[] models = new Model[COUNT];
    /** Per bolt: start x, z, landing x, z, flight seconds, seconds flown. */
    private final float[] flights = new float[COUNT * 6];
    private final DecalStyle scorch = new DecalStyle(SCORCH).setSize(1.1f).setLifetime(SCORCH_SECONDS, SCORCH_FADE);
    private boolean visible = true;
    private ParticleEmitter crater;
    private SoundEmitter crackle;

    void enter(World world, Particles particles, Audio audio) {
        ParticleEffect sparks = new ParticleEffect()
                .setColors(new Color(1f, 0.85f, 0.4f, 1f), new Color(1f, 0.25f, 0.05f, 0f))
                .setSizes(0.12f, 0.04f).setSpeed(3f, 8f).setLifetime(0.25f, 0.5f);
        sparks.count = 10;
        sparks.spread = 70f;
        sparks.gravity = 12f;
        sparks.stretch = 0.035f;
        particles.define(SPARKS, sparks);
        ParticleEffect smoke = new ParticleEffect()
                .setColors(new Color(0.35f, 0.33f, 0.3f, 0.55f), new Color(0.25f, 0.25f, 0.25f, 0f))
                .setSizes(0.5f, 1.6f).setSpeed(0.4f, 1.2f).setLifetime(1.2f, 2f);
        smoke.additive = false;
        smoke.count = 3;
        smoke.spread = 35f;
        smoke.drag = 0.6f;
        smoke.minSpin = -30f;
        smoke.maxSpin = 30f;
        particles.define(SMOKE, smoke);
        int smoulder = world.create();
        world.setName(smoulder, "crater");
        world.add(smoulder, new Transform()).teleport(-6f, 0f, 5f);
        crater = world.add(smoulder, new ParticleEmitter());
        crater.effect = SMOKE;
        crater.rate = 8f;
        crater.offsetY = 0.2f;
        crackle = world.add(smoulder, new SoundEmitter());   // F3-032: heard from where it burns
        crackle.sound = FIRE_SOUND;
        crackle.volume = 0.7f;
        audio.setDistances(FIRE_SOUND, 2f, 16f);
        audio.setDistances(IMPACT_SOUND, 3f, 28f);

        for (int i = 0; i < COUNT; i++) {
            int bolt = world.create();
            transforms[i] = new Transform();
            transforms[i].scale.set(SCALE, SCALE, SCALE);
            world.add(bolt, transforms[i]);
            Model model = new Model(MODEL);
            model.material = MATERIAL;
            model.instanced = true;
            world.add(bolt, model);
            models[i] = model;
            launch(i);
            flights[i * 6 + 5] = MathUtils.random(flights[i * 6 + 4]);   // spread out at the start
        }
    }

    void update(float delta, Decals decals, Particles particles, Audio audio, boolean toggle) {
        if (toggle) {
            visible = !visible;
            crater.active = visible;
            crackle.playing = visible;
            for (Model m : models) {
                m.visible = visible;
            }
        }
        for (int i = 0; i < COUNT; i++) {
            int f = i * 6;
            flights[f + 5] += delta;
            float t = flights[f + 5] / flights[f + 4];
            if (t >= 1f) {
                if (visible && i % SCORCH_EVERY == 0) {
                    decals.spawn(scorch, flights[f + 2], 0f, flights[f + 3], 0f, 1f, 0f, MathUtils.random(360f));
                }
                if (visible) {
                    particles.burst(SPARKS, flights[f + 2], 0.05f, flights[f + 3], 0f, 1f, 0f);
                    if (i % SMOKE_EVERY == 0) {
                        particles.burst(SMOKE, flights[f + 2], 0.2f, flights[f + 3], 0f, 1f, 0f);
                    }
                    if (i % SOUND_EVERY == 0) {
                        audio.playAt(IMPACT_SOUND, flights[f + 2], 0f, flights[f + 3], 0.5f,
                                MathUtils.random(0.85f, 1.15f));
                    }
                }
                launch(i);
                t = 0f;
            }
            float x = MathUtils.lerp(flights[f], flights[f + 2], t);
            float z = MathUtils.lerp(flights[f + 1], flights[f + 3], t);
            float y = 4f * ARC_HEIGHT * t * (1f - t) + SCALE * (1f - t);
            transforms[i].position.set(x, y, z);
        }
    }

    private void launch(int i) {
        int f = i * 6;
        float a = MathUtils.random(MathUtils.PI2);
        flights[f] = MathUtils.cos(a) * START_RADIUS;
        flights[f + 1] = MathUtils.sin(a) * START_RADIUS;
        flights[f + 2] = MathUtils.random(-LAND, LAND);
        flights[f + 3] = MathUtils.random(-LAND, LAND);
        flights[f + 4] = MathUtils.random(MIN_FLIGHT, MAX_FLIGHT);
        flights[f + 5] = 0f;
    }
}
