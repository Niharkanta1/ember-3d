// Ember3D shader chunk "ember/fog_over.frag" (F3-167): the picture with lit fog over it, where no tone mapping comes
// that could do it on the way.
#include "ember/fog_over.glsl"

varying vec2 v_uv;
uniform sampler2D u_source;

void main()
{
	vec3 light = pow(max(texture(u_source, v_uv).rgb, vec3(0.0)), vec3(2.2));
	out_FragColor = vec4(pow(ember_fogOver(light, v_uv), vec3(1.0 / 2.2)), 1.0);
}
