package dev.ember3d.data;

import com.badlogic.gdx.utils.reflect.ClassReflection;
import com.badlogic.gdx.utils.reflect.Field;
import dev.ember3d.animation.AnimationLayer;
import dev.ember3d.animation.AnimationStates;
import dev.ember3d.animation.Animator;
import dev.ember3d.animation.BakedAnimator;
import dev.ember3d.animation.BoneAttachment;
import dev.ember3d.animation.RootMotion;
import dev.ember3d.audio.SoundEmitter;
import dev.ember3d.camera.CameraShake;
import dev.ember3d.camera.CameraZone;
import dev.ember3d.camera.FirstPersonCamera;
import dev.ember3d.camera.FollowCamera;
import dev.ember3d.collision.Collider;
import dev.ember3d.collision.Mover;
import dev.ember3d.camera.OrbitCamera;
import dev.ember3d.camera.ShoulderCamera;
import dev.ember3d.camera.SideCamera;
import dev.ember3d.camera.StrategyCamera;
import dev.ember3d.camera.TopDownCamera;
import dev.ember3d.camera.ViewModel;
import dev.ember3d.camera.ViewSight;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.Transform;
import dev.ember3d.particles.Beam;
import dev.ember3d.particles.BladeTrail;
import dev.ember3d.particles.EffectSource;
import dev.ember3d.particles.ParticleEmitter;
import dev.ember3d.particles.Trail;
import dev.ember3d.render.DetailLevels;
import dev.ember3d.render.DirectionalLight;
import dev.ember3d.render.EnvironmentArea;
import dev.ember3d.render.Flicker;
import dev.ember3d.render.FogVolume;
import dev.ember3d.render.GroundShadow;
import dev.ember3d.render.LightCone;
import dev.ember3d.render.MaterialParams;
import dev.ember3d.render.Model;
import dev.ember3d.render.Outline;
import dev.ember3d.render.PointLight;
import dev.ember3d.render.ReflectionProbe;
import dev.ember3d.render.SpotLight;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Every component type usable from data, with its JSON name (F3-003): the single source for prefabs, the dev-tools
 * inspector, generated R8 keep rules and the component schema ({@link ComponentSchema}). The engine components that
 * exist ({@code Transform}) are registered from the start. Components are created with their factory (no reflective
 * construction); their public fields of supported types are found once per class.
 */
@PublicApi
public final class ComponentRegistry {

    /** Keys of level nodes and map objects that the engine itself reads. */
    private static final Set<String> LEVEL_KEYS = Set.of("name", "position", "rotation", "scale", "prefab", "spawn",
            "model", "collider", "hidden", "set", "properties", "room", "socket", "width", "depth", "weight", "tags");

    /** One registered component type. */
    static final class Type {
        final String name;
        final Class<?> type;
        final Supplier<?> factory;
        final Map<String, FieldSetter> fields;
        final Map<String, String> unsupported;   // field name -> type name
        /** A table of shader parameters set by key ({@link ParamsData}), not by field. */
        final boolean params;

        Type(String name, Class<?> type, Supplier<?> factory) {
            this.name = name;
            this.type = type;
            this.factory = factory;
            this.params = ParamsData.isParams(type);
            Map<String, FieldSetter> found = new LinkedHashMap<>();
            Map<String, String> skipped = new LinkedHashMap<>();
            for (Field field : ClassReflection.getFields(type)) {
                if (field.isStatic()) {
                    continue;
                }
                FieldSetter setter = FieldSetter.of(field);
                if (setter != null) {
                    found.put(field.getName(), setter);
                } else {
                    String typeName = field.getType().getSimpleName();
                    skipped.put(field.getName(), field.isFinal() && FieldSetter.supported(field.getType())
                            ? typeName + " (final)" : typeName);
                }
            }
            this.fields = Collections.unmodifiableMap(found);
            this.unsupported = Collections.unmodifiableMap(skipped);
        }

        Object create() {
            Object instance = factory.get();
            if (instance == null || instance.getClass() != type) {
                throw new IllegalStateException("The factory of component " + name + " returned "
                        + (instance == null ? "null" : instance.getClass().getName()) + ", not " + type.getName());
            }
            return instance;
        }
    }

