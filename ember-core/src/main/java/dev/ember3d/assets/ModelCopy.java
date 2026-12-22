package dev.ember3d.assets;

import com.badlogic.gdx.math.Matrix4;
import dev.ember3d.core.PublicApi;

/**
 * A model of the manifest at a place, for {@link Assets#createModel(String, java.util.List, boolean)} (F3-109).
 *
 * @param model the asset ID of a loaded model without a skeleton
 * @param pose where it stands in the new model; read during the call only
 */
@PublicApi
public record ModelCopy(String model, Matrix4 pose) {
}
