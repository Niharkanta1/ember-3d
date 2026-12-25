// Ember3D shader chunk "ember/lit_fog.vert" (F3-166): a slab of the fog's cells, with the places where each cell's
// line of sight goes through the camera's near and far plane.

attribute vec2 a_position;
uniform mat4 u_emberFogInverse;
varying vec3 v_near;
varying vec3 v_far;

void main()
{
	vec4 a = u_emberFogInverse * vec4(a_position, -1.0, 1.0);
	vec4 b = u_emberFogInverse * vec4(a_position, 1.0, 1.0);
	v_near = a.xyz / a.w;
	v_far = b.xyz / b.w;
	gl_Position = vec4(a_position, 0.0, 1.0);
}
