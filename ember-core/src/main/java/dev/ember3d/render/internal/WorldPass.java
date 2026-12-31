package dev.ember3d.render.internal;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Camera;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.graphics.g3d.ModelBatch;
import com.badlogic.gdx.graphics.g3d.Renderable;
import com.badlogic.gdx.graphics.g3d.RenderableProvider;
import com.badlogic.gdx.graphics.g3d.attributes.BlendingAttribute;
import com.badlogic.gdx.graphics.g3d.attributes.DepthTestAttribute;
import com.badlogic.gdx.graphics.g3d.attributes.IntAttribute;
import com.badlogic.gdx.graphics.g3d.model.Node;
import com.badlogic.gdx.graphics.g3d.model.NodePart;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.BoundingBox;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.Disposable;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.JsonValue;
import com.badlogic.gdx.utils.ObjectMap;
import com.badlogic.gdx.utils.ObjectSet;
import com.badlogic.gdx.utils.Pool;
import dev.ember3d.assets.Assets;
import dev.ember3d.assets.internal.BakedClips;
import dev.ember3d.assets.internal.ClipSet;
import dev.ember3d.core.Log;
import dev.ember3d.ecs.Family;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.render.DetailLevels;
import dev.ember3d.render.Material;
import dev.ember3d.render.MaterialParams;
import dev.ember3d.render.Lighting;
import dev.ember3d.render.Model;
import dev.ember3d.render.Outline;
import dev.ember3d.render.RenderFeature;
import dev.ember3d.render.RenderLook;
import dev.ember3d.render.SeeThroughWindow;
import java.util.Objects;
import net.mgsx.gltf.data.GLTF;
import net.mgsx.gltf.data.material.GLTFMaterial;
import net.mgsx.gltf.scene3d.lights.DirectionalShadowLight;
import net.mgsx.gltf.scene3d.shaders.PBRCommon;
import net.mgsx.gltf.scene3d.scene.Scene;
import net.mgsx.gltf.scene3d.scene.SceneAsset;
import net.mgsx.gltf.scene3d.scene.SceneManager;
import net.mgsx.gltf.scene3d.scene.SceneRenderableSorter;
import net.mgsx.gltf.scene3d.shaders.PBRShaderConfig;
import net.mgsx.gltf.scene3d.shaders.PBRShaderProvider;

/**
 * The world pass (F3-010, F3-011): draws every entity with {@link Transform} and {@link Model} of the current scene's
 * world through gdx-gltf, one scene instance per entity, at the entity's world matrix blended between fixed steps.
 * Each model part is drawn with an Ember3D shader and material, chosen when the instance is made (see {@link Model})
 * and again after a hot reload; the entity's {@link MaterialParams} are read every frame.
 *
 * <p>Lights come from the world's light components and {@link Lighting} (F3-013, {@link SceneLights}); each model gets
 * its own point and spot lights through its {@link ModelLights}, given to its renderables by the sorter. Created on
 * the first draw; needs a GL context.
 */
public final class WorldPass implements Disposable, ModelInstances.Resolver, BoneLookup {

    private static final Log LOG = Log.get("render");

    /** One model instance and how its parts are drawn. */
    static final class Drawn {
        final SceneAsset asset;
        Scene scene;
        /** {@code Model.material} when the parts were resolved. */
        String material;
        /** The library stamp when the parts were resolved; MIN_VALUE before the first time. */
        int stamp = Integer.MIN_VALUE;
        /** A material or shader could not be resolved (release builds): not drawn until something changes. */
        boolean broken;
        /** A part's shader reads the scene depth (F3-016). */
        boolean readsSceneDepth;
        final Array<EmberMaterialAttribute> parts = new Array<>(false, 4);
        final Array<com.badlogic.gdx.graphics.g3d.Material> partMaterials = new Array<>(false, 4);
        /** The model's own point and spot lights, and its bounding sphere. */
        final ModelLights lights;
        /** The outline pass's material (F3-015): made at the first outline, re-resolved when the library changes. */
        com.badlogic.gdx.graphics.g3d.Material outlineMaterial;
        Material outline;
        int outlineStamp = Integer.MIN_VALUE;

        /** For the model of a level: its asset (F3-159). */
        String levelOf;
        /** {@code Model.node} (F3-021), or null for the whole asset. */
        final String node;
        /** Skinned: culled with a wider sphere (F3-036), since animation reaches past the bind pose. */
        final boolean skinned;
        /** Posed by the animation hook from the model's shared clips (F3-067), without a controller. */
        boolean posed;
        /** The frame it was animated in, by the main loop or before it for what hangs on it (F3-135). */
        int animated;
        /** The frame in which something that hangs on it had it placed. */
        int placed;
        /** It was in view or cast a shadow in the last frame. */
        boolean seen;

        /** The box around the model, in its own space: the middle is in {@link #lights}. */
        final Vector3 half = new Vector3();
        /** For the question whether a wall hides it (F3-159); null until that is asked. */
        HiddenThings.Thing thing;
        /** No part of it is drawn at a turn of its own, or moves out of the box: a wall may hide it. */
        boolean hides;

        Drawn(SceneAsset asset) {
            this(asset, null);
        }

        /** Models that were joined (F3-159). */
        Drawn(Scene scene) {
            this.asset = null;
            this.node = null;
            this.scene = scene;
            this.lights = new ModelLights();
            this.skinned = false;
        }

        Drawn(SceneAsset asset, String node) {
            this(asset, node, null);
        }

        /** {@code of}: the model that this one is a simpler level of, or null; they are lit as one (F3-159). */
        Drawn(SceneAsset asset, String node, Drawn of) {
            this.asset = asset;
            this.node = node;
            this.scene = newScene();
            BoundingBox box = scene.modelInstance.calculateBoundingBox(new BoundingBox());
            if (box.isValid()) {
                box.getDimensions(half).scl(0.5f);
            }
            lights = of == null ? new ModelLights() : of.lights;
            if (of == null) {
                Vector3 c = box.getCenter(new Vector3());
                lights.localX = c.x;
                lights.localY = c.y;
                lights.localZ = c.z;
                lights.localRadius = half.len();
            }
            boolean anySkinned = false;
            for (Node n : scene.modelInstance.nodes) {
                anySkinned |= skinned(n);
            }
            skinned = anySkinned;
        }

        /** A new scene of the asset, or of only its node (an empty one when the asset has no such node). */
        Scene newScene() {
            if (node == null) {
                if (ClipSet.of(asset.scene.model).posable()) {
                    posed = true;
                    return new Scene(new PosedInstance(asset.scene.model), false);
                }
                return new Scene(asset.scene);
            }
            com.badlogic.gdx.graphics.g3d.ModelInstance instance = NodeModels.instance(asset.scene.model, node);
            return new Scene(instance == null
                    ? new com.badlogic.gdx.graphics.g3d.ModelInstance(new com.badlogic.gdx.graphics.g3d.Model())
                    : instance);
        }
    }

    /** An instance without its own copy of the model's clips, which take most of the time and memory of a copy. */
    private static final class PosedInstance extends com.badlogic.gdx.graphics.g3d.ModelInstance {
        PosedInstance(com.badlogic.gdx.graphics.g3d.Model model) {
            super(model);
        }

        @Override
        public void copyAnimation(com.badlogic.gdx.graphics.g3d.model.Animation source, boolean shareKeyframes) {
            // ClipSet has them
        }
    }

    /** Counts the renderables of the colour pass (one draw call each) and orders by material queue. */
    private static final class Sorter extends SceneRenderableSorter {
        int count;
        /** Models have no lights of their own: a view shows the materials' colours (F3-123), or lamps are listed. */
        boolean shared;
        /** Comes after everything solid (F3-072). */
        private final SkyDraw sky;
        private final EmberShaderProvider shaders;
        /** What walls hide comes after the boxes that ask about it, and those after the rest (F3-159). */
        private final HiddenThings hidden;
        /** Draws of the see-through window's depth (F3-081), reused every frame. */
        private final Array<Renderable> depths = new Array<>();

        Sorter(SkyDraw sky, EmberShaderProvider shaders, HiddenThings hidden) {
            this.hidden = hidden;
            this.sky = sky;
            this.shaders = shaders;
        }

        @Override
        public void sort(Camera camera, Array<Renderable> renderables) {
            addWindowDepths(renderables);
            count += renderables.size;
            for (int i = 0; i < renderables.size; i++) {
                Renderable r = renderables.get(i);
                EmberMaterialAttribute a = r.material == null ? null
                        : (EmberMaterialAttribute) r.material.get(EmberMaterialAttribute.TYPE);
                if (a != null && a.lights != null && r.environment != null && !shared) {
                    a.lights.sync(r.environment);   // shaders were chosen with r.environment; same attribute types
                    r.environment = a.lights.environment;
                }
            }
            order(camera, renderables);
        }

        /** A second draw for each part the see-through window opens: its depth, before everything else (F3-081). */
        private void addWindowDepths(Array<Renderable> renderables) {
            if (!shaders.frame.window.active) {
                return;
            }
            int parts = renderables.size;
            int used = 0;
            for (int i = 0; i < parts; i++) {
                Renderable r = renderables.get(i);
                if (r.shader instanceof EmberShader s && s.window == EmberShaderProvider.WINDOW_SPLIT) {
                    if (used == depths.size) {
                        depths.add(new Renderable());
                    }
                    Renderable depth = depths.get(used++).set(r);
                    depth.shader = null;
                    depth.shader = shaders.windowDepthShader(depth);
                    renderables.add(depth);
                }
            }
        }

        /**
         * What the order depends on, worked out once for each draw: the hashes of materials and environments go
         * through all their attributes, which took nearly half of a frame with 5 000 models when every comparison
         * asked for them (F3-123). The order is {@link SceneRenderableSorter}'s, with the parts for the see-through
         * window and the queues before it.
         */
        private static final class Key {
            Renderable r;
            boolean depthOnly;
            boolean blended;
            boolean opens;
            boolean opaqueLast;
            int queue;
            int stage;
            int shader;
            int environment;
            int material;
            int mesh;
            int distance;
        }

        private final Array<Key> keys = new Array<>(true, 256);
        private final Array<Key> sorted = new Array<>(true, 256);
        private final Vector3 place = new Vector3();

        private void order(Camera camera, Array<Renderable> renderables) {
            sorted.clear();
            for (int i = 0; i < renderables.size; i++) {
                if (i == keys.size) {
                    keys.add(new Key());
                }
                Key k = keys.get(i);
                Renderable r = renderables.get(i);
                k.r = r;
                k.depthOnly = depthOnly(r);
                k.blended = blended(r);
                k.opens = opens(r);
                k.opaqueLast = r.userData == Hints.OPAQUE_LAST;
                k.queue = queue(r);
                k.stage = k.blended ? 0 : stage(hidden, shaders, r);
                if (!k.blended) {
                    k.shader = r.shader.hashCode();
                    k.environment = r.environment == null ? 0 : r.environment.hashCode();
                    k.material = r.material.hashCode();
                    k.mesh = r.meshPart.mesh.hashCode();
                }
                r.worldTransform.getTranslation(place);
                if (!r.meshPart.center.isZero()) {
                    place.set(r.meshPart.center).mul(r.worldTransform);
                }
                k.distance = (int) camera.position.dst2(place);
                sorted.add(k);
            }
            sorted.sort(ORDER);
            for (int i = 0; i < sorted.size; i++) {
                renderables.set(i, sorted.get(i).r);
                sorted.get(i).r = null;
            }
            sorted.clear();
        }

        private static final java.util.Comparator<Key> ORDER = Sorter::compare;

        private static int compare(Key a, Key b) {
            if (a.depthOnly != b.depthOnly) {
                return a.depthOnly ? -1 : 1;
            }
            if (a.blended == b.blended) {
                if (a.queue != b.queue) {
                    return a.queue < b.queue ? -1 : 1;
                }
                if (a.opens != b.opens) {
                    return a.opens ? -1 : 1;
                }
            }
            if (a.stage != b.stage && !a.blended && !b.blended) {
                return Integer.compare(a.stage, b.stage);
            }
            if (a.opaqueLast != b.opaqueLast) {
                return a.opaqueLast ? b.blended ? -1 : 1 : a.blended ? 1 : -1;
            }
            if (a.blended != b.blended) {
                return a.blended ? 1 : -1;
            }
            if (a.blended) {
                return Integer.compare(b.distance, a.distance);   // from back to front
            }
            // Solid ones by what has to be switched for them, then from front to back.
            if (a.r.shader != b.r.shader && a.shader != b.shader) {
                return Integer.compare(a.shader, b.shader);
            }
            if (a.r.environment != b.r.environment) {
                if (a.r.environment == null || b.r.environment == null) {
                    return a.r.environment == null ? -1 : 1;
                }
                if (a.environment != b.environment) {
                    return Integer.compare(a.environment, b.environment);
                }
            }
            if (a.r.material != b.r.material && a.material != b.material) {
                return Integer.compare(a.material, b.material);
            }
            if (a.r.meshPart.mesh != b.r.meshPart.mesh && a.mesh != b.mesh) {
                return Integer.compare(a.mesh, b.mesh);
            }
            return Integer.compare(a.distance, b.distance);
        }

