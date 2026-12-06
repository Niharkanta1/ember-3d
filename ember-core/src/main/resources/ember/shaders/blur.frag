// Ember3D internal post step of ember.glow (F3-014): one direction of a 9-tap Gaussian blur in five bilinear taps.
// u_blurStep is one source texel along the blur direction, times glow's radius.

uniform vec2 u_blurStep;
varying vec2 v_uv;

void main()
{
	vec3 c = texture(u_source, v_uv).rgb * 0.2270270270;
	vec2 tapNear = u_blurStep * 1.3846153846;
	vec2 tapFar = u_blurStep * 3.2307692308;
	c += texture(u_source, v_uv + tapNear).rgb * 0.3162162162;
	c += texture(u_source, v_uv - tapNear).rgb * 0.3162162162;
	c += texture(u_source, v_uv + tapFar).rgb * 0.0702702703;
	c += texture(u_source, v_uv - tapFar).rgb * 0.0702702703;
	out_FragColor = vec4(c, 1.0);
}
