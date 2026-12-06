// Ember3D shader chunk "ember/post.glsl" (F3-014): helpers for post effect fragment stages, which get u_source (the
// picture so far), u_depth (the scene depth texture) and u_texelSize (1 / source size in pixels).

#include "ember/screen.glsl"

// The world distance from the camera stored in the scene depth texture at uv (along the view direction).
float ember_sceneDistance(vec2 uv)
{
	return ember_linearDepth(texture(u_depth, uv).r);
}

// Relative luminance of a linear colour (Rec. 709 weights).
float ember_luminance(vec3 c)
{
	return dot(c, vec3(0.2126, 0.7152, 0.0722));
}