        /**
         * Whether its own shader discards for the see-through window (F3-081). Those come first among the solid parts:
         * a phone cannot reject what they hide before their depth is written, so ground drawn before them would be
         * shaded in full.
         */
        private static boolean opens(Renderable r) {
            return r.shader instanceof EmberShader s && s.window == EmberShaderProvider.WINDOW_DIRECT;
        }

        private static boolean depthOnly(Renderable r) {
            return r.shader instanceof EmberShader s && s.depthOnly;
        }

        private static boolean blended(Renderable r) {
            BlendingAttribute b = (BlendingAttribute) r.material.get(BlendingAttribute.Type);
            return b != null && b.blended;
        }

        /** 0 for what is in view, 1 for the boxes, 2 for what was hidden. */
        static int stage(HiddenThings hidden, EmberShaderProvider shaders, Renderable r) {
            if (shaders.frame.hidden == null) {
                return 0;
            }
            if (hidden.is(r)) {
                return 1;
            }
            EmberMaterialAttribute a = (EmberMaterialAttribute) r.material.get(EmberMaterialAttribute.TYPE);
            return a != null && hidden.isHidden(a.thing) ? 2 : 0;
        }

        private int queue(Renderable r) {
            if (sky.is(r)) {
                return Integer.MAX_VALUE;
            }
            EmberMaterialAttribute a = (EmberMaterialAttribute) r.material.get(EmberMaterialAttribute.TYPE);
            return a == null ? 0 : a.queue;
        }
    }

    /**
     * Draws the instanced groups (F3-018) and the record batches (F3-080) in the colour pass; the shadow pass has the
     * groups' {@link InstancedShadows}, and record batches cast none.
     */
    private final class Instanced implements RenderableProvider {
        /** For the first pass (F3-157), not the colours. */
        private final boolean first;

        Instanced(boolean first) {
            this.first = first;
        }

        @Override
        public void getRenderables(Array<Renderable> renderables, Pool<Renderable> pool) {
            for (int i = 0; i < activeGroups.size; i++) {
                activeGroups.get(i).renderables(renderables, pool,
                        first ? InstancedGroup.Pass.FIRST : InstancedGroup.Pass.COLOURS);
            }
            for (int i = 0; i < activeBatches.size; i++) {
                RecordBatch batch = activeBatches.get(i);
                com.badlogic.gdx.graphics.g3d.ModelInstance instance = batch.template.scene.modelInstance;
                instance.transform.set(batch.world);
                int start = renderables.size;
                instance.getRenderables(renderables, pool);
                for (int j = start; j < renderables.size; j++) {
                    Renderable r = renderables.get(j);
                    r.meshPart.mesh = first ? batch.firstMesh(r.meshPart.mesh, firstRecordPool)
                            : batch.mesh(r.meshPart.mesh, recordPool);
                }
            }
        }
    }

    /** Draws the instanced groups in the shadow pass, when {@link #setInstancedShadows} is on (F3-080). */
    private final class InstancedShadows implements RenderableProvider {
        /** The passes that are drawn (F3-155). */
        private int mask = 1;

        @Override
        public void getRenderables(Array<Renderable> renderables, Pool<Renderable> pool) {
            for (int i = 0; i < shadowGroups.size; i++) {
                if (shadowGroups.get(i).collect(mask)) {
                    shadowGroups.get(i).renderables(renderables, pool, InstancedGroup.Pass.SHADOW);
                }
            }
        }
    }

    private final MaterialLibrary library;
    private final SceneLights lights;
    private final Surroundings surroundings;
    /** The views of a probe's six sides (F3-154), what waits for its picture, and whether one is being taken. */
    private final Array<PassView> sides = new Array<>(true, 6);
    private final PassView middle = new PassView();
    /** Simpler models of what is small (F3-159), and how large models count for that. */
    private final DetailFades fades = new DetailFades();
    private float detail = 1f;
    /** Animated models and the simpler ones that take their pose, two by two. */
    private final Array<Drawn> followers = new Array<>(false, 16);
    /** Fixed models joined into larger meshes (F3-159), and what they are made from. */
    private final FixedBatches fixed = new FixedBatches(this::template, this::room);
    private final ObjectMap<String, Drawn> templates = new ObjectMap<>();
    private boolean joinFixed = true;
    private int fixedStamp;
    private int fixedProbes;
    /** What walls hide (F3-159). */
    private final HiddenThings hidden = new HiddenThings();
    private final Array<ProbeState> untaken = new Array<>(true, 8);
    private boolean taking;
    private final EnvironmentStage stage;
    private final SkyDraw sky;
    /** Moon, stars and clouds, and on the tier that has it lit fog, else null (F3-166). */
    private final NightSky night;
    private final LitFogCells fog;
    /** Lit fog over the finished picture, on LOW_POLY where a game asks for it, else null (F3-167). */
    private final ScreenFog screenFog;
    /** Darker corners and contact shadows, and the pass before the colours (F3-157); null where there is none. */
    private final OcclusionDraw occlusion;
    private FirstPass firstPass;
    private float contactShadows;
    /** Instanced groups by asset, then by material ("" for none) (F3-018). */
    final ObjectMap<String, ObjectMap<String, InstancedGroup>> groups = new ObjectMap<>();
    /** Those of entities with baked clips (F3-143). */
    final ObjectMap<String, ObjectMap<String, InstancedGroup>> bakedGroups = new ObjectMap<>();
    private final Array<InstancedGroup> activeGroups = new Array<>(false, 8);
    /** Groups with a copy that casts a shadow in this frame (F3-143). */
    private final Array<InstancedGroup> shadowGroups = new Array<>(false, 8);
    /** Instanced copies cast shadows in this frame. */
    private boolean castNow;
    /** Groups the warm-up has been to. */
    private final Array<InstancedGroup> warmed = new Array<>(false, 8);
    private final Instanced instanced = new Instanced(false);
    private final Instanced firstInstanced = new Instanced(true);
    private final InstancedShadows instancedShadowCasters = new InstancedShadows();
    /** Instanced groups also cast shadows (F3-080), from the graphics level; off by default. */
    private boolean instancedShadows;
    /** So do models with baked clips (F3-143), from the graphics level. */
    private boolean unitShadows;
    /** The record batches of {@code ModelInstances} components (F3-080), by component, and those drawn this frame. */
    private final com.badlogic.gdx.utils.IdentityMap<dev.ember3d.render.ModelInstances, RecordBatch> batches =
            new com.badlogic.gdx.utils.IdentityMap<>();
    private final Array<RecordBatch> activeBatches = new Array<>(false, 8);
    private final RecordBatch.Pool recordPool = new RecordBatch.Pool();
    private final RecordBatch.Pool firstRecordPool = new RecordBatch.Pool();
    private int batchFrame;
    private final Vector3 boundsCentre = new Vector3();
    private DecalPool decalPool = new DecalPool();
    private DecalDraw decals;
    private final GroundShadowDraw groundShadows;
    private final SkyBlurs blurs = new SkyBlurs();
    private final LightConeDraw lightCones;
    /** Camera-facing quads such as particles (F3-031), one draw helper per source. */
    private final Array<BillboardDraw> billboards = new Array<>(true, 2);
    private final Matrix4 scratch = new Matrix4();
    private final Vector3 scale = new Vector3();
    /** View culling (F3-036) and this frame's lists: drawn in the shadow pass, the colour pass, or only animated. */
    private final Array<RenderableProvider> shadowCasters = new Array<>(true, 256);
    /** The passes that each of them is drawn in (F3-155). */
    private final IntArray casterMasks = new IntArray(true, 256);
    private boolean cull = true;
    /** The view being worked on (F3-123), the one the shared work is done for, and the others of this frame. */
    private PassView view = new PassView();
    private PassView lead = view;
    private final Array<PassView> others = new Array<>(true, 8);
    /** Entities this frame draws in instanced groups, noted when other views need the groups again. */
    private final IntArray instancedEntities = new IntArray();
    private float alpha;
    private int drawnCalls;
    private boolean skyReady;
    private boolean groundReady;
    private boolean decalsReady;
    /** Switches the GPU to edges only and back; null where it cannot. */
    private java.util.function.Consumer<Boolean> wireframe;
    /** Every scene drawn in either pass, or animated off screen: all advance their animations. */
    private final Array<RenderableProvider> updated = new Array<>(false, 256);
    private final Vector3 shadowCenter = new Vector3();
    private final FrameUniforms frame = new FrameUniforms();
    private final ModelInstances<Drawn> instances = new ModelInstances<>(this::drawn);
    private final ObjectSet<String> reported = new ObjectSet<>();
    private final Array<Node> nodes = new Array<>(false, 16);
    private final OutlineMeshes outlineMeshes = new OutlineMeshes();
    private final Array<Renderable> outlineRenderables = new Array<>(false, 64);
    private final NearCamera nearCamera = new NearCamera();
    private final Array<RenderableProvider> nearScenes = new Array<>(false, 8);
    private int nearLayer = -1;
    private float nearFieldOfView = 55f;
    private final Pool<Renderable> outlinePool = new Pool<>() {
        @Override
        protected Renderable newObject() {
            return new Renderable();
        }
    };
    private ModelBatch outlineBatch;
    private int outlineDraws;
    private Lighting viewLighting;
    private Color viewClearColor;
    /** Shadow shaders the warm-up has seen (F3-026). */
    private final Array<com.badlogic.gdx.graphics.g3d.Shader> depthCompiled = new Array<>(false, 8);
    private SceneManager scenes;
    private EmberShaderProvider shaders;
    private Sorter sorter;
    private PerspectiveCamera camera;
    private World world;
    private Family family;
    /** Entities with {@code ModelInstances} (F3-080). */
    private Family recordFamily;
    private Assets assets;
    private int drawCalls;
    private int libraryStamp = Integer.MIN_VALUE;
    /** Plays the entities' animation clips (F3-026); null without {@code ember.animation}. */
    private ModelAnimator animator;
    /** The shadow pass's shaders, kept for the warm-up (F3-026). */
    private com.badlogic.gdx.graphics.g3d.utils.DepthShaderProvider depthShaders;
    private SeeThroughWindow seeThrough;

    /** A world pass drawing with the library's shaders and materials, in the environment {@code stage} works out. */
    public WorldPass(MaterialLibrary library, EnvironmentStage stage) {
        this(library, stage, new dev.ember3d.render.SkyLight());
    }

    WorldPass(MaterialLibrary library, EnvironmentStage stage, dev.ember3d.render.SkyLight skyLight) {
        this.library = Objects.requireNonNull(library, "library");
        this.stage = Objects.requireNonNull(stage, "stage");
        this.night = new NightSky(stage);
        this.fog = library.tier() == dev.ember3d.render.QualityTier.LOW_POLY ? null
                : new LitFogCells(stage, night, library::glsl);
        this.screenFog = fog == null && library.has(RenderFeature.LIT_FOG) ? new ScreenFog(stage, library::glsl) : null;
        this.occlusion = fog == null ? null : new OcclusionDraw(library::glsl);
        this.frame.occlusion = occlusion;
        this.sky = new SkyDraw(library::glsl, stage, night, fog, library.toneInSurface());
        this.groundShadows = new GroundShadowDraw(library);
        this.lightCones = new LightConeDraw(library);
        this.frame.look = stage.look;
        this.frame.blurs = blurs;
        this.surroundings = new Surroundings(library.has(RenderFeature.SKY_LIGHT),
                library.tier() == dev.ember3d.render.QualityTier.LOW_POLY, library::glsl, skyLight);
        this.frame.surroundings = surroundings;
        this.lights = new SceneLights(library.tier(), library::has, size -> new SunShadow(size, size));
        this.frame.shadows = lights.maps;
        this.frame.lamps = lights.lamps;
        lights.fog = fog;
        lights.night = night;
        this.frame.fog = fog;
        this.frame.night = night;
        library.setWarmUp(this::warmUp);
    }

    ScreenFog screenFog() {
        return screenFog;
    }

    Surroundings surroundings() {
        return surroundings;
    }

    /** -1 for none (F3-128). */
    void setNearLayer(int layer, float fieldOfView) {
        nearLayer = layer;
        nearFieldOfView = fieldOfView;
    }

    /** The renderer's see-through window (F3-081); none without this call. */
    void setSeeThrough(SeeThroughWindow window) {
        this.seeThrough = Objects.requireNonNull(window, "window");
    }

    /** Takes over the see-through window for this frame; tests call it without drawing. */
    void prepareWindow(PerspectiveCamera camera) {
        frame.window.prepare(lead.window != null ? lead.window : seeThrough, camera, library);
    }

    /** Installs the animation hook (F3-026); null removes it. */
    public void setModelAnimator(ModelAnimator animator) {
        this.animator = animator;
    }

    /** For tests of the resolver: a library for the LOW_POLY tier. */
    WorldPass(boolean devMode) {
        this(new MaterialLibrary(dev.ember3d.render.QualityTier.LOW_POLY, devMode),
                new EnvironmentStage(new Lighting(), Color.BLACK, () -> null, () -> devMode));
    }

    /**
     * Draws the world's models with {@code camera}, lit by the world's lights and {@code lighting}; {@code alpha} blends
     * transforms between fixed steps. The screen size feeds {@code u_screenSize}; {@code clearColor} is the default fog
     * colour.
     */
    public void draw(World world, Assets assets, PerspectiveCamera camera, Lighting lighting, Color clearColor,
            float alpha, float delta, int screenWidth, int screenHeight) {
        draw(world, assets, camera, lighting, clearColor, alpha, delta, screenWidth, screenHeight, null);
    }

