// Ember3D shader chunk "ember/output.glsl" (F3-011): writes the fragment colour, fragment stage.
// Vendored from gdx-gltf 2.3.0 (pbr.fs.glsl, the end of main), Copyright mgsx-dev, Apache License 2.0; see NOTICE in this folder.
#include "ember/material.glsl"
#include "ember/env.glsl"
#include "ember/fog.glsl"
#include "ember/detail_fade.glsl"
#ifdef emberToneFlag
#include "ember/tone_curves.glsl"
#endif

#ifdef emberGroundShadeFlag
uniform sampler2D u_emberShade;      // from above, a texel a cell (F3-147)
uniform vec4 u_emberShadeArea;       // its corner, 1 / its size in metres
#endif

// Writes out_FragColor from a linear colour: the model's flash (Model.flash, F3-016), gamma correction, fog, the
// material's blending and alpha test (alpha from baseColor), and the clipping plane.
void ember_writeColor(vec3 color, vec4 baseColor)
{
	ember_detailFade();
#ifdef emberFirstPassFlag
	// The first pass (F3-157): only where the surface is and which way it faces. Where a cut-out thing lets a little
	// through, what is behind it must still be drawn.
#if defined(blendedFlag) && defined(alphaTestFlag)
	if (baseColor.a * u_opacity < 0.996 || baseColor.a * u_opacity <= u_alphaTest)
		discard;
#endif
	applyClippingPlane();
#ifndef normalFlag
	out_FragColor = vec4(0.5, 0.5, 0.5, 0.0);
#elif defined(tangentFlag)
	out_FragColor = vec4(normalize(v_TBN[2]) * 0.5 + 0.5, 1.0);
#else
	out_FragColor = vec4(normalize(v_normal) * 0.5 + 0.5, 1.0);
#endif
#else
	color = mix(color, u_modelFlash.rgb, u_modelFlash.a);
#ifdef emberGroundShadeFlag
	float shade = texture(u_emberShade, (v_position.xz - u_emberShadeArea.xy) * u_emberShadeArea.zw).r;
	color *= shade * shade;   // about as bright on the screen as the number says
#endif
#ifdef GAMMA_CORRECTION
	out_FragColor = vec4(pow(color, vec3(1.0 / GAMMA_CORRECTION)), baseColor.a);
#else
	out_FragColor = vec4(color, baseColor.a);
#endif
	out_FragColor.rgb = ember_applyFog(out_FragColor.rgb);
#ifdef emberToneFlag
	out_FragColor.rgb = ember_toneHere(out_FragColor.rgb);   // F3-167
#endif
#ifdef blendedFlag
	out_FragColor.a = baseColor.a * u_opacity;
#ifdef alphaTestFlag
	if (out_FragColor.a <= u_alphaTest)
		discard;
#endif
#else
	out_FragColor.a = 1.0;
#endif
	applyClippingPlane();
#endif
}
