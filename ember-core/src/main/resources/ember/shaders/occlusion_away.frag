// Ember3D "ember/occlusion_away.frag" (F3-157): the distances of every second pixel, for the occlusion at half size.
#include "ember/occlusion_view.glsl"
uniform HIGH sampler2D u_emberAoDepth;

void main()
{
	out_FragColor = vec4(ember_away(texelFetch(u_emberAoDepth, ivec2(gl_FragCoord.xy) * 2, 0).r));
}
