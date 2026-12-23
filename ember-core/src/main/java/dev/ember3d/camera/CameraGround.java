package dev.ember3d.camera;

import dev.ember3d.core.PublicApi;

/** How high the ground is, asked by {@link StrategyCameraSystem} (F3-144): a terrain, a map or a plane. */
@PublicApi
@FunctionalInterface
public interface CameraGround {

    /** Metres; where there is no ground, the height the camera should keep to there. Called several times a frame. */
    float heightAt(float x, float z);
}
