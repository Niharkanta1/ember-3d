package dev.ember3d.data;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import com.badlogic.gdx.utils.JsonWriter;
import com.badlogic.gdx.utils.ObjectMap;
import dev.ember3d.ecs.EntityRef;
import dev.ember3d.ecs.World;
import dev.ember3d.event.internal.DefaultEventBus;
import java.io.File;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The component schema for the Blender add-on and the dev tools (F3-003). */
class ComponentSchemaTest {

    /** One field of every kind, with non-trivial defaults. */
    public static final class Sample {
        public int count = 3;
        public long big = 5_000_000_000L;
        public float speed = 2.5f;
        public double weight = 0.25;
        public boolean on = true;
        public String label = "say \"hi\"";
        public TestComponents.Mode mode = TestComponents.Mode.ANGRY;
        public Color color = new Color(1f, 0f, 0f, 1f);
        public final Vector2 size = new Vector2(1f, 2f);
        public final Vector3 offset = new Vector3(0f, 1.5f, -2f);
        public final Quaternion facing = new Quaternion();
        public Rectangle area = new Rectangle(0f, 0f, 4f, 3f);
        public float[] path = {1f, 0.5f};
        public final ObjectMap<String, String> names = new ObjectMap<>();
        public EntityRef target;
        public String nothing;

        public Sample() {
            names.put("b", "2");
            names.put("a", "1");
        }
    }

    public static final class Turned {
        public final Quaternion facing = new Quaternion().setEulerAngles(30f, 20f, 10f);
        public final Quaternion back = new Quaternion().setEulerAngles(-135f, -60f, 170f);
    }

    public static final class Setup implements ComponentSetup {
        @Override
        public void register(ComponentRegistry r) {
            r.register(Sample.class, Sample::new).register(Turned.class, Turned::new);
        }
    }

