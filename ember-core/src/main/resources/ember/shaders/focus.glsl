// Ember3D shader chunk "ember/focus.glsl" (F3-158): how much the lens blurs what is at a distance, for ember.focus.
#include "ember/post.glsl"
#include "ember/exposure.glsl"

// The widest blur's radius as a share of the picture's height, at a "blur" of 1.
const float EMBER_WIDEST = 0.012;

// -1 (blurred most, before the sharp part) to 1 (behind it).
float ember_unsharp(float depth)
{
	float away = ember_linearDepth(depth);
	float off = away - u_distance;
	return clamp(sign(off) * max(abs(off) - u_range, 0.0) / max(away, 0.05), -1.0, 1.0);
}

// What brighter than white light counts for in a mean: less, or a single lamp fills the whole blur.
float ember_countsFor(vec3 screen)
{
	vec3 light = ember_toLight(screen) * ember_exposure();
	return 1.0 / (1.0 + 0.25 * max(light.r, max(light.g, light.b)));
}
