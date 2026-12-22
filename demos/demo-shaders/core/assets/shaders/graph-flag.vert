// Made from graph-flag.graph.json by the shader graph (F3-119). Do not edit: saving the graph writes over it.
#if defined(texCoord0Flag) && !defined(textureFlag)
#define textureFlag
#endif
#define EMBER_VERTEX_OFFSET
vec3 ember_vertexOffset(vec3 position, vec3 normal, vec3 local, vec3 localNormal, vec2 uv, vec4 color);
#include "ember/standard.vert"

vec3 ember_vertexOffset(vec3 position, vec3 normal, vec3 local, vec3 localNormal, vec2 uv, vec4 color)
{
	float v1 = uv.x * u_strength;
	float v2 = sin(6.2831853 * (dot(position, normalize(vec3(1.0, 0.3, 0.0))) - 1.3 * u_time) / max(1.4, 0.001));
	float v3 = v1 * v2;
	vec3 v4 = vec3(0.0, 0.0, v3);
	return v4;
}