    @Test
    void listsEveryComponentAndFieldWithKindAndDefault() {
        ComponentRegistry registry = new ComponentRegistry().register(Sample.class, Sample::new);

        assertThat(ComponentSchema.json(registry)).isEqualTo("""
                {
                  "version": 1,
                  "components": {
                    "Transform": {
                      "position": { "kind": "vector3", "default": [0, 0, 0] },
                      "rotation": { "kind": "rotation", "default": [0, 0, 0] },
                      "scale": { "kind": "vector3", "default": [1, 1, 1] }
                    },
                    "Model": {
                      "asset": { "kind": "string", "default": null },
                      "material": { "kind": "string", "default": null },
                      "visible": { "kind": "boolean", "default": true },
                      "shown": { "kind": "float", "default": 1 },
                      "cull": { "kind": "boolean", "default": true },
                      "flash": { "kind": "color", "default": "#ffffff00" },
                      "tint": { "kind": "color", "default": "#ffffffff" },
                      "instanced": { "kind": "boolean", "default": false },
                      "fixed": { "kind": "boolean", "default": false },
                      "node": { "kind": "string", "default": null },
                      "layer": { "kind": "int", "default": 0 }
                    },
                    "MaterialParams": {
                      "*": { "kind": "params", "default": {} }
                    },
                    "DirectionalLight": {
                      "color": { "kind": "color", "default": "#ffffffff" },
                      "intensity": { "kind": "float", "default": 3, "min": 0 },
                      "castsShadows": { "kind": "boolean", "default": true }
                    },
                    "PointLight": {
                      "color": { "kind": "color", "default": "#ffffffff" },
                      "intensity": { "kind": "float", "default": 10, "min": 0 },
                      "range": { "kind": "float", "default": 10, "min": 0,\
                 "unit": "m", "help": "how far the light reaches" },
                      "castsShadows": { "kind": "boolean", "default": false,\
                 "help": "shadows on SEMIREALISTIC, for the lights that matter most" },
                      "shadowImportance": { "kind": "float", "default": 1, "min": 0,\
                 "help": "how much its shadow matters beside others" },
                      "fogAmount": { "kind": "float", "default": 1, "min": 0, "max": 10,\
                 "help": "how much of its light fog shows" }
                    },
                    "SpotLight": {
                      "color": { "kind": "color", "default": "#ffffffff" },
                      "intensity": { "kind": "float", "default": 20, "min": 0 },
                      "range": { "kind": "float", "default": 15, "min": 0,\
                 "unit": "m", "help": "how far the light reaches" },
                      "outerAngle": { "kind": "float", "default": 30, "min": 0, "max": 89,\
                 "unit": "deg", "help": "from the middle to where the light ends" },
                      "innerAngle": { "kind": "float", "default": 20, "min": 0, "max": 89,\
                 "unit": "deg", "help": "from the middle to where it starts to fade" },
                      "castsShadows": { "kind": "boolean", "default": false,\
                 "help": "shadows on SEMIREALISTIC, for the lights that matter most" },
                      "shadowImportance": { "kind": "float", "default": 1, "min": 0,\
                 "help": "how much its shadow matters beside others" },
                      "fogAmount": { "kind": "float", "default": 1, "min": 0, "max": 10,\
                 "help": "how much of its light fog shows" }
                    },
                    "DetailLevels": {
                      "middle": { "kind": "string", "default": null,\
                 "help": "the model when it is smaller; empty: none" },
                      "far": { "kind": "string", "default": null,\
                 "help": "the model when it is very small; empty: none" },
                      "middleBelow": { "kind": "float", "default": 0.2, "min": 0, "max": 1,\
                 "help": "of the screen's height" },
                      "farBelow": { "kind": "float", "default": 0.08, "min": 0, "max": 1,\
                 "help": "of the screen's height" },
                      "goneBelow": { "kind": "float", "default": 0.01, "min": 0, "max": 1,\
                 "help": "of the screen's height; not drawn below it, 0: always drawn" },
                      "blend": { "kind": "float", "default": 0.2, "min": 0, "max": 2,\
                 "help": "seconds in which one model passes into the other; 0: at once" },
                      "level": { "kind": "int", "default": 0 }
                    },
                    "Outline": {
                      "color": { "kind": "color", "default": "#1a1420ff" },
                      "width": { "kind": "float", "default": 2, "min": 0, "max": 20 }
                    },
                    "GroundShadow": {
                      "radius": { "kind": "float", "default": 0.45, "min": 0, "unit": "m" },
                      "strength": { "kind": "float", "default": 0.55, "min": 0, "max": 1 },
                      "maxHeight": { "kind": "float", "default": 6, "min": 0,\
                 "unit": "m", "help": "above the ground, where the shadow is gone" },
                      "fit": { "kind": "float", "default": 1 },
                      "point": { "kind": "vector3", "default": [0, 0, 0] },
                      "normal": { "kind": "vector3", "default": [0, 1, 0] },
                      "onGround": { "kind": "boolean", "default": false }
                    },
                    "Flicker": {
                      "amount": { "kind": "float", "default": 0.3, "min": 0, "max": 1,\
                 "help": "how much of the light comes and goes" },
                      "speed": { "kind": "float", "default": 6, "min": 0 },
                      "move": { "kind": "float", "default": 0, "min": 0,\
                 "unit": "m", "help": "how far the light wanders" }
                    },
                    "LightCone": {
                      "length": { "kind": "float", "default": 4, "min": 0, "unit": "m" },
                      "angle": { "kind": "float", "default": 0, "min": 0, "max": 89,\
                 "unit": "deg", "help": "0 takes the spot light's" },
                      "color": { "kind": "color", "default": "#00000000" },
                      "strength": { "kind": "float", "default": 0.25, "min": 0 },
                      "softness": { "kind": "float", "default": 0.6, "min": 0, "max": 1 }
                    },
                    "TopDownCamera": {
                      "seat": { "kind": "int", "default": 0 },
                      "focusOffset": { "kind": "vector3", "default": [0, 0, 0] },
                      "distance": { "kind": "float", "default": 14 },
                      "pitch": { "kind": "float", "default": 55 },
                      "yaw": { "kind": "float", "default": 0 },
                      "fieldOfView": { "kind": "float", "default": 50 },
                      "deadZone": { "kind": "vector2", "default": [0, 0] },
                      "smoothing": { "kind": "float", "default": 8 },
                      "lookAhead": { "kind": "float", "default": 0 },
                      "lookAheadSpeed": { "kind": "float", "default": 6 },
                      "lookAheadSmoothing": { "kind": "float", "default": 3 },
                      "aim": { "kind": "vector3", "default": [0, 0, 0] },
                      "bounds": { "kind": "rectangle", "default": null },
                      "pixelSnap": { "kind": "float", "default": 0 },
                      "enabled": { "kind": "boolean", "default": true },
                      "focus": { "kind": "vector3", "default": [0, 0, 0] }
                    },
                    "OrbitCamera": {
                      "focusOffset": { "kind": "vector3", "default": [0, 0, 0] },
                      "focus": { "kind": "vector3", "default": [0, 0, 0] },
                      "yaw": { "kind": "float", "default": 0 },
                      "pitch": { "kind": "float", "default": 30 },
                      "distance": { "kind": "float", "default": 12 },
                      "minPitch": { "kind": "float", "default": 5 },
                      "maxPitch": { "kind": "float", "default": 85 },
                      "minDistance": { "kind": "float", "default": 2 },
                      "maxDistance": { "kind": "float", "default": 60 },
                      "fieldOfView": { "kind": "float", "default": 50 },
                      "smoothing": { "kind": "float", "default": 12 },
                      "pointerInput": { "kind": "boolean", "default": true },
                      "dragDegreesPerPixel": { "kind": "float", "default": 0.3 },
                      "wheelZoom": { "kind": "float", "default": 1.15 },
                      "autoRotate": { "kind": "float", "default": 0 },
                      "autoRotatePause": { "kind": "float", "default": 3 },
                      "pixelSnap": { "kind": "float", "default": 0 },
                      "enabled": { "kind": "boolean", "default": true }
                    },
                    "CameraShake": {
                      "maxOffset": { "kind": "float", "default": 0.3 },
                      "maxRoll": { "kind": "float", "default": 2 },
                      "frequency": { "kind": "float", "default": 12 },
                      "decay": { "kind": "float", "default": 1.5 }
                    },
                    "FollowCamera": {
                      "seat": { "kind": "int", "default": 0 },
                      "focusOffset": { "kind": "vector3", "default": [0, 1.4, 0] },
                      "distance": { "kind": "float", "default": 5 },
                      "minDistance": { "kind": "float", "default": 0.8 },
                      "yaw": { "kind": "float", "default": 0 },
                      "pitch": { "kind": "float", "default": 15 },
                      "minPitch": { "kind": "float", "default": -30 },
                      "maxPitch": { "kind": "float", "default": 70 },
                      "fieldOfView": { "kind": "float", "default": 60 },
                      "smoothing": { "kind": "float", "default": 12 },
                      "lookAxis": { "kind": "string", "default": "look" },
                      "lookSpeed": { "kind": "float", "default": 160 },
                      "dragSpeed": { "kind": "float", "default": 0.2 },
                      "invertPitch": { "kind": "boolean", "default": false },
                      "returnDelay": { "kind": "float", "default": 1.5 },
                      "returnSpeed": { "kind": "float", "default": 90 },
                      "probeRadius": { "kind": "float", "default": 0.25 },
                      "probeMask": { "kind": "int", "default": -1 },
                      "hideCloser": { "kind": "float", "default": 0.9 },
                      "pixelSnap": { "kind": "float", "default": 0 },
                      "enabled": { "kind": "boolean", "default": true },
                      "targetCarried": { "kind": "vector3", "default": [0, 0, 0] },
                      "focus": { "kind": "vector3", "default": [0, 0, 0] },
                      "actualDistance": { "kind": "float", "default": 0 },
                      "returning": { "kind": "boolean", "default": false }
                    },
                    "SideCamera": {
                      "axis": { "kind": "vector3", "default": [1, 0, 0] },
                      "distance": { "kind": "float", "default": 12 },
                      "height": { "kind": "float", "default": 1.5 },
                      "pitch": { "kind": "float", "default": 8 },
                      "fieldOfView": { "kind": "float", "default": 40 },
                      "deadZone": { "kind": "vector2", "default": [1.2, 2] },
                      "lookAhead": { "kind": "float", "default": 2.5 },
                      "lookAheadSeconds": { "kind": "float", "default": 0.6 },
                      "smoothing": { "kind": "float", "default": 6 },
                      "verticalSmoothing": { "kind": "float", "default": 4 },
                      "waitForLanding": { "kind": "boolean", "default": true },
                      "targetGrounded": { "kind": "boolean", "default": true },
                      "bounds": { "kind": "rectangle", "default": null },
                      "pixelSnap": { "kind": "float", "default": 0 },
                      "enabled": { "kind": "boolean", "default": true },
                      "focus": { "kind": "vector3", "default": [0, 0, 0] }
                    },
                    "FirstPersonCamera": {
                      "eyeHeight": { "kind": "float", "default": 1.6 },
                      "yaw": { "kind": "float", "default": 0 },
                      "pitch": { "kind": "float", "default": 0 },
                      "minPitch": { "kind": "float", "default": -85 },
                      "maxPitch": { "kind": "float", "default": 85 },
                      "fieldOfView": { "kind": "float", "default": 70 },
                      "zoomFieldOfView": { "kind": "float", "default": 45 },
                      "zoom": { "kind": "float", "default": 0 },
                      "lookAxis": { "kind": "string", "default": "look" },
                      "lookSpeed": { "kind": "float", "default": 200 },
                      "dragSpeed": { "kind": "float", "default": 0.12 },
                      "invertPitch": { "kind": "boolean", "default": false },
                      "stepSmoothing": { "kind": "float", "default": 12 },
                      "kickReturn": { "kind": "float", "default": 8 },
                      "kickReturnShare": { "kind": "float", "default": 0.7 },
                      "faceTarget": { "kind": "boolean", "default": true },
                      "hiddenLayer": { "kind": "int", "default": 31 },
                      "enabled": { "kind": "boolean", "default": true },
                      "lowered": { "kind": "float", "default": 0 },
                      "targetGrounded": { "kind": "boolean", "default": false },
                      "targetCarried": { "kind": "vector3", "default": [0, 0, 0] },
                      "eye": { "kind": "vector3", "default": [0, 0, 0] }
                    },
                    "StrategyCamera": {
                      "focus": { "kind": "vector3", "default": [0, 0, 0] },
                      "zoom": { "kind": "float", "default": 0.5 },
                      "yaw": { "kind": "float", "default": 0 },
                      "nearDistance": { "kind": "float", "default": 10 },
                      "farDistance": { "kind": "float", "default": 45 },
                      "nearPitch": { "kind": "float", "default": 40 },
                      "farPitch": { "kind": "float", "default": 65 },
                      "fieldOfView": { "kind": "float", "default": 45 },
                      "bounds": { "kind": "rectangle", "default": null },
                      "move": { "kind": "vector2", "default": [0, 0] },
                      "turn": { "kind": "float", "default": 0 },
                      "moveSpeed": { "kind": "float", "default": 0.9 },
                      "turnSpeed": { "kind": "float", "default": 110 },
                      "smoothing": { "kind": "float", "default": 12 },
                      "wheelZoom": { "kind": "float", "default": 0.08 },
                      "pointerInput": { "kind": "boolean", "default": true },
                      "turnable": { "kind": "boolean", "default": true },
                      "fingerDrag": { "kind": "boolean", "default": false },
                      "dragAction": { "kind": "string", "default": null },
                      "screenEdge": { "kind": "boolean", "default": true },
                      "edgePixels": { "kind": "float", "default": 8 },
                      "clearance": { "kind": "float", "default": 1.5 },
                      "enabled": { "kind": "boolean", "default": true }
                    },
                    "ShoulderCamera": {
                      "seat": { "kind": "int", "default": 0 },
                      "free": { "kind": "vector3", "default": [0.5, 1.6, 3.2] },
                      "aiming": { "kind": "vector3", "default": [0.6, 1.55, 1.5] },
                      "aim": { "kind": "float", "default": 0 },
                      "side": { "kind": "int", "default": 1 },
                      "sideSeconds": { "kind": "float", "default": 0.25 },
                      "yaw": { "kind": "float", "default": 0 },
                      "pitch": { "kind": "float", "default": 0 },
                      "minPitch": { "kind": "float", "default": -70 },
                      "maxPitch": { "kind": "float", "default": 60 },
                      "fieldOfView": { "kind": "float", "default": 60 },
                      "aimFieldOfView": { "kind": "float", "default": 45 },
                      "lookAxis": { "kind": "string", "default": "look" },
                      "lookSpeed": { "kind": "float", "default": 170 },
                      "lookShare": { "kind": "float", "default": 1 },
                      "dragSpeed": { "kind": "float", "default": 0.12 },
                      "invertPitch": { "kind": "boolean", "default": false },
                      "stepSmoothing": { "kind": "float", "default": 12 },
                      "kickReturn": { "kind": "float", "default": 8 },
                      "kickReturnShare": { "kind": "float", "default": 0.7 },
                      "probeRadius": { "kind": "float", "default": 0.2 },
                      "probeMask": { "kind": "int", "default": -1 },
                      "pointMask": { "kind": "int", "default": -1 },
                      "reach": { "kind": "float", "default": 200 },
                      "fadeFrom": { "kind": "float", "default": 1.1 },
                      "fadeTo": { "kind": "float", "default": 0.6 },
                      "enabled": { "kind": "boolean", "default": true },
                      "lowered": { "kind": "float", "default": 0 },
                      "shoulder": { "kind": "vector3", "default": [0, 0, 0] },
                      "eye": { "kind": "vector3", "default": [0, 0, 0] },
                      "ahead": { "kind": "vector3", "default": [0, 0, 1] },
                      "shown": { "kind": "float", "default": 1 }
                    },
                    "ViewModel": {
                      "hip": { "kind": "vector3", "default": [0.22, -0.2, 0.45] },
                      "sight": { "kind": "vector3", "default": [0, -0.12, 0.35] },
                      "muzzle": { "kind": "vector3", "default": [0, 0.05, 0.5] },
                      "aimed": { "kind": "float", "default": 0 },
                      "lowered": { "kind": "float", "default": 0 },
                      "lowerBy": { "kind": "float", "default": 0.45 },
                      "weight": { "kind": "float", "default": 1 },
                      "sway": { "kind": "float", "default": 1 },
                      "swayTurn": { "kind": "float", "default": 0 },
                      "swayRoll": { "kind": "float", "default": 0 },
                      "dip": { "kind": "float", "default": 0.008 },
                      "length": { "kind": "float", "default": 0 },
                      "wallTurn": { "kind": "float", "default": 25 },
                      "bob": { "kind": "float", "default": 1 },
                      "kick": { "kind": "float", "default": 0.06 },
                      "kickTurn": { "kind": "float", "default": 4 },
                      "walking": { "kind": "boolean", "default": true }
                    },
                    "ViewSight": {
                      "kind": { "kind": "enum", "values": ["IRON", "DOT", "SCOPE"], "default": "IRON" },
                      "zoom": { "kind": "float", "default": 1 },
                      "eyeDistance": { "kind": "float", "default": 0.06 },
                      "place": { "kind": "vector3", "default": [0, 0.08, 0] },
                      "front": { "kind": "vector3", "default": [0, 0.08, 0.4] },
                      "radius": { "kind": "float", "default": 0.017 },
                      "pixels": { "kind": "int", "default": 720 },
                      "from": { "kind": "float", "default": 0.6 },
                      "x": { "kind": "float", "default": 0.5 },
                      "y": { "kind": "float", "default": 0.5 }
                    },
                    "CameraZone": {
                      "distance": { "kind": "float", "default": 0 },
                      "pitch": { "kind": "float", "default": 0 },
                      "fixedYaw": { "kind": "boolean", "default": false },
                      "yaw": { "kind": "float", "default": 0 },
                      "fieldOfView": { "kind": "float", "default": 0 },
                      "limits": { "kind": "boolean", "default": false },
                      "blend": { "kind": "float", "default": 0.8 },
                      "priority": { "kind": "int", "default": 0 }
                    },
                    "EnvironmentArea": {
                      "environment": { "kind": "string", "default": "", "help": "the environment inside" },
                      "halfSize": { "kind": "vector3", "default": [5, 5, 5], "min": 0, "unit": "m",\
                 "help": "from the middle to the sides" },
                      "ball": { "kind": "boolean", "default": false, "help": "a ball instead of a box" },
                      "blend": { "kind": "float", "default": 3, "min": 0, "unit": "m",\
                 "help": "how far outside it begins" },
                      "priority": { "kind": "int", "default": 0, "help": "the higher one lies over the others" }
                    },
                    "ReflectionProbe": {
                      "size": { "kind": "vector3", "default": [10, 4, 10], "min": 0, "unit": "m",\
                 "help": "from side to side; best where the walls are" },
                      "margin": { "kind": "float", "default": 1, "min": 0, "unit": "m",\
                 "help": "over how much it changes to the next one" },
                      "intensity": { "kind": "float", "default": 1, "min": 0, "help": "times its light and reflections" },
                      "picture": { "kind": "string", "default": "",\
                 "help": "a picture taken by the editor; empty: taken when the map is loaded" }
                    },
                    "FogVolume": {
                      "size": { "kind": "vector3", "default": [6, 2, 6], "min": 0, "unit": "m",\
                 "help": "from side to side" },
                      "round": { "kind": "boolean", "default": false, "help": "a ball instead of a box" },
                      "thickness": { "kind": "float", "default": 0.2, "min": 0,\
                 "help": "how much it hides in a metre" },
                      "edge": { "kind": "float", "default": 1, "min": 0, "unit": "m",\
                 "help": "how far in it reaches its full thickness" }
                    },
                    "Collider": {
                      "shape": { "kind": "enum", "values": ["CIRCLE", "BOX", "POLYGON"], "default": "CIRCLE" },
                      "radius": { "kind": "float", "default": 0.5, "min": 0, "unit": "m", "help": "of a CIRCLE" },
                      "halfX": { "kind": "float", "default": 0.5, "min": 0,\
                 "unit": "m", "help": "half the width of a BOX" },
                      "halfZ": { "kind": "float", "default": 0.5, "min": 0,\
                 "unit": "m", "help": "half the depth of a BOX" },
                      "points": { "kind": "floats", "default": null },
                      "offsetX": { "kind": "float", "default": 0, "unit": "m" },
                      "offsetZ": { "kind": "float", "default": 0, "unit": "m" },
                      "minY": { "kind": "float", "default": 0, "unit": "m",\
                 "help": "lower edge, from the object" },
                      "maxY": { "kind": "float", "default": 2, "unit": "m",\
                 "help": "upper edge, from the object" },
                      "layer": { "kind": "int", "default": 0 },
                      "mask": { "kind": "int", "default": -1 },
                      "trigger": { "kind": "boolean", "default": false,\
                 "help": "notices what enters it and stops nothing" }
                    },
                    "Mover": {
                      "hit": { "kind": "boolean", "default": false },
                      "hitEntity": { "kind": "int", "default": -1 },
                      "normalX": { "kind": "float", "default": 0 },
                      "normalZ": { "kind": "float", "default": 0 }
                    },
                    "Animator": {
                      "clip": { "kind": "string", "default": null },
                      "loop": { "kind": "boolean", "default": true },
                      "speed": { "kind": "float", "default": 1 },
                      "fade": { "kind": "float", "default": 0.2 },
                      "paused": { "kind": "boolean", "default": false },
                      "blendClip": { "kind": "string", "default": null },
                      "blend": { "kind": "float", "default": 0 },
                      "syncBlend": { "kind": "boolean", "default": true },
                      "playing": { "kind": "string", "default": null },
                      "time": { "kind": "float", "default": 0 },
                      "duration": { "kind": "float", "default": 0 },
                      "finished": { "kind": "boolean", "default": false }
                    },
                    "BakedAnimator": {
                      "clip": { "kind": "string", "default": null },
                      "time": { "kind": "float", "default": 0, "min": 0, "unit": "s", "help": "into the clip" },
                      "speed": { "kind": "float", "default": 1 },
                      "loop": { "kind": "boolean", "default": true },
                      "finished": { "kind": "boolean", "default": false }
                    },
                    "AnimationLayer": {
                      "mask": { "kind": "string", "default": null },
                      "clip": { "kind": "string", "default": null },
                      "loop": { "kind": "boolean", "default": false },
                      "speed": { "kind": "float", "default": 1 },
                      "fadeIn": { "kind": "float", "default": 0.1 },
                      "fadeOut": { "kind": "float", "default": 0.15 },
                      "weight": { "kind": "float", "default": 1 },
                      "finished": { "kind": "boolean", "default": false }
                    },
                    "BoneAttachment": {
                      "bone": { "kind": "string", "default": "" },
                      "offset": { "kind": "vector3", "default": [0, 0, 0] },
                      "turn": { "kind": "vector3", "default": [0, 0, 0] }
                    },
                    "RootMotion": {
                      "bone": { "kind": "string", "default": null },
                      "vertical": { "kind": "boolean", "default": false },
                      "step": { "kind": "vector3", "default": [0, 0, 0] },
                      "turn": { "kind": "float", "default": 0 },
                      "active": { "kind": "boolean", "default": false }
                    },
                    "AnimationStates": {
                      "states": { "kind": "string", "default": null }
                    },
                    "ParticleEmitter": {
                      "effect": { "kind": "string", "default": null },
                      "rate": { "kind": "float", "default": 10, "min": 0, "help": "particles in a second" },
                      "active": { "kind": "boolean", "default": true },
                      "offsetX": { "kind": "float", "default": 0 },
                      "offsetY": { "kind": "float", "default": 0 },
                      "offsetZ": { "kind": "float", "default": 0 },
                      "directionX": { "kind": "float", "default": 0 },
                      "directionY": { "kind": "float", "default": 1 },
                      "directionZ": { "kind": "float", "default": 0 }
                    },
                    "EffectSource": {
                      "effect": { "kind": "string", "default": null },
                      "playing": { "kind": "boolean", "default": true },
                      "speed": { "kind": "float", "default": 1, "min": 0, "help": "1 is the effect's own speed" },
                      "scale": { "kind": "float", "default": 1, "min": 0, "help": "1 is the effect's own size" },
                      "offset": { "kind": "vector3", "default": [0, 0, 0] }
                    },
                    "Trail": {
                      "style": { "kind": "string", "default": "ember.trail" },
                      "bone": { "kind": "string", "default": null, "help": "of the model; empty: the entity" },
                      "offset": { "kind": "vector3", "default": [0, 0, 0] },
                      "active": { "kind": "boolean", "default": true }
                    },
                    "BladeTrail": {
                      "style": { "kind": "string", "default": "ember.blade" },
                      "bone": { "kind": "string", "default": null, "help": "of the model; empty: the entity" },
                      "base": { "kind": "vector3", "default": [0, 0, 0] },
                      "tip": { "kind": "vector3", "default": [0, 0, 1] },
                      "active": { "kind": "boolean", "default": false }
                    },
                    "Beam": {
                      "style": { "kind": "string", "default": "ember.lightning" },
                      "offset": { "kind": "vector3", "default": [0, 0, 0] },
                      "end": { "kind": "vector3", "default": [0, 0, 0] },
                      "active": { "kind": "boolean", "default": true }
                    },
                    "SoundEmitter": {
                      "sound": { "kind": "string", "default": null },
                      "volume": { "kind": "float", "default": 1, "min": 0, "max": 1 },
                      "pitch": { "kind": "float", "default": 1, "min": 0.5, "max": 2 },
                      "playing": { "kind": "boolean", "default": true }
                    },
                    "Sample": {
                      "count": { "kind": "int", "default": 3 },
                      "big": { "kind": "long", "default": 5000000000 },
                      "speed": { "kind": "float", "default": 2.5 },
                      "weight": { "kind": "double", "default": 0.25 },
                      "on": { "kind": "boolean", "default": true },
                      "label": { "kind": "string", "default": "say \\"hi\\"" },
                      "mode": { "kind": "enum", "values": ["CALM", "ANGRY"], "default": "ANGRY" },
                      "color": { "kind": "color", "default": "#ff0000ff" },
                      "size": { "kind": "vector2", "default": [1, 2] },
                      "offset": { "kind": "vector3", "default": [0, 1.5, -2] },
                      "facing": { "kind": "rotation", "default": [0, 0, 0] },
                      "area": { "kind": "rectangle", "default": { "x": 0, "y": 0, "width": 4, "height": 3 } },
                      "path": { "kind": "floats", "default": [1, 0.5] },
                      "names": { "kind": "stringMap", "default": { "a": "1", "b": "2" } },
                      "nothing": { "kind": "string", "default": null }
                    }
                  }
                }
                """);
    }

