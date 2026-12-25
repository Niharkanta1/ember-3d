// Ember3D "ember/see_through_depth.frag" (F3-081): writes only the depth of what the see-through window leaves
// closed. The part's own shader then draws where its depth is equal, without discard and each pixel once.
#include "ember/see_through.glsl"
#include "ember/detail_fade.glsl"

void main()
{
	ember_detailFade();
	seeThroughAlpha();
	out_FragColor = vec4(0.0);
}
