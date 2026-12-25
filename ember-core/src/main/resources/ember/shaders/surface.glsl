// Ember3D shader chunk "ember/surface.glsl" (F3-160): a surface made of pictures: colour, normal, and one for occlusion,
// roughness and metal, laid by the model's texture coordinates or by the place in the world. Fragment stage; include it
// instead of ember/pbr.glsl, call ember_surface() first, then ember_pbrColor(emberSurfaceColor).

vec4 emberSurfaceColor;    // linear
vec3 emberSurfaceNormal;
vec3 emberSurfaceOrm;      // open to the sky, roughness, metal

#define EMBER_ROUGHNESS(r) (emberSurfaceOrm.g)
#define EMBER_METAL(m) (emberSurfaceOrm.b)
#define EMBER_NORMAL(n) (emberSurfaceNormal)
#define EMBER_OPEN (emberSurfaceOrm.r)
#include "ember/pbr.glsl"

// One set of pictures at a point.
struct EmberLayer
{
	vec4 color;
	vec3 orm;
	vec3 normal;    // x right and y up in the picture, z out of it
};

// The direction in a normal picture. Only red and green are read, as the compressed one has no more; the engine's white
// picture, which stands for none, is flat.
vec3 ember_readNormal(vec4 t, float bump)
{
	if (t.r > 0.998 && t.g > 0.998)
		return vec3(0.0, 0.0, 1.0);
	vec2 xy = t.rg * 2.0 - 1.0;
	float z = sqrt(max(0.0, 1.0 - dot(xy, xy)));
	return vec3(xy * bump, z);
}

// Without a picture a surface is rough and no metal.
vec3 ember_readOrm(vec4 t)
{
	return t.r > 0.998 && t.g > 0.998 && t.b > 0.998 ? vec3(1.0, 1.0, 0.0) : t.rgb;
}

vec3 ember_surfaceSide()
{
#ifndef normalFlag
	return normalize(cross(dFdx(v_position), dFdy(v_position)));
#elif defined(tangentFlag)
	return normalize(v_TBN[2]);
#else
	return normalize(v_normal);
#endif
}

// The axes of the picture in the world: from the model's tangents, or from how the texture coordinates run.
mat3 ember_surfaceAxes(vec3 n, vec2 uv)
{
#if defined(normalFlag) && defined(tangentFlag)
	return mat3(normalize(v_TBN[0]), normalize(v_TBN[1]), n);
#else
	vec3 px = dFdx(v_position);
	vec3 py = dFdy(v_position);
	vec2 tx = dFdx(uv);
	vec2 ty = dFdy(uv);
	vec3 a = cross(py, n);
	vec3 b = cross(n, px);
	vec3 right = a * tx.x + b * ty.x;
	vec3 down = a * tx.y + b * ty.y;
	float most = max(dot(right, right), dot(down, down));
	if (most <= 0.0)
		return mat3(vec3(0.0), vec3(0.0), n);
	float s = (dot(cross(px, py), n) < 0.0 ? -1.0 : 1.0) / sqrt(most);
	return mat3(right * s, down * -s, n);
#endif
}

vec2 ember_surfaceUV()
{
#ifdef textureFlag
	return v_texCoord0;
#else
	return vec2(0.0);
#endif
}

// Where a triplanar picture is read on the side of the world's x, y or z, and which way it lies there.
vec2 ember_sideUV(int side, vec3 p, vec3 s)
{
	return side == 0 ? vec2(-p.z * s.x, -p.y) : side == 1 ? vec2(p.x, p.z * s.y) : vec2(p.x * s.z, -p.y);
}

vec3 ember_sideNormal(int side, vec3 t, vec3 n, vec3 s)
{
	return side == 0 ? vec3(abs(t.z) * n.x, n.y + t.y, n.z - t.x * s.x)
			: side == 1 ? vec3(n.x + t.x, abs(t.z) * n.y, n.z - t.y * s.y)
			: vec3(n.x + t.x * s.z, n.y + t.y, abs(t.z) * n.z);
}

vec3 ember_sideShares(vec3 n)
{
	vec3 w = pow(abs(n), vec3(6.0));
	return w / (w.x + w.y + w.z);
}

vec4 ember_linear(vec4 c)
{
	return vec4(pow(c.rgb, vec3(2.2)), c.a);
}

