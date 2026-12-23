package dev.ember3d.kit.selection;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.camera.CameraGround;
import dev.ember3d.core.Phase;
import dev.ember3d.core.PublicApi;
import dev.ember3d.core.Time;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.render.Model;
import java.util.Objects;

/**
 * A ring under each selected unit, and one that shrinks where the last order went (F3-145). The ring is a model of the
 * game's: flat, 1 m across, its middle at the origin. All of them are one instanced draw call; with {@code tinted} in
 * their material they take on the colours here.
 */
@PublicApi
public final class SelectionRings extends EntitySystem {

    /** Seconds that the mark of an order is seen. */
    public float markSeconds = 0.5f;
    public final Color own = new Color(0.35f, 1f, 0.4f, 1f);
    public final Color order = new Color(1f, 0.9f, 0.3f, 1f);
    public final Color enemy = new Color(1f, 0.3f, 0.25f, 1f);

    private final Selection selection;
    private final SelectionControls controls;
    private final Time time;
    private final String asset;
    private final String material;
    private final Array<Model> rings = new Array<>();
    private final Array<Transform> places = new Array<>();
    private final Vector3 at = new Vector3();
    private CameraGround ground;
    private Order marked;
    private float markLeft;

    /**
     * @param controls whose orders are marked; null for none
     * @param asset a flat ring 1 m across
     * @param material one that takes a tint; null for the ring's own
     */
    public SelectionRings(World world, Selection selection, SelectionControls controls, Time time, String asset,
            String material) {
        super(Phase.LATE, world.family(Selectable.class));   // it asks the selection, not the family
        this.selection = Objects.requireNonNull(selection, "selection");
        this.controls = controls;
        this.time = Objects.requireNonNull(time, "time");
        this.asset = Objects.requireNonNull(asset, "asset");
        this.material = material;
    }

    /** For the height of the marks; null for 0. */
    public SelectionRings setGround(CameraGround ground) {
        this.ground = ground;
        return this;
    }

    @Override
    public boolean runsWhenPaused() {
        return true;
    }

    @Override
    protected void begin() {
        IntArray units = selection.units();
        int used = 0;
        for (int i = 0; i < units.size; i++) {
            int e = units.get(i);
            world().transforms().getInterpolatedWorldPosition(e, time.alpha(), at);
            show(used++, at, world().get(e, Selectable.class).radius * 2.5f, own);
        }
        if (controls != null && controls.lastOrder() != marked) {
            marked = controls.lastOrder();
            markLeft = markSeconds;
        }
        if (markLeft > 0f && marked != null) {
            markLeft -= time.unscaledDelta();
            int target = controls.lastTarget();
            boolean live = target != World.NONE && world().isAlive(target) && world().has(target, Selectable.class);
            float size = 1.2f;
            if (live) {
                world().transforms().getInterpolatedWorldPosition(target, time.alpha(), at);
                size = world().get(target, Selectable.class).radius * 2.8f;
            } else {
                at.set(marked.x(), ground == null ? 0f : ground.heightAt(marked.x(), marked.z()), marked.z());
            }
            boolean fight = marked.is(Order.ATTACK) || marked.is(Order.ATTACK_MOVE);
            show(used++, at, size * (0.4f + 0.6f * Math.max(0f, markLeft / markSeconds)), fight ? enemy : order);
        }
        for (int i = used; i < rings.size; i++) {
            rings.get(i).visible = false;
        }
    }

    private void show(int index, Vector3 where, float size, Color color) {
        if (index == rings.size) {
            int e = world().create();
            places.add(world().add(e, new Transform()));   // kept, as they are attached only after this system
            Model m = world().add(e, new Model(asset));
            m.material = material;
            m.instanced = true;
            rings.add(m);
        }
        Model m = rings.get(index);
        m.visible = true;
        m.tint.set(color);
        Transform t = places.get(index);
        t.scale.set(size, 1f, size);
        t.teleport(where.x, where.y + 0.06f, where.z);
    }

    @Override
    protected void process(int entity, float delta) {
    }
}
