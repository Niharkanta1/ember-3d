// Ember3D internal post step of ember.glow on bright targets (F3-153): the picture at half the size.

varying vec2 v_uv;

void main()
{
	vec2 o = u_texelSize;
	out_FragColor = vec4(0.25 * (texture(u_source, v_uv + vec2(-o.x, -o.y)).rgb
			+ texture(u_source, v_uv + vec2(o.x, -o.y)).rgb + texture(u_source, v_uv + vec2(-o.x, o.y)).rgb
			+ texture(u_source, v_uv + vec2(o.x, o.y)).rgb), 1.0);
}
