package dev.ember3d.particles.internal;

import com.badlogic.gdx.graphics.Camera;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.particles.EffectPreview;
import dev.ember3d.render.internal.BillboardSource;

/** What tools do with effects (F3-122). */
final class Preview implements EffectPreview {

    private final EffectLibrary library;
    private final EffectPool effects;
    private final RibbonPool ribbons;
    private float[] written = new float[0];

    Preview(EffectLibrary library, EffectPool effects, RibbonPool ribbons) {
        this.library = library;
        this.effects = effects;
        this.ribbons = ribbons;
    }

    @Override
    public void show(String id, boolean trail, JsonValue content) {
        library.show(id, trail, content);
    }

    @Override
    public void pace(float speed) {
        effects.pace = ribbons.pace = Math.max(0f, speed);
    }

    @Override
    public void advance(float seconds) {
        float before = effects.pace;
        pace(1f);
        effects.update(seconds);
        ribbons.update(seconds);
        pace(before);
    }

    @Override
    public int corners(float[] out, Camera camera) {
        int n = corners(effects, out, 0, camera);
        return corners(ribbons, out, n, camera);
    }

    private int corners(BillboardSource source, float[] out, int n, Camera camera) {
        int room = source.capacity() * 4 * BillboardSource.VERTEX_FLOATS;
        if (written.length < room) {
            written = new float[room];
        }
        int quads = source.write(written, camera);
        for (int q = 0; q < quads && (n + 1) * 12 <= out.length; q++, n++) {
            for (int c = 0; c < 4; c++) {
                System.arraycopy(written, (q * 4 + c) * BillboardSource.VERTEX_FLOATS, out, n * 12 + c * 3, 3);
            }
        }
        return n;
    }

    @Override
    public Cost cost() {
        return new Cost(effects.count(), ribbons.living(), draws(effects) + draws(ribbons),
                (effects.nanos() + ribbons.nanos()) / 1e6f);
    }

    private static int draws(BillboardSource source) {
        int out = 0;
        for (int g = 0; g < source.groups(); g++) {
            out += source.groupCount(g) > 0 ? 1 : 0;
        }
        return out;
    }
}
