// Made from graph-water.graph.json by the shader graph (F3-119). Do not edit: saving the graph writes over it.
#define EMBER_VERTEX_OFFSET
vec3 ember_vertexOffset(vec3 position, vec3 normal, vec3 local, vec3 localNormal, vec2 uv, vec4 color);
#include "ember/standard.vert"

vec3 ember_vertexOffset(vec3 position, vec3 normal, vec3 local, vec3 localNormal, vec2 uv, vec4 color)
{
	float v1 = sin(6.2831853 * (dot(position, normalize(vec3(1.0, 0.0, 0.4))) - 0.8 * u_time) / max(3.0, 0.001));
	float v2 = v1 * 0.05;
	vec3 v3 = vec3(0.0, v2, 0.0);
	return v3;
}