    /**
     * As above; {@code beforeColors} runs between the shadow pass and the colour pass (F3-014: it binds the scene
     * target again, since the shadow map's frame buffer binds the window when it ends). May be null.
     */
    public void draw(World world, Assets assets, PerspectiveCamera camera, Lighting lighting, Color clearColor,
            float alpha, float delta, int screenWidth, int screenHeight, Runnable beforeColors) {
        PassView only = lead;
        only.camera = camera;
        only.width = screenWidth;
        only.height = screenHeight;
        others.clear();
        draw(world, assets, only, others, lighting, clearColor, alpha, delta, beforeColors);
        endViews();
    }

    /**
     * Begins a frame of several views (F3-123): does what they share (animation, lights, the shadow map, which is
     * fitted to {@code lead}), works out what each of them sees, and draws the colours of {@code lead}. {@link
     * #drawView} then draws each of the {@code others}, and {@link #endViews} ends the frame.
     */
    void draw(World world, Assets assets, PassView lead, Array<PassView> others, Lighting lighting, Color clearColor,
            float alpha, float delta, Runnable beforeColors) {
        if (!taking && Gdx.gl != null) {
            takeProbes(world, assets, lead, lighting, clearColor);
        }
        this.lead = lead;
        this.alpha = alpha;
        if (others != this.others) {
            this.others.clear();
            this.others.addAll(others);
            others = this.others;
        }
        drawnCalls = 0;
        outlineDraws = 0;
        use(lead, delta);
        lead.beginFrame(cull);
        for (int i = 0; i < others.size; i++) {
            others.get(i).beginFrame(cull);
        }
        PerspectiveCamera camera = lead.camera;
        ViewCulling culling = lead.culling;
        lights.advance(delta);
        night.advance(delta);
        skyReady = false;
        if (!prepare(world, assets)) {
            drawCalls = 0;
            stage.resolve(null, null);
            if (fog != null) {
                fog.none();
            }
            if (screenFog != null) {
                screenFog.none();
            }
            skyReady = sky.prepare();
            empty = true;
            if (lead.colors) {
                drawEmpty(lead);
            }
            return;
        }
        empty = false;
        prepareWindow(camera);
        instances.beginFrame(modelStamp());
        frameCount++;
        if (!taking) {
            fades.beginFrame();
            hidden.beginFrame(lead.colors && lead.look != RenderLook.WIRE && !frame.window.active);
        }
        followers.clear();
        if (animator != null) {
            animator.beginFrame(world, delta, alpha);
            animator.attach(poser);
        }
        if (frame.shade != null) {
            frame.shade.advance(delta);
            lights.groundShade = frame.shade.active();
        }
        if (lights.maps != null) {
            lights.maps.around = taking;
        }
        contactShadows = Math.max(0f, Math.min(2f, lighting.contactShadows));
        lights.update(world, alpha, lighting, camera, clearColor, library.devMode(), scenes.environment, stage);
        surroundings.sky(stage.look, taking);
        extras();
        DirectionalShadowLight shadowLight = lights.shadowLightThisFrame();
        if (shadowLight != null) {
            culling.shadow(shadowLight.getCamera(), shadowLight.direction, shadowLight.getCenter(shadowCenter));
        }
        Array<RenderableProvider> providers = scenes.getRenderableProviders();
        providers.clear();
        shadowCasters.clear();
        casterMasks.clear();
        updated.clear();
        nearScenes.clear();
        instancedEntities.clear();
        int stamp = libraryStamp;
        beginInstancedFrame();
        castNow = shadowLight != null || lights.maps != null && lights.maps.any();
        IntArray entities = family.entities();
        beginFixed(entities);
        for (int i = 0; i < entities.size; i++) {
            int entity = entities.get(i);
            Model model = world.get(entity, Model.class);
            if (model.fixed && joinFixed && fixed.holds(world, entity, model)) {
                continue;
            }
            boolean near = model.layer == nearLayer;
            if (near && taking) {
                continue;
            }
            if (model.instanced && model.node == null && !near
                    && addInstance(entity, model, modelStamp(), stamp, alpha)) {
                if (others.size > 0 && model.visible) {
                    instancedEntities.add(entity);
                }
                continue;
            }
            Drawn drawn = instances.update(entity, model, this);
            if (drawn == null || !parts(entity, drawn, model, stamp) || !model.visible || taking && drawn.skinned) {
                continue;
            }
            Matrix4 m = drawn.scene.modelInstance.transform;
            world.transforms().getInterpolatedWorldMatrix(entity, alpha, m);
            ModelLights ml = drawn.lights;
            scale.set(ml.localX, ml.localY, ml.localZ).mul(m);
            ml.x = scale.x;
            ml.y = scale.y;
            ml.z = scale.z;
            surroundings.choose(ml.x, ml.y, ml.z, ml.probes);
            if (near) {   // right before the camera, and nowhere else
                animate(entity, drawn, true);
                updated.add(drawn.scene);
                nearScenes.add(drawn.scene);
                lights.choose(ml, 0.5f);
                continue;
            }
            m.getScale(scale);
            ml.radius = ml.localRadius * Math.max(Math.abs(scale.x), Math.max(Math.abs(scale.y), Math.abs(scale.z)));
            float cullRadius = ViewCulling.radius(ml.radius, drawn.skinned);
            // the model that is drawn, and the one that it takes over from (F3-159)
            Drawn show = drawn;
            Drawn leaves = null;
            DetailLevels details = world.get(entity, DetailLevels.class);
            if (details != null) {
                DetailFades.State state = taking ? fades.get(entity)
                        : fades.choose(entity, details, onScreen(ml.x, ml.y, ml.z, ml.radius), delta);
                show = level(entity, model, details, details.level, state, drawn, stamp);
                if (state != null && state.changing()) {
                    leaves = level(entity, model, details, state.from, state, drawn, stamp);
                    leaves = leaves == show ? null : leaves;   // a level that cannot be drawn
                    fade(leaves, -state.shown());
                    fade(show, leaves == null && state.from != DetailChoice.GONE ? 0f : state.shown());
                } else {
                    fade(show, share(model));
                }
                if (show == null && leaves == null) {
                    animate(entity, drawn, false);
                    if (drawn.scene.animationController != null) {
                        updated.add(drawn.scene);
                    }
                    culling.skipped();
                    continue;
                }
            }
            boolean inLead = lead.showsLayer(model.layer) && model.shown > 0f
                    && (!model.cull || culling.inView(ml.x, ml.y, ml.z, cullRadius));
            boolean inView = inLead;
            for (int v = 0; v < others.size; v++) {
                PassView other = others.get(v);
                if (other.showsLayer(model.layer) && model.shown > 0f
                        && (!model.cull || other.culling.inView(ml.x, ml.y, ml.z, cullRadius))
                        && !(other.target != null && showsTarget(drawn, model, other))) {
                    see(other, show, leaves);
                    inView = true;
                }
            }
            int mask = show == null ? 0 : shadowMask(model.cull, ml.x, ml.y, ml.z, cullRadius);
            boolean casts = mask != 0;
            animate(entity, drawn, inView || casts);
            if (casts) {
                shadowCasters.add(show.scene);
                casterMasks.add(mask);
            }
            if (inView || casts || drawn.scene.animationController != null) {
                updated.add(drawn.scene);   // a culled model's clips still advance (F3-036)
            }
            if (details == null && drawn.parts.size > 0 && drawn.parts.first().fade != share(model)) {
                fade(drawn, share(model));
            }
            if (inLead) {
                see(lead, show, leaves);
                if (hidden.active() && !taking && model.cull) {
                    mayHide(drawn, show, leaves, m);
                }
            } else {
                culling.skipped();
            }
            if (!inView) {
                continue;
            }
            lights.choose(ml, ml.radius);
            Outline outline = world.get(entity, Outline.class);
            if (outline != null && show != null && outlineWidth(entity, outline) > 0f
                    && outlineMaterial(entity, show, outline)) {
                if (inLead) {
                    lead.outlined.add(show);
                }
                for (int v = 0; v < others.size; v++) {
                    if (others.get(v).onScreen.size > 0 && others.get(v).onScreen.peek() == show.scene) {
                        others.get(v).outlined.add(show);
                    }
                }
            }
        }
        addFixed(lead, others);
        if (!taking) {
            fades.endFrame();
            hidden.endFrame(camera.position, camera.near);
        }
        addRecordBatches(modelStamp(), stamp, alpha);
        addCopies(modelStamp(), stamp);
        castNow = false;   // the other views come after the shadow pass
        instances.endFrame();
        if (animator != null) {
            animator.endFrame();
        }
        // Every scene drawn or animated advances its animations; then each pass draws only its own list.
        providers.addAll(updated);
        scenes.update(delta);
        for (int i = 0; i < followers.size; i += 2) {
            DetailPose.copy(followers.get(i).scene.modelInstance, followers.get(i + 1).scene.modelInstance);
        }
        PBRCommon.enableSeamlessCubemaps();   // what SceneManager.render() does, with the passes split
        providers.clear();
        if (lights.shadowLightThisFrame() != null) {
            casters(SUN_BIT, providers);
        }
        scenes.renderShadows();   // without a sun of its own it only takes the last map out of the environment
        if (lights.maps != null) {
            drawMaps(lights.maps, providers);
        }
        if (beforeColors != null) {
            beforeColors.run();
        }
        groundReady = groundShadows.prepare(world, alpha, lights.shadowing, libraryStamp);
        if (decals == null) {
            decals = new DecalDraw(library, decalPool);
        }
        decalsReady = decals.prepare(delta, libraryStamp, assets.generation());
        skyReady = sky.prepare();
        if (lead.colors) {
            drawColors(lead, delta);
        } else {
            for (int i = 0; i < billboards.size && !taking; i++) {   // the particles move all the same
                billboards.get(i).prepare(delta, camera, libraryStamp, assets.generation(), false);
            }
        }
        drawCalls = drawnCalls;
    }

    /** The least that a box to ask about is larger than what is in it, in metres on every side (F3-159). */
    static final float BOX_MARGIN = 0.03f;

    /** How much of the main view's height a sphere takes, as {@code GraphicsSettings.detail} has it. */
    private float onScreen(float x, float y, float z, float r) {
        float away = camera.position.dst(x, y, z);
        return away <= r ? Float.MAX_VALUE
                : detail * r / (away * (float) Math.tan(Math.toRadians(camera.fieldOfView * 0.5f)));
    }

    /**
     * The model of a level (F3-159), at the place of the entity's own and ready to be drawn; null for none. The entity's
     * own when the level's cannot be drawn.
     */
    private Drawn level(int entity, Model model, DetailLevels d, int level, DetailFades.State state, Drawn own,
            int stamp) {
        if (level == DetailChoice.GONE) {
            return null;
        }
        String asset = level == 1 ? d.middle : level == 2 ? d.far : null;
        if (asset == null || state == null || asset.equals(model.asset)) {
            return own;
        }
        int assetsNow = modelStamp();
        if (state.owner != own || state.stamp != assetsNow) {
            java.util.Arrays.fill(state.models, null);
            state.owner = own;
            state.stamp = assetsNow;
        }
        Drawn drawn = state.models[level];
        if (drawn == null || drawn.levelOf != asset && !asset.equals(drawn.levelOf)) {
            Object loaded = resolve(entity, asset);
            if (loaded == null) {
                return own;
            }
            drawn = new Drawn((SceneAsset) loaded, null, own);
            drawn.levelOf = asset;
            state.models[level] = drawn;
        }
        if (!parts(entity, drawn, model, stamp)) {
            return own;
        }
        drawn.scene.modelInstance.transform.set(own.scene.modelInstance.transform);
        if (own.posed || own.scene.animationController != null) {
            followers.add(own, drawn);
        }
        return drawn;
    }

    /** What {@link Model#shown} means for the shader: 0 is no fading at all. */
    private static float share(Model model) {
        return model.shown < 1f ? Math.max(0.01f, model.shown) : 0f;
    }

    private static void fade(Drawn drawn, float share) {
        for (int i = 0; drawn != null && i < drawn.parts.size; i++) {
            drawn.parts.get(i).fade = share;
        }
    }

    /** Puts a model into a view, with the one that it takes over from first; either may be null. */
    private static void see(PassView v, Drawn show, Drawn leaves) {
        if (leaves != null) {
            v.onScreen.add(leaves.scene);
            v.readsSceneDepth |= leaves.readsSceneDepth;
        }
        if (show != null) {
            v.onScreen.add(show.scene);
            v.readsSceneDepth |= show.readsSceneDepth;
        }
    }

    /** Asks whether a wall hides a model in the main view (F3-159). */
    private void mayHide(Drawn own, Drawn show, Drawn leaves, Matrix4 place) {
        if (show != null && !show.hides || leaves != null && !leaves.hides) {
            return;
        }
        if (own.thing == null) {
            own.thing = new HiddenThings.Thing();
        }
        ModelLights ml = own.lights;
        float more = own.skinned ? ViewCulling.SKINNED_MARGIN : 1.02f;
        float round = own.skinned ? ml.localRadius : 0f;
        place.getScale(scale);
        float margin = BOX_MARGIN / Math.max(1e-4f, Math.min(Math.abs(scale.x), Math.min(Math.abs(scale.y),
                Math.abs(scale.z))));
        own.thing.box.set(place).translate(ml.localX, ml.localY, ml.localZ).scale(
                Math.max(round, own.half.x) * more + margin, Math.max(round, own.half.y) * more + margin,
                Math.max(round, own.half.z) * more + margin);
        ask(own.thing);
        note(show, own.thing);
        note(leaves, own.thing);
    }

