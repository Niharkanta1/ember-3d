// Ember3D shader chunk "ember/scene_depth.glsl" (F3-016): the depth of the scene behind a transparent surface,
// fragment stage. Needs the shader feature "sceneDepth". GPUs with GL_ARM_shader_framebuffer_fetch_depth_stencil read
// the depth buffer in place (EMBER_DEPTH_FETCH); others read u_sceneDepth, a copy of the depth buffer made before the
// first draw with such a shader. Either way it holds every opaque model; without a copy the scene reads as far away.
#ifndef EMBER_SCENE_DEPTH
#error the chunk ember/scene_depth.glsl needs the shader feature sceneDepth
#endif
#include "ember/screen.glsl"

// Distance along the view direction, in world units, to what was drawn before at this pixel (the opaque scene).
float ember_sceneDistanceBehind()
{
#ifdef EMBER_DEPTH_FETCH
	return ember_linearDepth(gl_LastFragDepthARM);   // the depth buffer itself, read in the tile: no copy
#else
	return ember_linearDepth(texture2D(u_sceneDepth, ember_screenUV()).r);
#endif
}

// How far the opaque scene lies behind this fragment along the view direction, in world units (0 or more).
float ember_thickness()
{
	return max(ember_sceneDistanceBehind() - ember_fragmentDistance(), 0.0);
}
