// Ember3D built-in shader ember.unlit, fragment stage (F3-011): base colour, texture and vertex colours; no lights.
#include "ember/output.glsl"
#include "ember/see_through.glsl"

void main()
{
	float window = seeThroughAlpha();
	vec4 baseColor = getBaseColor();
	baseColor.a *= window;
	ember_writeColor(baseColor.rgb, baseColor);
}