    private static void note(Drawn drawn, HiddenThings.Thing thing) {
        for (int i = 0; drawn != null && i < drawn.parts.size; i++) {
            drawn.parts.get(i).thing = thing;
        }
    }

    /** A camera in the box, or so near that the box is cut open, sees all of it. */
    private void ask(HiddenThings.Thing thing) {
        askInverse.set(thing.box);
        if (Math.abs(askInverse.det()) < 1e-20f) {
            hidden.add(thing, true);
            return;
        }
        askInverse.inv();
        scale.set(camera.position).mul(askInverse);
        float near = camera.near * 2f;
        thing.box.getScale(boundsCentre);
        hidden.add(thing, Math.abs(scale.x) < 1f + near / boundsCentre.x && Math.abs(scale.y) < 1f + near / boundsCentre.y
                && Math.abs(scale.z) < 1f + near / boundsCentre.z);
    }

    private final Matrix4 askInverse = new Matrix4();

    /** Joins fixed models that are new (F3-159). */
    private void beginFixed(IntArray entities) {
        int stamp = libraryStamp * 31 + modelStamp();
        if (stamp != fixedStamp || fixedProbes != surroundings.probeCount()) {
            fixedStamp = stamp;
            fixedProbes = surroundings.probeCount();
            fixed.clear();
            templates.clear();
        }
        if (joinFixed) {
            fixed.beginFrame(world, entities);
        }
    }

    /** What fixed models of one asset, node and material are joined from; null when they cannot be drawn. */
    private Drawn template(int entity, Model model) {
        String key = model.asset + '|' + model.node + '|' + model.material;
        Drawn drawn = templates.get(key);
        if (drawn == null) {
            Object loaded = resolve(entity, model.asset);
            if (loaded == null) {
                return null;
            }
            drawn = drawn(loaded, model.node);
            drawn.scene.modelInstance.calculateTransforms();
            templates.put(key, drawn);
        }
        return parts(entity, drawn, model, libraryStamp) ? drawn : null;
    }

    private Object room(float x, float y, float z) {
        return surroundings.main(x, y, z);
    }

    /** Puts the joined models into the views and shadow passes, as the main loop does with the others. */
    private void addFixed(PassView lead, Array<PassView> others) {
        if (!joinFixed) {
            return;
        }
        fixed.endFrame();
        Array<FixedBatches.Batch> batches = fixed.batches();
        for (int i = 0; i < batches.size; i++) {
            FixedBatches.Batch b = batches.get(i);
            Drawn drawn = b.drawn;
            ModelLights ml = drawn.lights;
            boolean inLead = lead.showsLayer(b.layer) && lead.culling.inView(ml.x, ml.y, ml.z, ml.radius);
            boolean inView = inLead;
            for (int v = 0; v < others.size; v++) {
                PassView other = others.get(v);
                if (other.showsLayer(b.layer) && other.culling.inView(ml.x, ml.y, ml.z, ml.radius)
                        && !(other.target != null && showsTarget(drawn, null, other))) {
                    see(other, drawn, null);
                    inView = true;
                }
            }
            int mask = shadowMask(true, ml.x, ml.y, ml.z, ml.radius);
            if (mask != 0) {
                shadowCasters.add(drawn.scene);
                casterMasks.add(mask);
            }
            if (inLead) {
                see(lead, drawn, null);
                if (hidden.active() && !taking) {
                    ask(b.cell.thing);
                }
            } else {
                lead.culling.skipped();
            }
            if (inView || mask != 0) {
                refreshState(drawn);
            }
            if (inView) {
                lights.choose(ml, ml.radius);
                surroundings.choose(b.inside.x, b.inside.y, b.inside.z, ml.probes);
                ml.probes.b = null;
                ml.probes.share = 0f;
            }
        }
    }

    /** In a mask of passes: the map of the sun on LOW_POLY. Those of {@link ShadowMaps} have the lower bits. */
    private static final int SUN_BIT = 1 << 30;

    /** The passes that something of this size casts a shadow into, one bit each; 0 for none. */
    private int shadowMask(boolean culled, float x, float y, float z, float radius) {
        if (!castNow) {
            return 0;
        }
        int mask = lights.maps == null ? 0
                : lights.maps.mask(!culled || !lead.culling.isEnabled(), x, y, z, radius);
        // LOW_POLY has its one map for the sun beside them
        return lights.shadowLightThisFrame() != null && (!culled || lead.culling.castsShadow(x, y, z, radius))
                ? mask | SUN_BIT : mask;
    }

    /** What casts a shadow into a pass. */
    private void casters(int bit, Array<RenderableProvider> out) {
        out.clear();
        for (int i = 0; i < shadowCasters.size; i++) {
            if ((casterMasks.get(i) & bit) != 0) {
                out.add(shadowCasters.get(i));
            }
        }
        if (shadowGroups.size > 0) {
            instancedShadowCasters.mask = bit;
            out.add(instancedShadowCasters);
        }
    }

    /** Draws what casts a shadow into each pass of the frame (F3-155). */
    private void drawMaps(ShadowMaps maps, Array<RenderableProvider> providers) {
        if (!maps.any() || !maps.beginDraw()) {
            return;
        }
        for (int p = 0; p < maps.passes(); p++) {
            ShadowPass pass = maps.pass(p);
            if (!pass.draw) {
                continue;
            }
            maps.beginPass(p);
            casters(1 << p, providers);
            if (providers.size > 0) {
                scenes.renderDepth(pass.camera);
            }
        }
        maps.endDraw();
        providers.clear();
    }

    /** How often the light goes from wall to wall in a probe's picture, plus one. */
    private static final int BOUNCES = 2;

    /**
     * Takes the pictures of probes that have none (F3-154): all around from the middle, of what stands still. The first
     * time a room has no light but its lamps, the sun and what shines in; then it has that of the first picture.
     */
    private void takeProbes(World world, Assets assets, PassView shown, Lighting lighting, Color clearColor) {
        surroundings.gather(world);
        surroundings.pending(assets, untaken);
        if (untaken.size == 0) {
            return;
        }
        long start = System.nanoTime();
        java.util.function.Supplier<com.badlogic.gdx.graphics.Texture> depths = frame.sceneDepth;
        java.util.function.BooleanSupplier ready = frame.sceneDepthReady;
        frame.sceneDepth = () -> null;
        frame.sceneDepthReady = () -> false;
        taking = true;
        try {
            for (int bounce = 0; bounce < BOUNCES; bounce++) {
                for (int i = 0; i < untaken.size; i++) {
                    take(untaken.get(i), world, assets, shown, lighting, clearColor);
                }
            }
        } finally {
            taking = false;
            frame.sceneDepth = depths;
            frame.sceneDepthReady = ready;
        }
        LOG.info("Took the pictures of " + untaken.size + " reflection probes in "
                + (System.nanoTime() - start) / 1_000_000 + " ms");
    }

    /** At the places of the last step: in a map's first frame there is none before it to come from. */
    private void take(ProbeState probe, World world, Assets assets, PassView shown, Lighting lighting,
            Color clearColor) {
        while (sides.size < 6) {
            PassView v = new PassView();
            v.camera = new PerspectiveCamera();
            sides.add(v);
        }
        for (int side = 0; side < 6; side++) {
            PassView v = sides.get(side);
            v.camera.near = 0.05f;
            v.camera.far = shown.camera.far;
            v.background = clearColor;
            Surroundings.aim(v.camera, probe.middle, side);
            v.width = Math.round(v.camera.viewportWidth);
            v.height = Math.round(v.camera.viewportHeight);
        }
        middle.camera = sides.get(3).camera;   // down: the shadow map lies around the room
        middle.colors = false;
        middle.width = sides.get(3).width;
        middle.height = sides.get(3).height;
        draw(world, assets, middle, sides, lighting, clearColor, 1f, 0f, null);
        for (int side = 0; side < 6; side++) {
            surroundings.beginPicture(clearColor);
            drawView(sides.get(side));
            surroundings.endPicture(side);
        }
        surroundings.finish(probe);
        endViews();
    }

    /** The picture of an entity's probe as a file for {@code ReflectionProbe.picture}, taken now; null without one. */
    byte[] probeFile(World world, int entity, Assets assets, PassView shown, Lighting lighting, Color clearColor) {
        dev.ember3d.render.ReflectionProbe wanted = world.get(entity, dev.ember3d.render.ReflectionProbe.class);
        String had = wanted == null ? null : wanted.picture;
        if (wanted == null || !surroundings.on()) {
            return null;
        }
        wanted.picture = "";
        try {
            surroundings.gather(world);
            ProbeState probe = surroundings.of(wanted);
            if (probe == null) {
                return null;
            }
            if (probe.cube != null) {   // it must not see itself in its walls
                probe.cube.dispose();
                probe.cube = null;
            }
            untaken.clear();
            probe.refresh = -1;
            takeProbes(world, assets, shown, lighting, clearColor);
            return probe.cube == null ? null : surroundings.file();
        } finally {
            wanted.picture = had;
        }
    }

    /** Once a frame. */
    private void animate(int entity, Drawn drawn, boolean seen) {
        drawn.seen = seen;
        if (drawn.animated == frameCount || animator == null
                || !drawn.posed && drawn.scene.animationController == null) {
            return;
        }
        drawn.animated = frameCount;
        animator.animate(entity, drawn.scene.modelInstance, drawn.scene.animationController, seen);
    }

    /** The model of an entity that something hangs on (F3-135), before the main loop comes to it. */
    private com.badlogic.gdx.graphics.g3d.ModelInstance poseEarly(int entity) {
        Drawn known = instances.get(entity);
        if (known != null && known.placed == frameCount) {
            return known.scene.modelInstance;
        }
        Model model = world.get(entity, Model.class);
        Drawn drawn = model == null ? null : instances.update(entity, model, this);
        if (drawn == null || !parts(entity, drawn, model, libraryStamp)) {   // which may change its scene
            return null;
        }
        Matrix4 m = drawn.scene.modelInstance.transform;
        drawn.placed = frameCount;
        world.transforms().getInterpolatedWorldMatrix(entity, alpha, m);
        // As in the last frame, or in view now; when only its shadow comes into view, it has an old pose for a frame.
        boolean seen = drawn.seen || model.layer == nearLayer || !model.cull;
        if (!seen) {
            ModelLights ml = drawn.lights;
            scale.set(ml.localX, ml.localY, ml.localZ).mul(m);
            float x = scale.x;
            float y = scale.y;
            float z = scale.z;
            m.getScale(scale);
            float r = HANGING + ViewCulling.radius(ml.localRadius * Math.max(Math.abs(scale.x),
                    Math.max(Math.abs(scale.y), Math.abs(scale.z))), drawn.skinned);
            seen = lead.culling.inView(x, y, z, r);
            for (int v = 0; v < others.size && !seen; v++) {
                seen = others.get(v).culling.inView(x, y, z, r);
            }
        }
        animate(entity, drawn, seen);
        return drawn.scene.modelInstance;
    }

    /** Draws the colours of one of the other views into what is bound; after {@code draw}. */
    void drawView(PassView v) {
        use(v, 0f);
        if (empty) {
            drawEmpty(v);
            return;
        }
        beginInstancedFrame();
        for (int i = 0; i < instancedEntities.size; i++) {
            int entity = instancedEntities.get(i);
            addInstance(entity, world.get(entity, Model.class), modelStamp(), libraryStamp, alpha);
        }
        addRecordBatches(modelStamp(), libraryStamp, alpha);
        addCopies(modelStamp(), libraryStamp);
        drawColors(v, 0f);
        drawCalls = drawnCalls;
    }

    /** Ends a frame of views. */
    void endViews() {
        view = lead;   // what is asked between frames is about the main view
        assets = null;
        others.clear();
    }

    private boolean empty;   // the world has no models

    private void drawEmpty(PassView v) {
        v.drewSceneDepth = false;
        if (skyReady && v.look != RenderLook.WIRE) {
            sky.drawAlone(v.camera);
            drawCalls++;
        }
    }

    /** Makes a view the one that is worked on. */
    private void use(PassView v, float delta) {
        view = v;
        camera = v.camera;
        sky.background = v.background;
        frame.advance(delta, v.width, v.height, camera.near, camera.far);
        if (v != lead) {
            frame.window.prepare(v.window, camera, library);   // the renderer's opens towards the main camera only
        }
        if (scenes != null) {
            scenes.setCamera(camera);
        }
    }

