// Ember3D built-in post effect "ember.fade" (F3-014): blends the picture into u_color by u_amount (0 = unchanged,
// 1 = only the colour), for scene transitions and death screens.

varying vec2 v_uv;

void main()
{
	vec3 c = texture(u_source, v_uv).rgb;
	out_FragColor = vec4(mix(c, u_color.rgb, clamp(u_amount, 0.0, 1.0)), 1.0);
}
