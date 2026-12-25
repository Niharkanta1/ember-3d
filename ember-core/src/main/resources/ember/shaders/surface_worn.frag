// Ember3D built-in shader ember.surface_worn, fragment stage (F3-160): as ember.surface, with a second set of pictures
// (rust, dirt, moss) where a mask says so.
#define EMBER_SURFACE_WORN
#include "ember/surface.glsl"
#include "ember/see_through.glsl"

void main()
{
	float window = seeThroughAlpha();
	ember_surface();
	emberSurfaceColor.a *= window;
	ember_writeColor(ember_pbrColor(emberSurfaceColor), emberSurfaceColor);
}