    /** Draws what a view sees, with everything that is not a model of its own. */
    private void drawColors(PassView v, float delta) {
        Array<RenderableProvider> providers = scenes.getRenderableProviders();
        providers.clear();
        providers.addAll(v.onScreen);
        frame.hidden = v == lead && !taking && hidden.active() ? hidden : null;
        if (frame.hidden != null) {
            providers.add(hidden);
        }
        // after the shadow pass: instanced models and decals cast no shadow (F3-018)
        if (activeGroups.size > 0 || activeBatches.size > 0) {
            providers.add(instanced);
        }
        boolean wire = v.look == RenderLook.WIRE && wireframe != null;
        if (skyReady && !wire) {
            providers.add(sky);
        }
        boolean unlit = v.look == RenderLook.UNLIT;
        boolean shadows = v.shadows && !unlit;
        if (groundReady && shadows) {
            providers.add(groundShadows);
        }
        if (decalsReady) {
            providers.add(decals);
        }
        boolean sceneDepth = v.readsSceneDepth;
        boolean soft = softParticles && (library.depthFetch()
                || v.drewSceneDepth && frame.sceneDepthReady.getAsBoolean());
        for (int i = 0; i < billboards.size && !taking; i++) {
            BillboardDraw b = billboards.get(i);
            if (effects != null && delta > 0f) {
                lights.open(openLight, Math.max(0f, surroundings.light.intensity));
                b.source().light(openLight.r, openLight.g, openLight.b);
            }
            if (b.prepare(delta, camera, libraryStamp, assets.generation(), soft)) {
                providers.add(b);
                sceneDepth |= softParticles && b.wantsDepth();   // as for the light cones below
            }
        }
        if (!taking && lightCones.prepare(world, alpha, lights, v.culling, libraryStamp,
                library.depthFetch() || v.drewSceneDepth && frame.sceneDepthReady.getAsBoolean())) {
            providers.add(lightCones);
            sceneDepth = true;   // from the next frame on there is a copy to read, where one is needed
        }
        SunShadow map = shadows ? null : (SunShadow) lights.shadowLightThisFrame();
        if (map != null) {
            map.off = true;
        }
        if (unlit) {
            lights.setUnlit(true);
        }
        surroundings.setUnlit(unlit);
        if (lights.maps != null) {
            lights.maps.off = !shadows;
            lights.maps.show = v.look == RenderLook.CASCADES;
        }
        if (lights.lamps != null) {
            lights.view(v.camera, unlit, library.devMode());
            if (v == lead && !taking) {
                fullestBlock = lights.lamps.blocks.fullest;
            }
        }
        lights.skyIntensity = Math.max(0f, surroundings.light.intensity);
        if (screenFog != null) {
            screenFog.follow(v.camera, lights, unlit || wire || taking, shadows);
        }
        if (fog != null) {
            fog.draw(v.camera, lights, unlit || taking);
            occlusion.none();
            if (occlusion.on() && !unlit && !wire && !taking && frame.sceneDepthReady.getAsBoolean()) {
                if (frame.hidden != null) {
                    v.onScreen.add(hidden);
                }
                occlusion.draw(v.camera, v.width, v.height, firstPass, v.onScreen,
                        activeGroups.size > 0 || activeBatches.size > 0 ? firstInstanced : null,
                        shadows && lights.shadowing ? lights.directional.first().direction : null);
            }
        }
        sorter.shared = unlit || lights.lamps != null;
        if (wire) {
            wireframe.accept(true);
        }
        sorter.count = 0;
        scenes.renderColors();
        frame.hidden = null;
        drawOutlines(v.outlined, assets.generation());
        if (occlusion != null) {
            if (v.look == RenderLook.OCCLUSION) {
                occlusion.show();
            }
            occlusion.none();   // what is right before the camera is not in the first pass
        }
        if (v == lead && nearScenes.size > 0) {
            nearCamera.follow(camera, nearFieldOfView);
            scenes.setCamera(nearCamera);
            providers.clear();
            providers.addAll(nearScenes);
            scenes.renderColors();
            scenes.setCamera(camera);
        }
        if (wire) {
            wireframe.accept(false);
        }
        sorter.shared = false;
        if (unlit) {
            lights.setUnlit(false);
        }
        if (map != null) {
            map.off = false;
        }
        drawnCalls += sorter.count + outlineDraws;
        v.drewSceneDepth = sceneDepth;
    }

    /** Whether a part of a model shows the texture that a view draws into (F3-123). */
    private boolean showsTarget(Drawn drawn, Model model, PassView v) {
        for (int i = 0; i < drawn.parts.size; i++) {
            EmberMaterialAttribute a = drawn.parts.get(i);
            if (a.overrides != null && RenderAccess.hooks().table(a.overrides).hasTexture(v.target)
                    || a.material != null && RenderAccess.hooks().table(a.material).hasTexture(v.target)) {
                library.report("own-texture:" + v.target, "The view that draws the texture \"" + v.target + "\" sees "
                        + (model == null ? "fixed models" : "'" + model.asset + "'") + ", which shows it; the model is left out of that view");
                return true;
            }
        }
        return false;
    }

    /**
     * Whether instanced models (F3-018) also cast shadows (F3-080), from the graphics level (F3-083); off by
     * default. Instances culled from the camera's view cast none. Record batches ({@code ModelInstances}) never do.
     */
    public void setInstancedShadows(boolean enabled, boolean units) {
        instancedShadows = enabled;
        unitShadows = units;
    }

    /** The graphics level's shadow map size in pixels (F3-083), used while {@code Lighting.shadowMapSize} is 0. */
    public void setShadowMapSize(int size) {
        lights.setShadowMapSize(size);
    }

    /** The most lamps that reach one block of the main view (F3-156); 0 on a tier with slots. */
    private int fullestBlock;

    int fullestBlock() {
        return fullestBlock;
    }

    /** The graphics level's limits for the semirealistic tier's lamps (F3-156) and shadows (F3-155). */
    void setLampLimits(int most, int cascades, int spots, int points, int fogLevel, int occlusionLevel) {
        if (lights.lamps != null) {
            lights.lamps.levelMost = most;
        }
        if (fog != null) {
            fog.level = fogLevel;
            occlusion.level = occlusionLevel;
        }
        if (screenFog != null) {
            screenFog.level = fogLevel;
        }
        if (lights.maps != null) {
            lights.maps.levelCascades = cascades;
            lights.maps.spotLimit = spots;
            lights.maps.pointLimit = points;
        }
    }

    /** The graphics level's {@code detail} and {@code occlusionQueries} (F3-159). */
    void setLargeScenes(float detail, boolean occlusionQueries) {
        this.detail = detail;
        hidden.enabled = occlusionQueries;
    }

    /** What the platform has to draw under a condition (F3-159); null for nothing. */
    void setCondition(java.util.function.IntConsumer condition) {
        hidden.condition = condition;
    }

    /** Whether fixed models are joined (F3-159). */
    void setJoinFixed(boolean on) {
        if (joinFixed != on) {
            joinFixed = on;
            fixed.clear();
            templates.clear();
        }
    }

    /** Models and joined meshes that the GPU may leave out in the last frame, as walls hid them (F3-159). */
    int hiddenModels() {
        return hidden.hidden();
    }

    /** Entities that are drawn in joined meshes. */
    int joinedModels() {
        return fixed.members();
    }

    /** View culling on or off (F3-036, {@code EngineConfig.viewCulling}); on by default. */
    public void setViewCulling(boolean enabled) {
        cull = enabled;
    }

    /** Models (and instances) the colour pass skipped in the last frame. */
    public int culledModels() {
        return lead.culling.culled();
    }

    /** Changes when an asset may be another one than before: at a reload, or when a made model is unloaded (F3-109). */
    int modelStamp() {
        return assets.generation() + assets.unloads();
    }

    /**
     * Adds an instanced entity to its group (F3-018). False when the entity is drawn on its own instead (the group
     * draws per entity) or not at all (hidden, or the asset cannot be had: then it is skipped, true).
     */
    boolean addInstance(int entity, Model model, int generation, int stamp, float alpha) {
        return addInstance(entity, model, generation, stamp, alpha, null);
    }

    /** {@code place}: where it is, for something that is no entity. */
    private boolean addInstance(int entity, Model model, int generation, int stamp, float alpha, Matrix4 place) {
        if (model.asset == null) {
            return false;   // the usual path reports it
        }
        boolean baked = place == null && animator != null && animator.baked(world, entity);
        if (taking && (baked || place != null)) {
            return true;   // it moves (F3-154)
        }
        InstancedGroup group = group(entity, model, model.asset, baked, generation, stamp, null);
        if (group == null) {
            return true;
        }
        if (group.perEntity) {
            return false;
        }
        if (library.devMode() && place == null) {
            checkInstanceLimits(entity, model);
        }
        if (!model.visible) {
            return true;
        }
        boolean main = view == lead;
        float row = baked ? animator.bakedRow(entity, group.clips, main) : 0f;
        if (place != null) {
            scratch.set(place);
        } else {
            world.transforms().getInterpolatedWorldMatrix(entity, alpha, scratch);
        }
        ModelLights sphere = group.template.lights;
        scale.set(sphere.localX, sphere.localY, sphere.localZ).mul(scratch);
        float x = scale.x;
        float y = scale.y;
        float z = scale.z;
        scratch.getScale(scale);
        float r = sphere.localRadius * Math.max(Math.abs(scale.x), Math.max(Math.abs(scale.y), Math.abs(scale.z)));
        DetailLevels details = place == null ? world.get(entity, DetailLevels.class) : null;
        float share = 1f;
        if (details != null) {
            if (main && camera != null && !taking) {
                fades.choose(entity, details, onScreen(x, y, z, r), frame.delta);
            }
            DetailFades.State state = fades.get(entity);
            if (state != null && state.changing()) {   // the one that goes, in the points that the new one leaves
                InstancedGroup old = levelGroup(entity, model, details, state.from, group, baked, generation, stamp);
                InstancedGroup now = levelGroup(entity, model, details, details.level, group, baked, generation, stamp);
                share = old == now && state.from != DetailChoice.GONE && details.level != DetailChoice.GONE ? 1f
                        : state.shown();
                if (share < 1f && state.from != DetailChoice.GONE && view.showsLayer(model.layer)
                        && (!model.cull || view.culling.inView(x, y, z, ViewCulling.radius(r, baked)))) {
                    draw(entity, model, old, baked, generation, stamp, x, y, z,
                            old == group ? row : baked ? animator.bakedRow(entity, old.clips, false) : 0f, -share);
                }
            }
            if (details.level == DetailChoice.GONE) {
                view.culling.skipped();
                return true;
            }
            InstancedGroup level = levelGroup(entity, model, details, details.level, group, baked, generation, stamp);
            if (level != group) {
                group = level;
                row = baked ? animator.bakedRow(entity, group.clips, false) : 0f;
            }
        }
        r = ViewCulling.radius(r, baked);
        int mask = (baked ? unitShadows : instancedShadows) ? shadowMask(model.cull, x, y, z, r) : 0;
        if (mask != 0) {
            // A shadow does not show the difference, and on phones it costs as much as the model.
            String simpler = details == null ? null : DetailChoice.shadowAsset(details);
            InstancedGroup caster = simpler == null ? null
                    : group(entity, model, simpler, baked, generation, stamp, null);
            float pose = row;
            if (caster == null || caster.perEntity) {
                caster = group;
            } else if (baked && caster != group) {
                pose = animator.bakedRow(entity, caster.clips, false);
            }
            if (caster.shadowCount == 0) {
                shadowGroups.add(caster);
            }
            caster.addShadow(scratch, pose, mask);
        }
        if (!view.showsLayer(model.layer)) {
            return true;
        }
        if (model.cull && !view.culling.inView(x, y, z, r)) {
            view.culling.skipped();
            return true;
        }
        draw(entity, model, group, baked, generation, stamp, x, y, z, row, share >= 1f ? 0f : share);
        return true;
    }

    /** The group of a level (F3-159); {@code own}, the entity's own, when it has none or cannot be drawn. */
    private InstancedGroup levelGroup(int entity, Model model, DetailLevels d, int level, InstancedGroup own,
            boolean baked, int generation, int stamp) {
        String asset = level == 1 ? d.middle : level == 2 ? d.far : null;
        InstancedGroup group = asset == null || asset.equals(model.asset) ? null
                : group(entity, model, asset, baked, generation, stamp, null);
        return group == null || group.perEntity ? own : group;
    }

    /** Adds the copy at {@link #scratch}; {@code fade} is its share of a change between two levels, 0 for none. */
    private void draw(int entity, Model model, InstancedGroup group, boolean baked, int generation, int stamp, float x,
            float y, float z, float row, float fade) {
        ProbeState probe = surroundings.main(x, y, z);
        if (probe != null || fade != 0f) {   // things in a room, and those that change, have a draw of their own
            InstancedGroup other = group(entity, model, group.asset, baked, generation, stamp, probe, fade != 0f);
            group = other == null || other.perEntity ? group : other;
        }
        if (group.count == 0) {
            activeGroups.add(group);
        }
        group.add(scratch, row, model.tint, group.fading ? fade : 0f);
    }

    /**
     * The group of an asset with the model's material, ready to take copies; null when it cannot be drawn (release
     * builds, after logging).
     */
    private InstancedGroup group(int entity, Model model, String asset, boolean baked, int generation, int stamp,
            ProbeState probe) {
        return group(entity, model, asset, baked, generation, stamp, probe, false);
    }

