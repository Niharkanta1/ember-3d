// Ember3D built-in shader ember.surface, fragment stage (F3-160): a surface made of pictures, lit as ember.pbr is.
#include "ember/surface.glsl"
#include "ember/see_through.glsl"

void main()
{
	float window = seeThroughAlpha();
	ember_surface();
	emberSurfaceColor.a *= window;
	ember_writeColor(ember_pbrColor(emberSurfaceColor), emberSurfaceColor);
}
