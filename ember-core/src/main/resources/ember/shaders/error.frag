// Ember3D error shader (F3-011): magenta and black checks, drawn in dev runs where a shader failed to compile.
#include "ember/env.glsl"

void main()
{
	vec3 cell = floor(v_position * 2.0);
	float check = mod(cell.x + cell.y + cell.z, 2.0);
	out_FragColor = vec4(mix(vec3(1.0, 0.0, 1.0), vec3(0.0), check), 1.0);
}
