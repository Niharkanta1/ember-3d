// Ember3D built-in post effect "ember.glow" (F3-014): adds the blurred bright pixels (u_glow, made by the engine's
// bright and blur steps) back onto the picture. Emissive materials above the threshold glow.

uniform sampler2D u_glow;
varying vec2 v_uv;

void main()
{
	vec3 c = texture(u_source, v_uv).rgb;
	vec3 g = texture(u_glow, v_uv).rgb;
	out_FragColor = vec4(c + g * u_tint.rgb * u_intensity, 1.0);
}