    /** {@code fading}: for the copies that are changing between two levels of detail (F3-159). */
    private InstancedGroup group(int entity, Model model, String asset, boolean baked, int generation, int stamp,
            ProbeState probe, boolean fading) {
        ObjectMap<String, ObjectMap<String, InstancedGroup>> all = baked ? bakedGroups : groups;
        ObjectMap<String, InstancedGroup> byMaterial = all.get(asset);
        if (byMaterial == null) {
            byMaterial = new ObjectMap<>();
            all.put(asset, byMaterial);
        }
        String materialKey = model.material == null ? "" : model.material;
        materialKey = probe == null ? materialKey : probe.key(materialKey);
        materialKey = fading ? materialKey + "~" : materialKey;
        InstancedGroup group = byMaterial.get(materialKey);
        if (group == null) {
            group = new InstancedGroup(asset, model.material, baked);
            group.fading = fading;
            byMaterial.put(materialKey, group);
        }
        if (group.probe != probe) {
            group.probe = probe;
            for (int i = 0; group.template != null && i < group.template.parts.size; i++) {
                group.template.parts.get(i).probes = probe == null ? null : probe.alone;
            }
        }
        if (group.generation != generation) {
            int reloads = assets.generation();
            if (group.reloads != reloads || group.template == null
                    || resolve(entity, asset) != group.template.asset) {   // else another model was unloaded
                group.reset();
                group.reloads = reloads;
            }
            group.generation = generation;
        }
        if (group.template == null) {
            Object loaded = resolve(entity, asset);
            if (loaded == null) {
                return null;   // release build: logged, not drawn
            }
            group.template = new Drawn((SceneAsset) loaded);
        }
        if (group.checkedStamp != stamp || !Objects.equals(group.template.material, model.material)) {
            if (!parts(entity, group.template, model, stamp)) {
                return null;
            }
            group.checkedStamp = stamp;
            group.perEntity = !instanceable(entity, group);
        } else if (group.template.broken) {
            return null;
        } else if (group.count == 0 && group.shadowCount == 0) {
            refreshState(group.template);   // once a frame: setBlend and the others while playing (F3-077)
        }
        return group;
    }

    /** Whether the group can be drawn instanced: baked if skinned, and every part's shader lists "instanced". */
    private boolean instanceable(int entity, InstancedGroup group) {
        Drawn template = group.template;
        for (int i = 0; i < template.parts.size; i++) {
            EmberMaterialAttribute a = template.parts.get(i);
            a.overrides = null;
            a.flash = null;
            a.tint = null;
            a.lights = null;   // the sun, ambient light and fog only
            a.probes = group.probe == null ? null : group.probe.alone;
            a.fade = group.fading ? 1f : 0f;   // only that it does; each copy has its own share
            if (!a.entry.file.features().contains("instanced")) {
                library.report("instanced-shader:" + group.asset + ":" + a.entry.id, "Model '" + group.asset
                        + "' is instanced, but its shader '" + a.entry.id + "' does not list the feature \"instanced\";"
                        + " drawing it one entity at a time");
                return false;
            }
        }
        if (group.baked) {
            group.clips = BakedClips.of(template.scene.modelInstance.model);
            if (group.clips == null) {
                library.report("instanced-unbaked:" + group.asset, "BakedAnimator on entity " + entity + ": '"
                        + group.asset + "' has no baked clips; name them under \"bake\" in its manifest entry. Drawing "
                        + "it one entity at a time, in its rest pose");
                return false;
            }
            return true;
        }
        if (template.skinned) {
            library.report("instanced-skinned:" + group.asset, "Model '" + group.asset + "' is instanced, but it is "
                    + "skinned; drawing it one entity at a time. With a BakedAnimator it is drawn together with others");
            return false;
        }
        return true;
    }

    private static boolean skinned(Node node) {
        for (NodePart part : node.parts) {
            if (part.bones != null || part.invBoneBindTransforms != null) {
                return true;
            }
        }
        for (Node child : node.getChildren()) {
            if (skinned(child)) {
                return true;
            }
        }
        return false;
    }

    /** Dev runs: says once per model asset what an instanced model ignores, when the entity sets it anyway. */
    private void checkInstanceLimits(int entity, Model model) {
        String ignored = world.get(entity, MaterialParams.class) != null ? "MaterialParams"
                : world.get(entity, Outline.class) != null ? "an Outline"
                : model.flash.a > 0f ? "Model.flash" : null;
        if (ignored != null) {
            String name = world.name(entity);
            library.report("instanced-limits:" + model.asset + ":" + ignored, "Model on entity " + entity
                    + (name == null ? "" : " ('" + name + "')") + " is instanced, which ignores its " + ignored
                    + " (see Model.instanced)");
        }
    }

    /**
     * Adds a source of camera-facing quads (F3-031), such as the particles, drawn after the other transparent
     * materials; the source outlives the world pass's GL objects. Adding the same source twice does nothing.
     */
    public void addBillboards(BillboardSource source) {
        Objects.requireNonNull(source, "source");
        for (int i = 0; i < billboards.size; i++) {
            if (billboards.get(i).source() == source) {
                return;
            }
        }
        billboards.add(new BillboardDraw(library, source));
        source.bones(this);
        if (source instanceof EffectSink) {
            effects = (EffectSink) source;
            lights.setEffects(effects);
        }
    }

    @Override
    public boolean bone(int entity, String name, Matrix4 out) {
        Drawn drawn = instances.get(entity);
        Node node = drawn == null ? null : drawn.scene.modelInstance.getNode(name, true);
        if (node == null) {
            return false;
        }
        out.set(drawn.scene.modelInstance.transform).mul(node.globalTransform);
        return true;
    }

    @Override
    public String model(int entity) {
        return instances.get(entity) == null && !fixed.contains(entity) ? null : world.get(entity, Model.class).asset;
    }

    /** How far something on a bone may reach into the view while its owner is out of it, a lantern's light too. */
    private static final float HANGING = 5f;

    private final ModelAnimator.Poser poser = this::poseEarly;
    private int frameCount;
    private EffectSink effects;
    private boolean softParticles;
    private final com.badlogic.gdx.graphics.Color openLight = new com.badlogic.gdx.graphics.Color();
    private final Model copied = new Model();
    private final com.badlogic.gdx.math.Matrix4 copyPlace = new com.badlogic.gdx.math.Matrix4();

    /** Whether particles that ask for it fade out in front of what stands behind them (F3-120). */
    public void setSoftParticles(boolean on) {
        softParticles = on;
    }

    /** Copies of models that effects throw about (F3-120), as they were after the last frame's move. */
    private void addCopies(int generation, int stamp) {
        int n = effects == null ? 0 : effects.copies();
        for (int i = 0; i < n; i++) {
            copied.asset = effects.copyModel(i);
            copied.material = effects.copyMaterial(i);
            effects.copyAt(i, copyPlace);
            if (!addInstance(World.NONE, copied, generation, stamp, 1f, copyPlace)) {
                library.report("effect-model:" + copied.asset, "An effect draws copies of '" + copied.asset
                        + "', which cannot be drawn as instances (see the message before); it is left out");
            }
        }
    }

    /** Hands this frame's fog and shadow extras to the shaders (F3-073). */
    private void extras() {
        frame.extras = lights.extras;
        if (occlusion != null && occlusion.begin(stage.look, contactShadows)) {
            lights.extras.bits |= ExtrasAttribute.OCCLUSION;
        }
        if ((lights.extras.bits & ExtrasAttribute.FOG_PICTURES) != 0) {
            blurs.prepare(stage.look);
        }
    }

    /** The renderer's ground shade (F3-147). */
    void setGroundShade(ShadePicture shade) {
        frame.shade = shade;
    }

    /** Where decals come from (F3-018); the renderer's, so they outlive the world pass's GL objects. */
    public void setDecals(DecalPool pool) {
        this.decalPool = Objects.requireNonNull(pool, "pool");
        if (decals != null) {
            decals.dispose();
            decals = null;
        }
    }

    /**
     * Collects this frame's record batches (F3-080): each visible {@code ModelInstances} with records whose shaders
     * can draw them, culled by its bounds as a whole. Batches of components no longer in the world give their meshes
     * back to the pool.
     */
    private void addRecordBatches(int generation, int stamp, float alpha) {
        batchFrame++;
        activeBatches.clear();
        IntArray entities = recordFamily.entities();
        for (int i = 0; i < entities.size; i++) {
            int entity = entities.get(i);
            dev.ember3d.render.ModelInstances c = world.get(entity, dev.ember3d.render.ModelInstances.class);
            RecordBatch b = batches.get(c);
            if (b == null) {
                b = new RecordBatch(c);
                batches.put(c, b);
            }
            b.seen = batchFrame;
            if (!c.visible || c.count() == 0 || c.model == null) {
                continue;
            }
            if (b.generation != generation || !c.model.equals(b.asset)) {
                int reloads = assets.generation();
                if (b.reloads != reloads || b.template == null || !c.model.equals(b.asset)
                        || resolve(entity, c.model) != b.template.asset) {
                    b.release(recordPool, firstRecordPool);
                    b.reloads = reloads;
                }
                b.generation = generation;
            }
            if (b.template == null) {
                Object asset = resolve(entity, c.model);
                if (asset == null) {
                    continue;   // release build: logged, not drawn
                }
                b.template = new Drawn((SceneAsset) asset);
                b.asset = c.model;
            }
            b.model.asset = c.model;
            b.model.material = c.material;
            if (b.checkedStamp != stamp || !Objects.equals(b.template.material, c.material)) {
                if (!parts(entity, b.template, b.model, stamp)) {
                    continue;
                }
                b.checkedStamp = stamp;
                b.drawable = recordable(entity, b);
            } else if (b.template.broken) {
                continue;
            } else {
                refreshState(b.template);
            }
            if (!b.drawable) {
                continue;
            }
            world.transforms().getInterpolatedWorldMatrix(entity, alpha, scratch);
            scratch.getTranslation(scale);
            b.world.setToTranslation(scale);
            if (c.bounds.isValid()) {
                c.bounds.getCenter(boundsCentre).add(scale);
                float r = c.bounds.getDimensions(scale).len() * 0.5f;
                if (!view.culling.inView(boundsCentre.x, boundsCentre.y, boundsCentre.z, r)) {
                    view.culling.skipped();
                    continue;
                }
            }
            activeBatches.add(b);
        }
        if (batches.size > entities.size) {
            com.badlogic.gdx.utils.IdentityMap.Values<RecordBatch> all = batches.values();
            while (all.hasNext()) {
                RecordBatch b = all.next();
                if (b.seen != batchFrame) {
                    b.release(recordPool, firstRecordPool);
                    all.remove();
                }
            }
        }
    }

    /**
     * Whether a record batch can be drawn: every part's shader lists "instanced" and the model is not skinned. Dev runs
     * report the material whose shader cannot (F3-080), once.
     */
    private boolean recordable(int entity, RecordBatch batch) {
        Drawn template = batch.template;
        for (int i = 0; i < template.parts.size; i++) {
            EmberMaterialAttribute a = template.parts.get(i);
            a.flash = null;
            a.tint = null;
            a.lights = null;   // the sun, ambient light and fog only
            if (!a.entry.file.features().contains("instanced")) {
                String material = a.material == null || a.material.id() == null ? "(the model's own)"
                        : "'" + a.material.id() + "'";
                library.report("records-shader:" + batch.asset + ":" + a.entry.id, "ModelInstances on entity "
                        + entity + " draws '" + batch.asset + "' with material " + material + ", whose shader '"
                        + a.entry.id + "' does not list the feature \"instanced\"; not drawn");
                return false;
            }
        }
        for (Node node : template.scene.modelInstance.model.nodes) {
            if (skinned(node)) {
                library.report("records-skinned:" + batch.asset, "ModelInstances on entity " + entity + " draws '"
                        + batch.asset + "', which is skinned; not drawn");
                return false;
            }
        }
        return true;
    }

    /** Record batches drawn in the last frame, and those kept (tests, debug). */
    int recordBatchCount() {
        return activeBatches.size;
    }

    int keptRecordBatches() {
        return batches.size;
    }

    /** Gives every record batch's meshes back to the pool. */
    private void clearBatches() {
        for (RecordBatch b : batches.values()) {
            b.release(recordPool, firstRecordPool);
        }
        batches.clear();
        activeBatches.clear();
    }

    /** Empties the instanced groups for a new frame. */
    void beginInstancedFrame() {
        for (int i = 0; i < activeGroups.size; i++) {
            activeGroups.get(i).count = 0;
        }
        activeGroups.clear();
        for (int i = 0; i < shadowGroups.size; i++) {
            shadowGroups.get(i).shadowCount = 0;
        }
        shadowGroups.clear();
    }

    /** The libGDX material of the first part of an instanced group's model, or null (tests). */
    com.badlogic.gdx.graphics.g3d.Material instancedMaterial(String asset, String material) {
        ObjectMap<String, InstancedGroup> byMaterial = groups.get(asset);
        InstancedGroup group = byMaterial == null ? null : byMaterial.get(material == null ? "" : material);
        return group == null || group.template == null || group.template.partMaterials.isEmpty() ? null
                : group.template.partMaterials.first();
    }

    /** Culls and picks detail levels for this camera without drawing (tests). */
    void cullWith(PerspectiveCamera camera) {
        this.camera = camera;
        view.culling.begin(camera);
    }

    /** Instanced groups drawn in the last frame (tests, debug). */
    int instancedGroupCount() {
        return activeGroups.size;
    }

