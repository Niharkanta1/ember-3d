// Ember3D internal shader ember.particle, fragment stage (F3-120): as ember.unlit, and it fades out over u_softness
// metres in front of what stands behind it, so that smoke is not cut off where it meets the ground.
#include "ember/output.glsl"
#include "ember/scene_depth.glsl"

void main()
{
	vec4 baseColor = getBaseColor();
	baseColor.a *= clamp(ember_thickness() / max(u_softness, 1e-3), 0.0, 1.0);
	ember_writeColor(baseColor.rgb, baseColor);
}
