// Ember3D built-in shader ember.unlit, fragment stage (F3-011): base colour, texture and vertex colours; no lights.
#include "ember/output.glsl"

void main()
{
	vec4 baseColor = getBaseColor();
	ember_writeColor(baseColor.rgb, baseColor);
}
