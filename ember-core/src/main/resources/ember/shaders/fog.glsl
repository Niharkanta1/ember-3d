// Ember3D shader chunk "ember/fog.glsl" (F3-011): distance fog, fragment stage.
// Vendored from gdx-gltf 2.3.0 (pbr.fs.glsl, the fog part), Copyright mgsx-dev, Apache License 2.0; see NOTICE in this folder.
#include "ember/env.glsl"

// The colour with the environment's fog applied at v_position; unchanged when the scene has no fog.
vec3 ember_applyFog(vec3 color)
{
#ifdef fogFlag
	float eyeDistance = length(u_cameraPosition.xyz - v_position);
#ifdef fogEquationFlag
	float fog = (eyeDistance - u_fogEquation.x) / (u_fogEquation.y - u_fogEquation.x);
	fog = clamp(fog, 0.0, 1.0);
	fog = pow(fog, u_fogEquation.z);
#else
	float fog = min(1.0, eyeDistance * eyeDistance * u_cameraPosition.w);
#endif
	return mix(color, u_fogColor.rgb, fog * u_fogColor.a);
#else
	return color;
#endif
}