// Reads a set by texture coordinates, or by the place in the world when `metres` is above 0; normal in the world.
EmberLayer ember_readLayer(sampler2D colors, sampler2D normals, sampler2D orms, vec2 uv, mat3 axes, float metres,
		float bump)
{
	EmberLayer o;
	if (metres <= 0.0) {
		o.color = ember_linear(texture(colors, uv));
		o.orm = ember_readOrm(texture(orms, uv));
		o.normal = normalize(axes * ember_readNormal(texture(normals, uv), bump));
		return o;
	}
	vec3 n = axes[2];
	vec3 s = vec3(n.x < 0.0 ? -1.0 : 1.0, n.y < 0.0 ? -1.0 : 1.0, n.z < 0.0 ? -1.0 : 1.0);
	vec3 share = ember_sideShares(n);
	vec3 p = v_position / metres;
	vec3 dx = dFdx(p);
	vec3 dy = dFdy(p);
	o.color = vec4(0.0);
	o.orm = vec3(0.0);
	vec3 sum = vec3(0.0);
	for (int i = 0; i < 3; i++) {
		if (share[i] < 0.01)
			continue;
		vec2 at = ember_sideUV(i, p, s);
		vec2 ax = ember_sideUV(i, dx, s);
		vec2 ay = ember_sideUV(i, dy, s);
		o.color += ember_linear(textureGrad(colors, at, ax, ay)) * share[i];
		o.orm += ember_readOrm(textureGrad(orms, at, ax, ay)) * share[i];
		sum += ember_sideNormal(i, ember_readNormal(textureGrad(normals, at, ax, ay), bump), n, s) * share[i];
	}
	float all = 0.0;
	for (int i = 0; i < 3; i++)
		all += share[i] < 0.01 ? 0.0 : share[i];
	o.color /= all;
	o.orm /= all;
	o.normal = normalize(sum);
	return o;
}

// Sets emberSurfaceColor, emberSurfaceNormal and emberSurfaceOrm from u_color, u_normal, u_orm, u_detail and, with
// EMBER_SURFACE_WORN, the second set where u_mask says so.
void ember_surface()
{
	vec3 n = ember_surfaceSide();
	vec2 uv = ember_surfaceUV();
	mat3 axes = ember_surfaceAxes(n, uv);
#ifdef textureFlag
	float metres = u_triplanar ? u_metres : 0.0;
#else
	float metres = u_metres;
#endif
	EmberLayer layer = ember_readLayer(u_color, u_normal, u_orm, uv * u_repeat, axes, metres, u_bump);
	layer.color *= u_tint;
	layer.orm.gb *= vec2(u_rough, u_metal);
#ifdef EMBER_SURFACE_WORN
	float worn;
	if (metres > 0.0) {
		vec3 share = ember_sideShares(n);
		vec3 p = v_position / u_maskMetres;
		worn = texture(u_mask, p.zy).r * share.x + texture(u_mask, p.xz).r * share.y + texture(u_mask, p.xy).r * share.z;
	} else {
		worn = texture(u_mask, uv * u_maskRepeat).r;
	}
	float from = mix(1.0, -2.0 * u_edge, u_worn);
	worn = smoothstep(from, from + 2.0 * u_edge, worn);
	if (worn > 0.0) {
		EmberLayer second = ember_readLayer(u_color2, u_normal2, u_orm2, uv * u_repeat2, axes,
				metres > 0.0 ? u_metres2 : 0.0, u_bump);
		layer.color = mix(layer.color, second.color * u_tint2, worn);
		layer.orm = mix(layer.orm, second.orm, worn);
		layer.normal = normalize(mix(layer.normal, second.normal, worn));
	}
#endif
#ifdef EMBER_HDR
	if (u_detailBump > 0.0) {   // not on phones
		if (metres > 0.0) {
			vec3 share = ember_sideShares(n);
			int side = share.x > share.y && share.x > share.z ? 0 : share.y > share.z ? 1 : 2;
			vec3 s = vec3(n.x < 0.0 ? -1.0 : 1.0, n.y < 0.0 ? -1.0 : 1.0, n.z < 0.0 ? -1.0 : 1.0);
			float each = u_detailRepeat / metres;
			vec3 t = ember_readNormal(textureGrad(u_detail, ember_sideUV(side, v_position * each, s),
					ember_sideUV(side, dFdx(v_position) * each, s), ember_sideUV(side, dFdy(v_position) * each, s)),
					u_detailBump);
			layer.normal = normalize(layer.normal + ember_sideNormal(side, vec3(t.xy, 0.0), vec3(0.0), s));
		} else {
			vec3 t = ember_readNormal(texture(u_detail, uv * u_repeat * u_detailRepeat), u_detailBump);
			layer.normal = normalize(layer.normal + axes[0] * t.x + axes[1] * t.y);
		}
	}
#endif
#ifdef colorFlag
	layer.color *= v_color;
#endif
#ifdef EMBER_TINT
	layer.color.rgb *= EMBER_TINT;
#endif
	emberSurfaceColor = layer.color;
	emberSurfaceNormal = layer.normal;
	emberSurfaceOrm = vec3(mix(1.0, layer.orm.r, u_open), layer.orm.gb);
}