    @Test
    void theOutputIsValidJsonAndLeavesEntityRefsOut() {
        ComponentRegistry registry = new ComponentRegistry();
        new TestComponents.Setup().register(registry);

        JsonValue root = new JsonReader().parse(ComponentSchema.json(registry));

        JsonValue components = root.get("components");
        assertThat(root.getInt("version")).isEqualTo(ComponentSchema.VERSION);
        assertThat(components.size).isEqualTo(registry.names().size());
        assertThat(components.child.name).isEqualTo("Transform");
        assertThat(components.get("Kitchen").has("ref")).isFalse();
        assertThat(components.get("Walker").has("target")).isFalse();
        assertThat(components.get("Kitchen").has("fixed")).as("final int is not settable").isFalse();
        assertThat(components.get("Kitchen").get("mode").get("values").asStringArray()).containsExactly("CALM", "ANGRY");
        assertThat(components.get("Kitchen").get("tint").getString("default")).isEqualTo("#ffffffff");
        assertThat(components.get("Kitchen").get("aim").get("default").isNull()).isTrue();
    }

    @Test
    void rotationsRoundTripAsEulerDegrees() {
        ComponentRegistry registry = new ComponentRegistry().register(Turned.class, Turned::new);
        JsonValue turned = new JsonReader().parse(ComponentSchema.json(registry)).get("components").get("Turned");

        float[] facing = turned.get("facing").get("default").asFloatArray();
        assertThat(facing[0]).isCloseTo(30f, within(0.01f));
        assertThat(facing[1]).isCloseTo(20f, within(0.01f));
        assertThat(facing[2]).isCloseTo(10f, within(0.01f));

        // Another Euler triple may describe the same rotation; what counts is that data reads it back the same.
        PrefabLibraryTest.FakeAssets assets = new PrefabLibraryTest.FakeAssets();
        PrefabLibrary prefabs = new PrefabLibrary(registry, assets, new DefaultEventBus(false));
        assets.put("t", "{ \"version\": 1, \"components\": { \"Turned\": { \"facing\": "
                + turned.get("facing").get("default").toJson(JsonWriter.OutputType.json) + ", \"back\": "
                + turned.get("back").get("default").toJson(JsonWriter.OutputType.json) + " } } }");
        World world = new World(false);
        Turned read = world.get(prefabs.spawn(world, "t", 0f, 0f, 0f), Turned.class);
        Turned original = new Turned();
        assertThat(angleBetween(read.facing, original.facing)).isLessThan(0.01f);
        assertThat(angleBetween(read.back, original.back)).isLessThan(0.01f);
    }

    /** Angle in degrees between two rotations. */
    private static float angleBetween(Quaternion a, Quaternion b) {
        float dot = Math.min(1f, Math.abs(a.dot(b)));
        return (float) Math.toDegrees(2.0 * Math.acos(dot));
    }

    @Test
    void mainWritesTheFile(@TempDir Path dir) throws Exception {
        File out = dir.resolve("gen/ember-components.json").toFile();

        ComponentSchema.main(new String[] {Setup.class.getName(), out.getPath()});

        assertThat(out).content().startsWith("{\n  \"version\": 1,").contains("\"Sample\": {").contains("\"Turned\"");
        assertThatThrownBy(() -> ComponentSchema.main(new String[] {"java.lang.String", out.getPath()}))
                .hasMessageContaining("does not implement");
        assertThatThrownBy(() -> ComponentSchema.main(new String[] {"only-one"}))
                .hasMessageContaining("Usage: ComponentSchema");
    }
}
