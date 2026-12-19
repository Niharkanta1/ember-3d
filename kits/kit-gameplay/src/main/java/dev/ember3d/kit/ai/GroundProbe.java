package dev.ember3d.kit.ai;

import dev.ember3d.core.PublicApi;

/** The height of the ground for enemies that mind its edges (F3-085): {@code ground::heightAt} for generated ground. */
@FunctionalInterface
@PublicApi
public interface GroundProbe {

    /** The ground's height in metres at world (x, z), or {@link Float#NaN} where there is none or it is not known. */
    float heightAt(float x, float z);
}
