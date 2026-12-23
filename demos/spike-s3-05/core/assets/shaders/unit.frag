#include "ember/toon.glsl"
#include "ember/see_through.glsl"
varying vec2 v_uv;

void main()
{
	vec4 baseColor = getBaseColor();
	baseColor.rgb *= SRGBtoLINEAR(texture2D(u_skinMap, v_uv)).rgb;
	ember_writeColor(ember_pbrColor(baseColor), baseColor);
}
