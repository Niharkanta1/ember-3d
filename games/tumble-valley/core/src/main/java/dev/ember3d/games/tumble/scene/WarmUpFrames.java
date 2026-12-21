package dev.ember3d.games.tumble.scene;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.app.EngineContext;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.games.tumble.enemy.GateBarriers;
import dev.ember3d.games.tumble.world.ValleyWorld;
import dev.ember3d.render.InstanceRecord;
import dev.ember3d.render.Model;
import dev.ember3d.render.ModelInstances;
import dev.ember3d.ui.Ui;

/**
 * Draws one of everything that appears later in the game, for a few frames behind the loading screen (F3-094): every
 * prefab, breaking pieces, a gate's barrier, water, grass, trees and an explosion's particles, set out around the
 * salvager in the camera's view, with the game's time stopped. What a frame meets for the first time is read, compiled
 * and uploaded then, which took two frames of up to 33 ms when the Foreman came on desktop and about 70 ms on the phone.
 * {@code Materials.warmUp} alone compiles no instanced, particle or grass shader.
 *
 * <pre>{@code
 * WarmUpFrames warm = new WarmUpFrames(context, ui, world, at);   // when all else is made
 * if (warm.frame()) { ... }                                       // each frame until true: then all of it is gone
 * }</pre>
 */
final class WarmUpFrames {

    /** Frames drawn: one compiles, the next shows that nothing is left to do. */
    private static final int FRAMES = 2;
    private static final String PREFABS = "prefab.";
    private static final String PLAYER = "prefab.player";
    private static final String TREES = "model.tree-";
    private static final String GRASS_MODEL = "model.tuft-short";
    private static final String GRASS_MATERIAL = "material.grass";
    private static final String WATER_MATERIAL = "material.water";
    private static final String BLAST = "effect.blast";
    /** The models and material of the pieces props and the Foreman break into (prefabs chip, plank and stave). */
    private static final String[] PIECE_MODELS = {"model.box", "model.barrel"};
    private static final String PIECE_MATERIAL = "material.debris";
    /** Things in a row of the square they are set out in, and how far apart, metres: within the camera's view. */
    private static final int ROW = 8;
    private static final float APART = 0.8f;

    private final EngineContext context;
    private final World world;
    private final Vector3 middle;
    private final IntArray things = new IntArray();
    private final Table cover = new Table();
    private int left = FRAMES + 1;
    private int set;

    /** Sets everything out around {@code middle}, covers the screen and stops the game's time. */
    WarmUpFrames(EngineContext context, Ui ui, World world, Vector3 middle) {
        this.context = context;
        this.world = world;
        this.middle = new Vector3(middle);
        cover.setFillParent(true);
        cover.setBackground(ui.skin().newDrawable("white", 0f, 0f, 0f, 1f));
        cover.add(new Label("Into the valley...", ui.skin(), "title"));
        ui.stage().addActor(cover);
        context.time().setPaused(true);   // no physics step makes their bodies, and no system acts on them
        String ground = groundModel();
        for (String id : context.assets().ids()) {
            if (id.startsWith(PREFABS) && !id.equals(PLAYER)) {
                Vector3 p = next();
                things.add(context.prefabs().spawn(world, id, p.x, p.y, p.z));
            } else if (id.startsWith(TREES)) {
                model(id, null).instanced = true;
            }
        }
        for (String piece : PIECE_MODELS) {
            model(piece, PIECE_MATERIAL);
        }
        model(PIECE_MODELS[0], GateBarriers.MATERIAL);
        if (ground != null) {
            model(ground, WATER_MATERIAL);   // its vertices are laid out as a water surface's
        }
        grass();
        context.renderer().materials().warmUp(world);
    }

    /** Each frame; true once, when everything is drawn and taken away again. */
    boolean frame() {
        left--;
        if (left > 0) {
            context.particles().burst(BLAST, middle.x, middle.y + 1f, middle.z, 0f, 1f, 0f);
            return false;
        }
        for (int i = 0; i < things.size; i++) {
            if (world.isAlive(things.get(i))) {
                world.destroy(things.get(i));
            }
        }
        context.particles().clear();
        cover.remove();
        context.time().setPaused(false);
        return true;
    }

    private Vector3 next() {
        float x = (set % ROW - (ROW - 1) / 2f) * APART;
        float z = (set / ROW - (ROW - 1) / 2f) * APART;
        set++;
        return new Vector3(middle.x + x, middle.y + 0.5f, middle.z + z);
    }

    private Model model(String asset, String material) {
        int entity = world.create();
        world.add(entity, new Transform()).teleport(next());
        Model model = world.add(entity, new Model(asset));
        model.material = material;
        things.add(entity);
        return model;
    }

    private void grass() {
        int entity = world.create();
        world.add(entity, new Transform()).teleport(next());
        ModelInstances grass = world.add(entity, new ModelInstances());
        grass.model = GRASS_MODEL;
        grass.material = GRASS_MATERIAL;
        InstanceRecord.put(grass.records(1), 0, 0f, 0f, 0f, 1f, 0f, 0, 0f);
        grass.changed();   // without bounds it is never culled
        things.add(entity);
    }

    /** The model of an area made already, or null. */
    private String groundModel() {
        IntArray models = world.family(Model.class).entities();
        for (int i = 0; i < models.size; i++) {
            Model m = world.get(models.get(i), Model.class);
            if (ValleyWorld.GROUND_MATERIAL.equals(m.material)) {
                return m.asset;
            }
        }
        return null;
    }
}
