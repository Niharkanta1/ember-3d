package dev.ember3d.particles.internal;

import dev.ember3d.particles.ParticleEffect;

/** A whole effect as its file says it (F3-120). */
final class EffectData {

    final EmitterData[] emitters;
    int priority;
    float maxDistance = Float.MAX_VALUE;

    EffectData(EmitterData... emitters) {
        this.emitters = emitters;
    }

    static EffectData of(ParticleEffect effect) {
        return new EffectData(EmitterData.of(effect));
    }

    /** Whether it goes on until it is stopped. */
    boolean loops() {
        for (EmitterData e : emitters) {
            if (e.loop && !e.onlyByEvent) {
                return true;
            }
        }
        return false;
    }
}
