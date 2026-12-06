// Ember3D internal shader ember.outline, vertex stage (F3-015): the inverted hull. The vertex after morphs and
// skinning, pushed out in clip space along its projected normal (the mesh's averaged outline normal) by
// u_outlineWidth pixels of a 1080-pixel-high screen (at least one pixel of the target), so the line has the same
// thickness at any distance and on any screen. Drawn with front faces culled.
#include "ember/transform.glsl"

varying vec3 v_position;

void main()
{
	mat4 skin = ember_skinning();
	vec4 pos = ember_worldPosition(skin);
	v_position = vec3(pos.xyz) / pos.w;
	vec4 clip = u_projViewTrans * pos;
#ifdef normalFlag
	vec3 normalW = ember_worldNormal(skin);
	vec2 direction = (u_projViewTrans * vec4(normalW, 0.0)).xy;
	float len = length(direction);
	if (len > 0.00001) {
		// pixels of the target drawn into, at least one, so outlines survive low-resolution targets (pixelate)
		float pixels = max(u_outlineWidth * u_screenSize.y / 1080.0, 1.0);
		vec2 perPixel = vec2(u_screenSize.y / u_screenSize.x, 1.0) * (2.0 / u_screenSize.y);   // in clip units
		clip.xy += direction / len * perPixel * pixels * clip.w;
	}
#endif
	gl_Position = clip;
}