    private static void clear(ObjectMap<String, ObjectMap<String, InstancedGroup>> groups) {
        for (ObjectMap<String, InstancedGroup> byMaterial : groups.values()) {
            for (InstancedGroup g : byMaterial.values()) {
                g.dispose();
            }
        }
        groups.clear();
    }

    private void clearGroups() {
        clear(groups);
        clear(bakedGroups);
        shadowGroups.clear();
        activeGroups.clear();
    }

    /**
     * Whether the last {@link #draw} drew a model whose shader reads the scene depth (F3-016); the renderer then
     * draws the next frame into the scene target.
     */
    public boolean drewSceneDepth() {
        return lead.drewSceneDepth;
    }

    /** Where {@code sceneDepth} shaders get the scene depth from (F3-016); the supplier returns null for none. */
    public void setSceneDepth(java.util.function.Supplier<com.badlogic.gdx.graphics.Texture> sceneDepth,
            java.util.function.BooleanSupplier ready) {
        frame.sceneDepthReady = Objects.requireNonNull(ready, "ready");
        frame.sceneDepth = Objects.requireNonNull(sceneDepth, "sceneDepth");
    }

    /**
     * The outline pass (F3-015): the outlined models again with the outline shader, front faces culled, on their
     * outline meshes (averaged normals).
     */
    private void drawOutlines(Array<Drawn> outlined, int generation) {
        outlineDraws = 0;
        if (outlined.size == 0) {
            return;
        }
        if (outlineBatch == null) {
            outlineBatch = new ModelBatch(shaders);
        }
        outlineBatch.begin(camera);
        for (int i = 0; i < outlined.size; i++) {
            Drawn drawn = outlined.get(i);
            int start = outlineRenderables.size;
            drawn.scene.modelInstance.getRenderables(outlineRenderables, outlinePool);
            for (int j = start; j < outlineRenderables.size; j++) {
                Renderable r = outlineRenderables.get(j);
                r.meshPart.mesh = outlineMeshes.get(r.meshPart.mesh, generation);
                r.material = drawn.outlineMaterial;
                r.environment = scenes.environment;
                r.shader = null;
                outlineBatch.render(r);
            }
        }
        outlineBatch.end();
        outlineDraws = outlineRenderables.size;
        outlinePool.freeAll(outlineRenderables);
        outlineRenderables.clear();
    }

    /** The outline's width, checked: dev runs throw on a negative or NaN width; release builds treat it as 0. */
    private float outlineWidth(int entity, Outline outline) {
        if (outline.width >= 0f) {
            return outline.width;
        }
        String name = world.name(entity);
        String message = "Outline on entity " + entity + (name == null ? "" : " ('" + name + "')")
                + ": width must be >= 0, got " + outline.width;
        if (library.devMode()) {
            throw new IllegalStateException(message);
        }
        library.report("outline:" + entity, message + " (not drawn)");
        return 0f;
    }

    /** Sets up the drawn model's outline material and this frame's colour and width; false if it cannot be made. */
    private boolean outlineMaterial(int entity, Drawn drawn, Outline outline) {
        if (drawn.outlineStamp != libraryStamp) {
            ShaderEntry entry = entry(entity, MaterialLibrary.OUTLINE_SHADER, "Outline");
            if (entry == null) {
                return false;
            }
            drawn.outline = RenderAccess.hooks().newMaterial(null, entry.file);
            EmberMaterialAttribute a = new EmberMaterialAttribute();
            a.entity = entity;
            a.entry = entry;
            a.material = drawn.outline;
            drawn.outlineMaterial = new com.badlogic.gdx.graphics.g3d.Material(a,
                    IntAttribute.createCullFace(GL20.GL_FRONT), new DepthTestAttribute(GL20.GL_LEQUAL, true));
            drawn.outlineStamp = libraryStamp;
        }
        ParamTable table = RenderAccess.hooks().table(drawn.outline);
        Color c = outline.color;
        table.set("outlineColor", 4, true, c.r, c.g, c.b, 1f);
        table.set("outlineWidth", 1, false, outline.width, 0f, 0f, 0f);
        boolean opens = false;
        for (int i = 0; i < drawn.parts.size; i++) {
            opens |= drawn.parts.get(i).seeThrough();
        }
        table.set(dev.ember3d.assets.internal.ShaderFiles.SEE_THROUGH, 1, false, opens ? 1f : 0f, 0f, 0f, 0f);
        return true;
    }

    /** Outline meshes made (tests, debug). */
    int outlineMeshCount() {
        return outlineMeshes.count();
    }

    /** Sets up the frame; false when there is nothing to draw (then no GL objects are made). */
    private boolean prepare(World world, Assets assets) {
        if (world != this.world) {
            instances.clear();
            fades.clear();
            fixed.worldChanged();
            templates.clear();
            clearGroups();
            decalPool.clear();   // decals belong to the world they were placed in (F3-018)
            if (frame.shade != null) {
                frame.shade.worldChanged();
            }
            for (int i = 0; i < billboards.size; i++) {
                billboards.get(i).source().clear();   // and so do particles (F3-031)
            }
            clearBatches();
            this.world = world;
            this.family = world.family(Transform.class, Model.class);
            this.recordFamily = world.family(Transform.class, dev.ember3d.render.ModelInstances.class);
        }
        if (family.size() == 0 && recordFamily.size() == 0) {
            instances.clear();   // nothing to draw: no GL work, and no GL objects until the first model
            return false;
        }
        bind(world, assets);
        library.bind(assets);
        if (scenes == null) {
            create();
        }
        int stamp = library.stamp();
        if (stamp != libraryStamp) {
            if (firstPass != null) {
                firstPass.invalidate();
            }
            shaders.invalidate();   // hot reload or a new default shader: compile again from the new sources
            libraryStamp = stamp;
        }
        return true;
    }

    /**
     * Gives the world pass its camera, lighting and clear colour before the first {@link #draw}, so
     * {@link #warmUp} works in a scene's {@code enter} (F3-026; before, it waited for a first frame).
     */
    void setWireframe(java.util.function.Consumer<Boolean> wireframe) {
        this.wireframe = wireframe;
    }

    void setView(PerspectiveCamera camera, Lighting lighting, Color clearColor) {
        this.camera = camera;
        this.viewLighting = lighting;
        this.viewClearColor = clearColor;
    }

    /**
     * Compiles the shader variants the world's models need now ({@code Materials.warmUp}): colour, shadow and outline
     * variants, skinned ones included (F3-026). Needs a GL context and the view ({@link #setView} or a first
     * {@link #draw}); does nothing otherwise.
     */
    void warmUp(World world) {
        if (Gdx.gl == null || camera == null || library.assets() == null) {
            return;
        }
        Assets a = library.assets();
        if (!prepare(world, a)) {
            return;
        }
        prepareWindow(camera);
        if (viewLighting != null) {   // the lights decide the variants (counts, shadow map)
            contactShadows = Math.max(0f, Math.min(2f, viewLighting.contactShadows));
            lights.update(world, 1f, viewLighting, camera, viewClearColor, library.devMode(), scenes.environment,
                    stage);
            extras();
            if (lights.maps != null) {
                lights.maps.cascades.invalidate();   // they were moved, but nothing was drawn
            }
            sky.prepare();
            scenes.environment.shadowMap = lights.shadowLightThisFrame();   // as the shadow pass sets it
        }
        Array<Renderable> renderables = new Array<>();
        Pool<Renderable> pool = new Pool<>() {
            @Override
            protected Renderable newObject() {
                return new Renderable();
            }
        };
        int before = shaders.compiledCount();
        warmed.clear();
        surroundings.gather(world);
        beginFixed(family.entities());
        Array<Renderable> fading = new Array<>();
        Array<Renderable> outlines = new Array<>();
        instances.beginFrame(a.generation());
        IntArray entities = family.entities();
        for (int i = 0; i < entities.size; i++) {
            int entity = entities.get(i);
            Model model = world.get(entity, Model.class);
            if (model.fixed && joinFixed && fixed.holds(world, entity, model)) {
                continue;
            }
            if (model.instanced && model.node == null && model.asset != null
                    && warmUpInstanced(entity, model, renderables, pool)) {
                continue;
            }
            Drawn drawn = instances.update(entity, model, this);
            if (drawn == null || !parts(entity, drawn, model, libraryStamp)) {
                continue;
            }
            int start = renderables.size;
            drawn.scene.modelInstance.getRenderables(renderables, pool);
            if (model.shown < 1f) {   // fading is a variant of its own (F3-161)
                for (int j = start; j < renderables.size; j++) {
                    fading.add(renderables.get(j));
                }
            }
            DetailLevels details = world.get(entity, DetailLevels.class);
            if (details != null) {
                warmUpLevels(entity, model, details, renderables, fading, pool);
            }
            Outline outline = world.get(entity, Outline.class);
            if (outline != null && outline.width > 0f && outlineMaterial(entity, drawn, outline)) {
                for (int j = start; j < renderables.size; j++) {
                    Renderable o = pool.obtain().set(renderables.get(j));
                    o.meshPart.mesh = outlineMeshes.get(o.meshPart.mesh, a.generation());
                    o.material = drawn.outlineMaterial;
                    o.shader = null;
                    outlines.add(o);
                }
            }
        }
        instances.endFrame();
        for (int i = 0; i < fixed.batches().size; i++) {
            fixed.batches().get(i).drawn.scene.modelInstance.getRenderables(renderables, pool);
        }
        int depth = 0;
        for (Renderable r : renderables) {
            r.environment = scenes.environment;
            shaders.getShader(r);
            if (occlusion != null && occlusion.on()) {
                firstPass.warmUp(r);
            }
            if (shaders.window(r) == EmberShaderProvider.WINDOW_SPLIT) {
                shaders.windowDepthShader(r);
            }
            if (depthShaders != null && (!EmberShaderProvider.instanced(r) || instancedShadows
                    || BakedPart.of(r) != null && unitShadows)) {   // the shadow pass (F3-026: skinned models were compiled while drawn)
                com.badlogic.gdx.graphics.g3d.Shader shadow = depthShaders.getShader(r);
                if (!depthCompiled.contains(shadow, true)) {
                    depthCompiled.add(shadow);
                    depth++;
                }
            }
        }
        for (Renderable r : outlines) {
            r.environment = scenes.environment;
            shaders.getShader(r);
        }
        for (Renderable r : fading) {
            EmberMaterialAttribute part = (EmberMaterialAttribute) r.material.get(EmberMaterialAttribute.TYPE);
            part.fade = 1f;
            r.environment = scenes.environment;
            shaders.getShader(r);
            if (occlusion != null && occlusion.on()) {
                firstPass.warmUp(r);
            }
            part.fade = 0f;
        }
        pool.freeAll(renderables);
        pool.freeAll(outlines);
        LOG.info("Warmed up " + (shaders.compiledCount() - before) + " shader variants (" + shaders.variantCount()
                + " compiled) and " + depth + " shadow variants");
        this.assets = null;
    }

    /** The simpler models of an entity (F3-159), and that they and its own change into each other. */
    private void warmUpLevels(int entity, Model model, DetailLevels d, Array<Renderable> renderables,
            Array<Renderable> fading, Pool<Renderable> pool) {
        String key = "levels|" + model.asset + '|' + model.material + '|' + d.middle + '|' + d.far;
        if (templates.containsKey(key)) {
            return;
        }
        for (int level = 0; level < DetailChoice.GONE; level++) {
            String asset = level == 0 ? model.asset : level == 1 ? d.middle : d.far;
            Object loaded = asset == null ? null : resolve(entity, asset);
            if (loaded == null) {
                continue;
            }
            Drawn drawn = new Drawn((SceneAsset) loaded, level == 0 ? model.node : null);
            if (!parts(entity, drawn, model, libraryStamp)) {
                continue;
            }
            templates.put(key, drawn);
            if (level > 0) {
                drawn.scene.modelInstance.getRenderables(renderables, pool);
            }
            if (d.blend > 0f) {
                drawn.scene.modelInstance.getRenderables(fading, pool);
            }
        }
    }

    /** The parts of an instanced model and of its detail levels, once each; false when it is drawn by itself. */
    private boolean warmUpInstanced(int entity, Model model, Array<Renderable> renderables, Pool<Renderable> pool) {
        boolean baked = animator != null && animator.baked(world, entity);
        DetailLevels d = world.get(entity, DetailLevels.class);
        for (int level = 0; level < 3; level++) {
            String asset = level == 0 ? model.asset : d == null ? null : level == 1 ? d.middle : d.far;
            InstancedGroup group = asset == null ? null
                    : group(entity, model, asset, baked, modelStamp(), libraryStamp, null);
            if (group != null && group.perEntity) {
                if (level == 0) {
                    return false;
                }
            } else if (group != null && !warmed.contains(group, true)) {
                warmed.add(group);
                group.renderables(renderables, pool, InstancedGroup.Pass.COLOURS);
                InstancedGroup fading = d == null || !(d.blend > 0f) ? null
                        : group(entity, model, asset, baked, modelStamp(), libraryStamp, null, true);
                if (fading != null && !fading.perEntity) {   // F3-159
                    fading.renderables(renderables, pool, InstancedGroup.Pass.COLOURS);
                }
            }
        }
        return true;
    }

