// Made from graph-outline.graph.json by the shader graph (F3-119). Do not edit: saving the graph writes over it.
#include "ember/post.glsl"
#include "ember/noise.glsl"
varying vec2 v_uv;

vec3 graph_scene(vec2 uv)
{
	return texture(u_source, uv).rgb;
}

float graph_code5(float width, float least)
{
vec2 px = u_texelSize * max(width * u_screenSize.y / 1080.0, 1.0);
float here = ember_sceneDistance(v_uv);
float far = here;
far = max(far, ember_sceneDistance(v_uv + vec2(px.x, 0.0)));
far = max(far, ember_sceneDistance(v_uv - vec2(px.x, 0.0)));
far = max(far, ember_sceneDistance(v_uv + vec2(0.0, px.y)));
far = max(far, ember_sceneDistance(v_uv - vec2(0.0, px.y)));
return step(least, (far - here) / here);
}

void main()
{
	vec3 v1 = graph_scene(v_uv);
	float v2 = graph_code5(u_width, u_least);
	vec3 v3 = mix(v1, u_ink.rgb, v2);
	out_FragColor = vec4(v3, 1.0);
}