    private final Map<String, Type> byName = new LinkedHashMap<>();
    private final Map<Class<?>, Type> byClass = new LinkedHashMap<>();
    private final Map<String, LevelWord> words = new LinkedHashMap<>();
    private final Map<Class<?>, ComponentDrawing<?>> drawings = new LinkedHashMap<>();

    private final Map<Class<?>, Function<Object, String>> childRules = new LinkedHashMap<>();

    /** A registry with the engine components. */
    public ComponentRegistry() {
        register(Transform.class, Transform::new);
        register(Model.class, Model::new);   // F3-010
        register(MaterialParams.class, MaterialParams::new);   // F3-011
        register(DirectionalLight.class, DirectionalLight::new);   // F3-013
        register(PointLight.class, PointLight::new);
        register(SpotLight.class, SpotLight::new);
        register(DetailLevels.class, DetailLevels::new);   // F3-143
        register(Outline.class, Outline::new);
        register(GroundShadow.class, GroundShadow::new);   // F3-073
        register(Flicker.class, Flicker::new);   // F3-074
        register(LightCone.class, LightCone::new);
        register(TopDownCamera.class, TopDownCamera::new);   // F3-019
        register(OrbitCamera.class, OrbitCamera::new);
        register(CameraShake.class, CameraShake::new);
        register(FollowCamera.class, FollowCamera::new);   // F3-066
        register(SideCamera.class, SideCamera::new);
        register(FirstPersonCamera.class, FirstPersonCamera::new);   // F3-127
        register(StrategyCamera.class, StrategyCamera::new);   // F3-144
        register(ShoulderCamera.class, ShoulderCamera::new);   // F3-161
        register(ViewModel.class, ViewModel::new);
        register(ViewSight.class, ViewSight::new);
        register(CameraZone.class, CameraZone::new);
        registerDrawing(CameraZone.class, new CameraZoneDrawing());
        register(EnvironmentArea.class, EnvironmentArea::new);   // F3-124
        registerDrawing(EnvironmentArea.class, new EnvironmentAreaDrawing());
        register(ReflectionProbe.class, ReflectionProbe::new);   // F3-154
        registerDrawing(ReflectionProbe.class, new ReflectionProbeDrawing());
        register(FogVolume.class, FogVolume::new);   // F3-166
        registerDrawing(FogVolume.class, new FogVolumeDrawing());
        register(Collider.class, Collider::new);   // F3-023
        register(Mover.class, Mover::new);
        register(Animator.class, Animator::new);   // F3-026
        register(BakedAnimator.class, BakedAnimator::new);   // F3-143
        register(AnimationLayer.class, AnimationLayer::new);   // F3-068
        register(BoneAttachment.class, BoneAttachment::new);   // F3-135
        register(RootMotion.class, RootMotion::new);
        register(AnimationStates.class, AnimationStates::new);   // F3-069
        register(ParticleEmitter.class, ParticleEmitter::new);   // F3-031
        register(EffectSource.class, EffectSource::new);   // F3-120
        register(Trail.class, Trail::new);   // F3-121
        register(BladeTrail.class, BladeTrail::new);
        register(Beam.class, Beam::new);
        register(SoundEmitter.class, SoundEmitter::new);   // F3-032
    }

    /** Registers a component under its simple class name. Returns this. */
    public <T> ComponentRegistry register(Class<T> type, Supplier<T> factory) {
        return register(Objects.requireNonNull(type, "type").getSimpleName(), type, factory);
    }

    /**
     * Registers a component under a JSON name. Returns this.
     *
     * @throws IllegalArgumentException if the name or the class is already registered
     */
    public <T> ComponentRegistry register(String name, Class<T> type, Supplier<T> factory) {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(factory, "factory");
        if (name.isBlank()) {
            throw new IllegalArgumentException("Component name must not be blank");
        }
        if (byName.containsKey(name)) {
            throw new IllegalArgumentException("A component named \"" + name + "\" is already registered ("
                    + byName.get(name).type.getName() + ")");
        }
        if (byClass.containsKey(type)) {
            throw new IllegalArgumentException(type.getName() + " is already registered as \""
                    + byClass.get(type).name + "\"");
        }
        Type t = new Type(name, type, factory);
        byName.put(name, t);
        byClass.put(type, t);
        return this;
    }