    /**
     * Resolves the parts' shaders and materials when needed and sets this frame's overrides. False when the entity
     * cannot be drawn (release builds, after logging).
     */
    boolean parts(int entity, Drawn drawn, Model model, int stamp) {
        if (drawn.stamp != stamp || !Objects.equals(drawn.material, model.material)) {
            if (drawn.stamp != Integer.MIN_VALUE) {
                drawn.scene = drawn.newScene();   // fresh copies of the glTF materials
            }
            drawn.stamp = stamp;
            drawn.material = model.material;
            drawn.parts.clear();
            drawn.partMaterials.clear();
            drawn.readsSceneDepth = false;
            drawn.broken = !resolve(entity, drawn, model);
            drawn.hides = !drawn.broken && hides(drawn);
        }
        if (drawn.broken) {
            return false;
        }
        MaterialParams overrides = entity == World.NONE ? null : world.get(entity, MaterialParams.class);
        for (int i = 0; i < drawn.parts.size; i++) {
            EmberMaterialAttribute a = drawn.parts.get(i);
            a.overrides = overrides;
            a.flash = model.flash;
            a.tint = model.tint;
        }
        refreshState(drawn);
        return true;
    }

    /** Whether all parts stay in the model's box and are drawn in the usual order, so that a wall can hide it (F3-159). */
    private static boolean hides(Drawn drawn) {
        for (int i = 0; i < drawn.parts.size; i++) {
            EmberMaterialAttribute a = drawn.parts.get(i);
            if (a.entry.moves || a.queue != 0 || a.material != null && !a.material.depthTest()) {
                return false;
            }
        }
        return true;
    }

    /**
     * Applies the render state of every part whose material changed it since (blend, cull, depth, queue), or that a
     * smooth see-through window blends or no longer blends (F3-081).
     */
    private void refreshState(Drawn drawn) {
        boolean smooth = frame.window.active && frame.window.style == SeeThroughWindow.Style.SMOOTH;
        for (int i = 0; i < drawn.parts.size; i++) {
            EmberMaterialAttribute a = drawn.parts.get(i);
            if (a.material == null) {
                continue;
            }
            boolean blend = smooth && a.material.blend() == Material.Blend.OPAQUE && a.seeThrough();
            if (blend != a.smoothWindow || RenderAccess.hooks().stateVersion(a.material) != a.stateVersion) {
                a.smoothWindow = blend;
                applyState(drawn.partMaterials.get(i), a);
            }
        }
    }

    /** Chooses each part's material and shader (see {@link Model}); false if one is missing in a release build. */
    private boolean resolve(int entity, Drawn drawn, Model model) {
        Material forAll = null;
        ShaderEntry forAllEntry = null;
        if (model.material != null) {
            forAll = material(entity, model.material);
            forAllEntry = forAll == null ? null : entry(entity, forAll.shader(), model.material);
            if (forAllEntry == null) {
                return false;
            }
        }
        ObjectMap<String, String> extras = library.extrasMaterials(drawn.asset, WorldPass::readExtras);
        nodes.clear();
        nodes.addAll(drawn.scene.modelInstance.nodes);
        while (nodes.size > 0) {
            Node node = nodes.pop();
            for (Node child : node.getChildren()) {
                nodes.add(child);
            }
            for (NodePart part : node.parts) {
                com.badlogic.gdx.graphics.g3d.Material m = part.material;
                if (m == null || m.has(EmberMaterialAttribute.TYPE)) {
                    continue;   // a material shared by several parts is resolved once
                }
                Material material = forAll;
                ShaderEntry entry = forAllEntry;
                if (material == null) {
                    String named = m.id == null ? null : extras.get(m.id);
                    if (named == null && m.id != null && library.hasMaterialAsset("material." + m.id)) {
                        named = "material." + m.id;
                    }
                    if (named != null) {
                        material = material(entity, named);
                        entry = material == null ? null : entry(entity, material.shader(), named);
                        if (entry == null) {
                            return false;
                        }
                    }
                }
                if (entry == null) {
                    entry = entry(entity, library.defaultShader(), "EngineConfig.defaultShader");
                    if (entry == null) {
                        return false;
                    }
                }
                EmberMaterialAttribute a = new EmberMaterialAttribute();
                a.entity = entity;
                a.entry = entry;
                a.material = material;
                a.lights = drawn.lights;
                a.corners = library.has(RenderFeature.DARK_CORNERS) && hasCorners(drawn.asset, m.id)
                        && (material == null || material.blend() == Material.Blend.OPAQUE);
                m.set(a);
                drawn.parts.add(a);
                drawn.partMaterials.add(m);
                if (material != null) {
                    applyState(m, a);
                }
                if (entry.file.readsSceneDepth()) {
                    drawn.readsSceneDepth = true;
                    if (library.devMode() && (material == null || material.blend() == Material.Blend.OPAQUE)) {
                        String what = material == null ? "The default shader '" + entry.file.id() + "'"
                                : "Material " + (material.id() == null ? "(made in code)" : "'" + material.id() + "'")
                                        + " uses shader '" + entry.file.id() + "', which";
                        library.report("scene-depth-opaque:" + entry.file.id() + ":" + material,
                                what + " reads the scene depth: make it transparent (blend alpha, depthWrite false),"
                                        + " or it sees only part of the scene");
                    }
                }
            }
        }
        return true;
    }

    /** The material's render state as libGDX attributes on the part's material. */
    private static void applyState(com.badlogic.gdx.graphics.g3d.Material m, EmberMaterialAttribute a) {
        Material material = a.material;
        switch (material.blend()) {
            case OPAQUE -> {
                if (a.smoothWindow) {
                    m.set(new BlendingAttribute(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA, 1f));
                } else {
                    m.remove(BlendingAttribute.Type);
                }
            }
            case ALPHA -> m.set(new BlendingAttribute(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA, 1f));
            case ADDITIVE -> m.set(new BlendingAttribute(GL20.GL_SRC_ALPHA, GL20.GL_ONE, 1f));
            case MULTIPLY -> m.set(new BlendingAttribute(GL20.GL_DST_COLOR, GL20.GL_ZERO, 1f));
        }
        int cull = switch (material.cull()) {
            case BACK -> GL20.GL_BACK;
            case FRONT -> GL20.GL_FRONT;
            case NONE -> 0;
        };
        m.set(IntAttribute.createCullFace(cull));
        m.set(new DepthTestAttribute(material.depthTest() ? GL20.GL_LEQUAL : 0, material.depthWrite()));
        a.queue = material.queue();
        a.stateVersion = RenderAccess.hooks().stateVersion(material);
    }

    private Material material(int entity, String materialId) {
        try {
            return library.get(materialId);
        } catch (RuntimeException e) {
            fail(entity, "material:" + materialId, "uses material '" + materialId + "': " + e.getMessage(), e);
            return null;
        }
    }

    private ShaderEntry entry(int entity, String shaderId, String from) {
        try {
            return library.entry(shaderId);
        } catch (RuntimeException e) {
            fail(entity, "shader:" + shaderId, "uses shader '" + shaderId + "' (from " + from + "): " + e.getMessage(),
                    e);
            return null;
        }
    }

    /** Whether the importer baked dark corners into the parts with this glTF material: {@code extras.ember.corners}. */
    private static boolean hasCorners(Object asset, String name) {
        GLTF data = ((SceneAsset) asset).data;
        if (name == null || data == null || data.materials == null) {
            return false;
        }
        for (GLTFMaterial m : data.materials) {
            if (name.equals(m.name) && m.extras != null && m.extras.value != null) {
                JsonValue ember = m.extras.value.get("ember");
                return ember != null && ember.isObject() && ember.getBoolean("corners", false);
            }
        }
        return false;
    }

    /** {@code extras.ember.material} of the asset's glTF materials, by glTF material name. */
    private static ObjectMap<String, String> readExtras(Object asset) {
        ObjectMap<String, String> map = new ObjectMap<>();
        GLTF data = ((SceneAsset) asset).data;
        if (data == null || data.materials == null) {
            return map;
        }
        for (GLTFMaterial m : data.materials) {
            if (m.name == null || m.extras == null || m.extras.value == null) {
                continue;
            }
            JsonValue ember = m.extras.value.get("ember");
            if (ember != null && ember.isObject()) {
                String id = ember.getString("material", null);
                if (id != null) {
                    map.put(m.name, id);
                }
            }
        }
        return map;
    }

    /** Sets the world and assets that {@link #resolve} reports against; tests call it directly. */
    void bind(World world, Assets assets) {
        this.world = world;
        this.assets = assets;
        library.bind(assets);
    }

    /** Draw calls of the last {@link #draw}. */
    public int drawCalls() {
        return drawCalls;
    }

    /** The order for {@link HiddenThings}; see there. */
    static int stage(HiddenThings hidden, EmberShaderProvider shaders, Renderable r) {
        return Sorter.stage(hidden, shaders, r);
    }

    /** Live model instances (dev tools, tests). */
    public int instanceCount() {
        return instances.size();
    }

    /** Compiled shader variants alive now (dev tools, tests). */
    public int shaderVariants() {
        return shaders == null ? 0 : shaders.variantCount() + (firstPass == null ? 0 : firstPass.variantCount());
    }

    /** A model instance for the world pass (F3-021: one node when {@code node} is set; a missing node is reported). */
    private Drawn drawn(Object asset, String node) {
        SceneAsset scene = (SceneAsset) asset;
        if (node != null && scene.scene.model.getNode(node, true) == null) {
            String message = "Model node '" + node + "' is not in its asset";
            if (library.devMode()) {
                throw new IllegalStateException(message);
            }
            if (reported.add("node:" + node)) {
                LOG.error(message + "; the entity is not drawn");
            }
        }
        return new Drawn(scene, node);
    }

    @Override
    public Object resolve(int entity, String assetId) {
        if (assetId == null) {
            return fail(entity, "", "has no asset ID", null);
        }
        if (library.devMode()) {
            try {
                return assets.get(assetId, SceneAsset.class);
            } catch (RuntimeException e) {
                return fail(entity, assetId, "names '" + assetId + "': " + e.getMessage(), e);
            }
        }
        if (!assets.contains(assetId) || !assets.isLoaded(assetId)) {
            String why = assets.contains(assetId) ? "not loaded (its group is not loaded)" : "not in the manifest";
            return fail(entity, assetId, "names '" + assetId + "', which is " + why, null);
        }
        try {
            return assets.get(assetId, SceneAsset.class);
        } catch (RuntimeException e) {
            return fail(entity, assetId, "names '" + assetId + "': " + e.getMessage(), e);
        }
    }

    private Object fail(int entity, String key, String problem, RuntimeException cause) {
        String name = entity == World.NONE ? "an effect" : world.name(entity);
        String message = "Model on entity " + entity + (name == null ? "" : " ('" + name + "')") + " " + problem;
        if (library.devMode()) {
            throw new IllegalStateException(message, cause);
        }
        if (reported.add(key)) {
            LOG.error(message + "; the entity is not drawn");
        }
        return null;
    }

    /** The most joints a skinned model may have (spike S3-07). */
    static final int MAX_BONES = 48;

    private void create() {
        PBRShaderConfig config = PBRShaderProvider.createDefaultConfig();
        config.glslVersion = Glsl.versionPrefix();
        // gdx-gltf's default is 12 bones; game characters have 30-45 (KayKit's 41, spike S3-07). 48 bones are 192 vertex
        // uniform vectors, inside the 256 every OpenGL ES 3.0 device has.
        config.numBones = MAX_BONES;
        SceneLights.Slots slots = lights.slots();
        config.numDirectionalLights = slots.directional;
        config.numPointLights = slots.point;
        config.numSpotLights = slots.spot;
        shaders = new EmberShaderProvider(config, library, frame);
        sorter = new Sorter(sky, shaders, hidden);
        firstPass = occlusion == null ? null : new FirstPass(config, library, frame, hidden);
        library.setVariantCounter(shaders::variantCount);
        depthShaders = new EmberDepthShaders(config.numBones);
        scenes = new SceneManager(shaders, depthShaders, sorter);
        scenes.setCamera(camera);
    }

    @Override
    public void dispose() {
        instances.clear();
        fades.clear();
        fixed.dispose();
        templates.clear();
        hidden.dispose();
        clearGroups();
        clearBatches();
        recordPool.dispose();
        firstRecordPool.dispose();
        if (decals != null) {
            decals.dispose();
            decals = null;
        }
        for (int i = 0; i < billboards.size; i++) {
            billboards.get(i).dispose();   // GL objects only: the sources stay, and are drawn again when needed
        }
        if (scenes != null) {
            scenes.environment.clear();   // the shadow light is the lights' to dispose
        }
        lights.dispose();
        surroundings.dispose();
        sky.dispose();
        night.dispose();
        if (fog != null) {
            fog.dispose();
        }
        if (screenFog != null) {
            screenFog.dispose();
        }
        if (occlusion != null) {
            occlusion.dispose();
        }
        if (firstPass != null) {
            firstPass.dispose();
            firstPass = null;
        }
        groundShadows.dispose();
        lightCones.dispose();
        blurs.dispose();
        outlineMeshes.dispose();
        if (outlineBatch != null) {
            outlineBatch.dispose();
            outlineBatch = null;
        }
        if (scenes != null) {
            scenes.dispose();   // disposes the shader providers too
            scenes = null;
            shaders = null;
        }
        world = null;
        family = null;
        recordFamily = null;
    }
}
