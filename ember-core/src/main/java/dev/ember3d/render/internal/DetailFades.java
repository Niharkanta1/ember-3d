package dev.ember3d.render.internal;

import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.IntMap;
import dev.ember3d.render.DetailLevels;

/** The changes between {@link DetailLevels} that are under way (F3-159), and the models of the levels. */
final class DetailFades {

    /** What one entity shows. */
    static final class State {
        int entity;
        /** The level before {@link DetailLevels#level}, while {@link #share} is below 1. */
        int from;
        /** How much of the new level is there, 0 to 1. */
        float share = 1f;
        private int frame = Integer.MIN_VALUE;
        /** The models of the levels for an entity that is drawn by itself; 0 is not used. */
        final WorldPass.Drawn[] models = new WorldPass.Drawn[DetailChoice.GONE];
        /** The entity's own model that they were made beside, and the state of the assets then. */
        WorldPass.Drawn owner;
        int stamp;

        /** The share that is drawn: a change never begins with nothing, which stands for no change. */
        float shown() {
            return Math.max(0.01f, share);
        }

        boolean changing() {
            return share < 1f;
        }
    }

    private final IntMap<State> byEntity = new IntMap<>();
    private final Array<State> all = new Array<>(false, 64);
    private int frame;

    void beginFrame() {
        frame++;
    }

    /** What the entity shows, as it was left in this frame; null before the first {@link #choose}. */
    State get(int entity) {
        return byEntity.get(entity);
    }

    /**
     * Chooses the entity's level for a model that takes {@code share} of the screen's height. The first time it is seen
     * it has its level at once.
     */
    State choose(int entity, DetailLevels d, float share, float delta) {
        State s = byEntity.get(entity);
        if (s == null) {
            s = new State();
            s.entity = entity;
            byEntity.put(entity, s);
            all.add(s);
        }
        if (s.frame == frame) {
            return s;
        }
        boolean known = s.frame == frame - 1;
        s.frame = frame;
        int before = d.level;
        d.level = DetailChoice.level(d, share);
        if (!known || !(d.blend > 0f)) {
            s.share = 1f;
        } else if (d.level == before) {
            s.share = Math.min(1f, s.share + delta / d.blend);
        } else if (s.changing() && d.level == s.from) {   // back again
            s.from = before;
            s.share = 1f - s.share;
        } else {
            s.from = before;
            s.share = 0f;
        }
        return s;
    }

    /** Forgets the entities that were not asked about in this frame. */
    void endFrame() {
        for (int i = all.size - 1; i >= 0; i--) {
            if (all.get(i).frame != frame) {
                byEntity.remove(all.get(i).entity);
                all.removeIndex(i);
            }
        }
    }

    void clear() {
        byEntity.clear();
        all.clear();
    }
}
