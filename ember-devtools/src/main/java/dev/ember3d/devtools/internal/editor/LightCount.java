package dev.ember3d.devtools.internal.editor;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.BoundingBox;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.render.DirectionalLight;
import dev.ember3d.render.Model;
import dev.ember3d.render.PointLight;
import dev.ember3d.render.QualityTier;
import dev.ember3d.render.SpotLight;
import java.util.function.BiPredicate;

/**
 * The lights of a map, and how many of them reach the object that is lit by most (F3-124): a model is lit by the
 * strongest few only.
 *
 * @param points that reach the object lit by most point lights, {@code spots} by most spot lights
 * @param pointsOn that object's entity, or {@code World.NONE}
 */
record LightCount(int allPoints, int allSpots, int suns, int points, int pointsOn, int spots, int spotsOn) {

    /** Point lights that light one model, as the renderer has it. */
    static int mostPoints(QualityTier tier) {
        return tier == QualityTier.LOW_POLY ? 4 : 8;
    }

    static int mostSpots(QualityTier tier) {
        return tier == QualityTier.LOW_POLY ? 2 : 4;
    }

    /** @param bounds gives an entity's box in the world; false when it has none yet */
    static LightCount of(World world, BiPredicate<Integer, BoundingBox> bounds) {
        IntArray all = new IntArray();
        world.entities(all);
        IntArray lights = new IntArray();
        IntArray models = new IntArray();
        int points = 0;
        int spots = 0;
        int suns = 0;
        for (int i = 0; i < all.size; i++) {
            int e = all.get(i);
            if (!world.has(e, Transform.class)) {
                continue;
            }
            points += world.has(e, PointLight.class) ? 1 : 0;
            spots += world.has(e, SpotLight.class) ? 1 : 0;
            suns += world.has(e, DirectionalLight.class) ? 1 : 0;
            if (world.has(e, PointLight.class) || world.has(e, SpotLight.class)) {
                lights.add(e);
            }
            if (world.has(e, Model.class)) {
                models.add(e);
            }
        }
        int mostPoints = 0;
        int mostSpots = 0;
        int pointsOn = World.NONE;
        int spotsOn = World.NONE;
        BoundingBox box = new BoundingBox();
        Vector3 middle = new Vector3();
        Vector3 size = new Vector3();
        Vector3 at = new Vector3();
        for (int m = 0; m < models.size && lights.size > 0; m++) {
            if (!bounds.test(models.get(m), box)) {
                continue;
            }
            box.getCenter(middle);
            float radius = box.getDimensions(size).len() / 2f;
            int p = 0;
            int s = 0;
            for (int i = 0; i < lights.size; i++) {
                float far = world.transforms().getWorldPosition(lights.get(i), at).dst(middle) - radius;
                PointLight point = world.get(lights.get(i), PointLight.class);
                SpotLight spot = world.get(lights.get(i), SpotLight.class);
                p += point != null && point.intensity > 0f && far <= point.range ? 1 : 0;
                s += spot != null && spot.intensity > 0f && far <= spot.range ? 1 : 0;
            }
            if (p > mostPoints) {
                mostPoints = p;
                pointsOn = models.get(m);
            }
            if (s > mostSpots) {
                mostSpots = s;
                spotsOn = models.get(m);
            }
        }
        return new LightCount(points, spots, suns, mostPoints, pointsOn, mostSpots, spotsOn);
    }

    boolean any() {
        return allPoints + allSpots + suns > 0;
    }
}
