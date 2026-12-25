package dev.ember3d.camera;

import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.Phase;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.World;
import dev.ember3d.render.MaterialParams;
import dev.ember3d.render.Model;
import dev.ember3d.render.RenderView;
import dev.ember3d.render.Renderer;
import java.util.Objects;

/**
 * Gives the glasses of {@link ViewSight}s what they show (F3-163), in {@code LATE}: add it after the
 * {@link ViewModelSystem}. The scope's picture is one {@link RenderView}, which is drawn only while a visible scope is
 * aimed; {@link #scope()} has it, for a game that wants simpler shadows or fewer layers in it. Call {@link #close} when the
 * scene ends.
 */
@PublicApi
public final class ViewSightSystem extends EntitySystem {

    /** The picture's texture, for materials. */
    public static final String PICTURE = "texture.ember-scope";

    private final Renderer renderer;
    private final ViewModelSystem models;
    private final PerspectiveCamera through = new PerspectiveCamera();
    private final Vector3 from = new Vector3();
    private final Vector3 way = new Vector3();
    private RenderView scope;
    private int pixels;
    private boolean used;

    public ViewSightSystem(World world, Renderer renderer, ViewModelSystem models) {
        super(Phase.LATE, world.family(ViewSight.class, ViewModel.class));
        this.renderer = Objects.requireNonNull(renderer, "renderer");
        this.models = Objects.requireNonNull(models, "models");
    }

    /** The view with the scope's picture, or null before one was aimed. */
    public RenderView scope() {
        return scope;
    }

    @Override
    protected void begin() {
        used = false;
    }

    @Override
    protected void end() {
        if (scope != null && scope.isEnabled() != used) {
            scope.setEnabled(used);
        }
    }

    @Override
    protected void process(int entity, float delta) {
        ViewSight s = world().get(entity, ViewSight.class);
        models.aim(entity, from, way);
        Model model = world().get(entity, Model.class);
        if (s.kind == ViewSight.Kind.IRON || model != null && !model.visible) {
            return;
        }
        MaterialParams params = world().get(entity, MaterialParams.class);
        if (params == null) {
            params = world().add(entity, new MaterialParams());
        }
        if (s.kind == ViewSight.Kind.DOT) {
            params.set("at", s.x, s.y);
            return;
        }
        ViewModel m = world().get(entity, ViewModel.class);
        float on = MathUtils.clamp((m.aimed - s.from) / Math.max(0.01f, 1f - s.from), 0f, 1f);
        if (on > 0f && !used) {
            used = true;
            look(s);
        }
        params.set("on", scope == null ? 0f : on);
        params.set("eye", (s.x - 0.5f) * 4f, (s.y - 0.5f) * 4f);
        if (scope != null) {
            params.setTexture("picture", PICTURE);
        }
    }

    private void look(ViewSight s) {
        PerspectiveCamera main = renderer.camera();
        int size = MathUtils.clamp(s.pixels, 64, 4096);
        if (scope == null) {
            scope = renderer.views().add(through);
            scope.setClearColor(0.5f, 0.6f, 0.7f, 1f);
        }
        if (pixels != size) {
            pixels = size;
            scope.setTexture(PICTURE, size, size);
        }
        if (renderer.nearLayer() >= 0) {
            scope.setLayers(~(1 << renderer.nearLayer()));
        }
        through.near = main.near;
        through.far = main.far;
        through.position.set(from);
        through.up.set(main.up);
        through.direction.set(way);
        through.fieldOfView = fieldOfView(s.radius / Math.max(0.01f, s.eyeDistance), s.zoom,
                renderer.nearLayer() < 0 ? main.fieldOfView : renderer.nearFieldOfView(), main.fieldOfView);
        through.update();
    }

    /** Of the picture, so that things in the glass are {@code zoom} times as large as beside it. */
    static float fieldOfView(float glass, float zoom, float near, float main) {
        double share = glass / Math.tan(Math.toRadians(near) / 2.0);   // of half the screen's height
        double beside = share * Math.tan(Math.toRadians(main) / 2.0);
        return (float) Math.toDegrees(2.0 * Math.atan(beside / Math.max(0.1f, zoom)));
    }

    /** Takes the scope's view away. */
    public void close() {
        if (scope != null) {
            scope.remove();
            scope = null;
            pixels = 0;
        }
    }
}
