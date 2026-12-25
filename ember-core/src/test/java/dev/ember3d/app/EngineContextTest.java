package dev.ember3d.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.utils.Disposable;
import java.util.ArrayList;
import java.util.List;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.assets.Assets;
import dev.ember3d.assets.AsyncLoad;
import org.junit.jupiter.api.Test;

class EngineContextTest {

    interface Clock {
    }

    interface Scores {
    }

    record FixedClock() implements Clock {
    }

    @Test
    void serviceLookupByType() {
        FixedClock clock = new FixedClock();
        EngineContext context = new EngineContext.Builder(new EngineConfig()).register(Clock.class, clock).build();

        assertThat(context.service(Clock.class)).isSameAs(clock);
        assertThat(context.findService(Clock.class)).containsSame(clock);
        assertThat(context.findService(Scores.class)).isEmpty();
    }

    @Test
    void unknownServiceNamesTypeAndRegisteredServices() {
        EngineContext context = new EngineContext.Builder(new EngineConfig()).register(Clock.class, new FixedClock()).build();

        assertThatThrownBy(() -> context.service(Scores.class))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining(Scores.class.getName())
                .hasMessageContaining("Registered: " + Clock.class.getName());
    }

    @Test
    void emptyContextSaysNoneRegistered() {
        EngineContext context = new EngineContext.Builder(new EngineConfig()).build();

        assertThatThrownBy(() -> context.service(Scores.class)).hasMessageEndingWith("Registered: none");
    }

    @Test
    void duplicateTypeIsRejected() {
        EngineContext.Builder builder = new EngineContext.Builder(new EngineConfig()).register(Clock.class, new FixedClock());

        assertThatThrownBy(() -> builder.register(Clock.class, new FixedClock()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("already registered");
    }

    @Test
    @SuppressWarnings({"unchecked", "rawtypes"})
    void serviceMustImplementItsType() {
        EngineContext.Builder builder = new EngineContext.Builder(new EngineConfig());

        assertThatThrownBy(() -> builder.register((Class) Scores.class, new FixedClock()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("is not a");
    }

    @Test
    void serviceRegisteredUnderTwoTypesIsDisposedOnce() {
        List<String> disposed = new ArrayList<>();
        final class Both implements Clock, Scores, Disposable {
            @Override
            public void dispose() {
                disposed.add("both");
            }
        }
        Both both = new Both();
        EngineContext context = new EngineContext.Builder(new EngineConfig())
                .register(Clock.class, both)
                .register(Scores.class, both)
                .build();

        assertThat(context.disposeServices()).isEmpty();
        assertThat(disposed).containsExactly("both");
    }

    static final class Bolt {
        public int damage;
    }

    @Test
    void componentSetupFromTheConfigReachesTheRegistryAndPrefabsNeedAssets() {
        EngineConfig config = new EngineConfig();
        config.components = registry -> registry.register(Bolt.class, Bolt::new);
        EngineContext.Builder builder = new EngineContext.Builder(config);

        assertThat(builder.components().names()).containsExactly("Transform", "Model", "MaterialParams", "DirectionalLight",
                "PointLight", "SpotLight", "DetailLevels", "Outline", "GroundShadow", "Flicker", "LightCone", "TopDownCamera", "OrbitCamera", "CameraShake",
                "FollowCamera", "SideCamera", "FirstPersonCamera", "StrategyCamera", "ShoulderCamera",
                        "ViewModel", "ViewSight", "CameraZone",
                        "EnvironmentArea", "ReflectionProbe", "FogVolume",
                        "Collider", "Mover", "Animator", "BakedAnimator",
                "AnimationLayer", "BoneAttachment", "RootMotion",
                "AnimationStates", "ParticleEmitter", "EffectSource", "Trail", "BladeTrail", "Beam",
                "SoundEmitter", "LevelNode", "SpawnPoint", "Bolt");
        EngineContext context = builder.build();
        assertThatThrownBy(context::prefabs).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("no asset service");
    }
}