    /**
     * Adds a property for level nodes and map objects (F3-062). Returns this.
     *
     * @throws IllegalArgumentException if the key is blank, has a dot, is taken or is one of the engine's own
     */
    public ComponentRegistry registerLevelWord(LevelWord word) {
        String key = Objects.requireNonNull(word, "word").key();
        if (key == null || key.isBlank() || key.indexOf('.') >= 0) {
            throw new IllegalArgumentException("A level word needs a key without a dot (was \"" + key + "\")");
        }
        if (LEVEL_KEYS.contains(key)) {
            throw new IllegalArgumentException("The level word \"" + key + "\" is a key of the engine's own");
        }
        if (words.putIfAbsent(key, word) != null) {
            throw new IllegalArgumentException("A level word \"" + key + "\" is already registered");
        }
        return this;
    }

    /** The level word with this key, or null. */
    public LevelWord levelWord(String key) {
        return words.get(key);
    }

    /** The keys of all level words, in registration order. */
    public Set<String> levelWords() {
        return Collections.unmodifiableSet(words.keySet());
    }

    /**
     * Sets how the dev tools and the editor draw a component (F3-062). Returns this.
     *
     * @throws IllegalArgumentException if the component already has a drawing
     */
    public <T> ComponentRegistry registerDrawing(Class<T> component, ComponentDrawing<T> drawing) {
        Objects.requireNonNull(component, "component");
        if (drawings.putIfAbsent(component, Objects.requireNonNull(drawing, "drawing")) != null) {
            throw new IllegalArgumentException(component.getName() + " already has a drawing");
        }
        return this;
    }

    /**
     * Limits a component on the children of prefabs (F3-105). Returns this.
     *
     * @param rule given the component with its values: why a child cannot have it, or null when it can
     * @throws IllegalArgumentException if the component already has a rule
     */
    public <T> ComponentRegistry registerChildRule(Class<T> component, Function<T, String> rule) {
        Objects.requireNonNull(component, "component");
        Objects.requireNonNull(rule, "rule");
        if (childRules.putIfAbsent(component, c -> rule.apply(component.cast(c))) != null) {
            throw new IllegalArgumentException(component.getName() + " already has a rule for children");
        }
        return this;
    }

    /** Why a prefab's child cannot have this component, or null. */
    String childProblem(Object component) {
        Function<Object, String> rule = childRules.get(component.getClass());
        return rule == null ? null : rule.apply(component);
    }

    /** How a component is drawn, or null. */
    @SuppressWarnings("unchecked")   // registerDrawing keeps class and drawing of one type together
    public <T> ComponentDrawing<T> drawing(Class<T> component) {
        return (ComponentDrawing<T>) drawings.get(component);
    }

    /** The components that have a drawing, in registration order. */
    public Set<Class<?>> drawnComponents() {
        return Collections.unmodifiableSet(drawings.keySet());
    }

    public boolean contains(String name) {
        return byName.containsKey(name);
    }

    /** Registered names in registration order. */
    public Set<String> names() {
        return Collections.unmodifiableSet(byName.keySet());
    }

    /** Registered classes in registration order. */
    public List<Class<?>> types() {
        return List.copyOf(byClass.keySet());
    }

    /**
     * The fields data can set, with their values on a new instance.
     *
     * @throws IllegalArgumentException if the component is not registered
     */
    public List<FieldInfo> fields(String component) {
        Type t = type(component);
        Object instance = t.create();
        List<FieldInfo> out = new ArrayList<>();
        for (FieldSetter setter : t.fields.values()) {
            out.add(new FieldInfo(setter.name, setter.type, setter.get(instance), setter.help));
        }
        return out;
    }

    Type type(String name) {
        Type t = byName.get(name);
        if (t == null) {
            throw new IllegalArgumentException("Unknown component \"" + name + "\"; registered: " + byName.keySet());
        }
        return t;
    }

    Type find(String name) {
        return byName.get(name);
    }
}
