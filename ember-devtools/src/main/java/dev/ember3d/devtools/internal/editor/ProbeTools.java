package dev.ember3d.devtools.internal.editor;

import com.badlogic.gdx.graphics.g3d.Material;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.JsonReader;
import dev.ember3d.assets.Assets;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.render.Model;
import dev.ember3d.render.ReflectionProbe;
import dev.ember3d.render.Renderer;
import net.mgsx.gltf.scene3d.attributes.PBRFloatAttribute;
import net.mgsx.gltf.scene3d.scene.SceneAsset;

/** What the editor has for a {@link ReflectionProbe} (F3-154): a chrome ball in its middle, and its picture as a file. */
final class ProbeTools {

    static final String FOLDER = "probes/";
    static final String END = ".probe.hdr";
    private static final String BALL = "editor.chrome";
    private static final String CHROME = "editor.chrome.material";
    private static final float BALL_SIZE = 0.8f;

    private final Assets assets;
    private final Renderer renderer;
    /** Whether the ball is to be there. */
    boolean showsBall = true;
    private int ball = World.NONE;
    private final Vector3 at = new Vector3();

    ProbeTools(Assets assets, Renderer renderer) {
        this.assets = assets;
        this.renderer = renderer;
    }

    static boolean isProbe(World world, int entity) {
        return entity != World.NONE && world.has(entity, ReflectionProbe.class) && world.has(entity, Transform.class);
    }

    /** Whether an asset is a picture that the editor took of a probe. */
    static boolean isPicture(Assets assets, String id) {
        return assets.contains(id) && "binary".equals(assets.type(id)) && assets.path(id).endsWith(END);
    }

    /** {@code maps/yard.map.json}'s {@code hall 1} is {@code yard-hall-1}. */
    static String name(String map, String object) {
        return (map + "-" + object).toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9]+", "-");
    }

    /** Keeps the ball in the middle of the selected probe, and away without one. */
    void follow(World world, int entity) {
        if (!showsBall || !isProbe(world, entity)) {
            clear(world);
            return;
        }
        if (ball == World.NONE) {
            ball = world.create();
            world.add(ball, new Transform());
            world.add(ball, chrome());
        }
        world.transforms().getWorldPosition(entity, at);
        Transform t = world.get(ball, Transform.class);
        t.scale.set(BALL_SIZE, BALL_SIZE, BALL_SIZE);
        t.teleport(at.x, at.y - BALL_SIZE * 0.5f, at.z);   // it stands on its lowest point
    }

    void clear(World world) {
        if (ball != World.NONE) {
            world.destroy(ball);
            ball = World.NONE;
        }
    }

    boolean isBall(int entity) {
        return entity != World.NONE && entity == ball;
    }

    /** The picture of a probe as a file, without the ball in it; null when none can be taken. */
    byte[] picture(World world, int entity) {
        clear(world);
        return isProbe(world, entity) ? renderer.probePicture(world, entity) : null;
    }

    private Model chrome() {
        if (!assets.contains(BALL)) {
            assets.createModel(BALL, MaterialEditor.ball(48, 24));
            for (Material m : assets.get(BALL, SceneAsset.class).scene.model.materials) {
                m.set(PBRFloatAttribute.createMetallic(1f), PBRFloatAttribute.createRoughness(0f));
            }
            assets.createMaterial(CHROME, new JsonReader().parse("{ \"version\": 1, \"shader\": \"ember.pbr\" }"));
        }
        Model model = new Model(BALL);
        model.material = CHROME;
        return model;
    }
}
