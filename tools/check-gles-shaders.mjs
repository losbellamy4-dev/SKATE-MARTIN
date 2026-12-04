// Compiles and links the Android board shaders (OpenGL ES 2.0 = GLSL ES 1.00) with a real GLSL ES
// compiler: WebGL 1 in headless Chromium (ANGLE's shader translator, same language as GLES 2.0).
// Also checks that every attribute/uniform name the Kotlin code looks up is active in the linked
// program (a typo would give location -1 and the board would silently not render).
//
//   node tools/check-gles-shaders.mjs        (needs Playwright + Chromium)
//
// This validates the shader source, not a specific phone's GPU driver.

import { readFileSync } from 'node:fs';
import { createRequire } from 'node:module';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const ROOT = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..');
const SRC = path.join(ROOT, 'app/src/main/java/com/skatemartin/app/render/BoardRenderer.kt');
const kt = readFileSync(SRC, 'utf8');

const shader = (name) => {
  const m = kt.match(new RegExp(`private const val ${name} = """([\\s\\S]*?)"""`));
  if (!m) throw new Error(`${name} not found in ${SRC}`);
  return m[1];
};
const vs = shader('VS');
const fs = shader('FS');
const lookups = (fn) => [...kt.matchAll(new RegExp(`${fn}\\(\\w+,\\s*"(\\w+)"\\)`, 'g'))].map((m) => m[1]);
const attribs = lookups('glGetAttribLocation');
const uniforms = lookups('glGetUniformLocation');

const require = createRequire(import.meta.url);
const { chromium } = require('playwright');
const browser = await chromium.launch();
let failed = false;
try {
  const page = await browser.newPage();
  const r = await page.evaluate(({ vs, fs }) => {
    const gl = document.createElement('canvas').getContext('webgl');
    if (!gl) return { error: 'WebGL 1 not available' };
    const compile = (type, src) => {
      const s = gl.createShader(type);
      gl.shaderSource(s, src);
      gl.compileShader(s);
      return { s, ok: gl.getShaderParameter(s, gl.COMPILE_STATUS), log: gl.getShaderInfoLog(s) };
    };
    const v = compile(gl.VERTEX_SHADER, vs);
    const f = compile(gl.FRAGMENT_SHADER, fs);
    const out = { vsOk: v.ok, vsLog: v.log, fsOk: f.ok, fsLog: f.log, renderer: gl.getParameter(gl.VERSION) };
    if (!v.ok || !f.ok) return out;
    const p = gl.createProgram();
    gl.attachShader(p, v.s);
    gl.attachShader(p, f.s);
    gl.linkProgram(p);
    out.linkOk = gl.getProgramParameter(p, gl.LINK_STATUS);
    out.linkLog = gl.getProgramInfoLog(p);
    out.attribs = Array.from({ length: gl.getProgramParameter(p, gl.ACTIVE_ATTRIBUTES) }, (_, i) => gl.getActiveAttrib(p, i).name);
    out.uniforms = Array.from({ length: gl.getProgramParameter(p, gl.ACTIVE_UNIFORMS) }, (_, i) => gl.getActiveUniform(p, i).name);
    return out;
  }, { vs, fs });

  if (r.error) throw new Error(r.error);
  console.log(`compiler: ${r.renderer}`);
  const report = (ok, what, detail = '') => { console.log(`${ok ? 'ok  ' : 'FAIL'}  ${what}${detail ? '  — ' + detail : ''}`); if (!ok) failed = true; };
  report(r.vsOk, 'vertex shader compiles (GLSL ES 1.00)', r.vsLog || '');
  report(r.fsOk, 'fragment shader compiles (GLSL ES 1.00)', r.fsLog || '');
  if (r.vsOk && r.fsOk) {
    report(r.linkOk, 'program links', r.linkLog || '');
    if (r.linkOk) {
      const missingA = attribs.filter((n) => !r.attribs.includes(n));
      const missingU = uniforms.filter((n) => !r.uniforms.includes(n));
      report(missingA.length === 0, `all ${attribs.length} attributes looked up by the Kotlin code are active`, missingA.join(', '));
      report(missingU.length === 0, `all ${uniforms.length} uniforms looked up by the Kotlin code are active`, missingU.join(', '));
      const unusedU = r.uniforms.filter((n) => !uniforms.includes(n));
      report(unusedU.length === 0, 'no active uniform is left without a lookup in the Kotlin code', unusedU.join(', '));
    }
  }
} finally {
  await browser.close();
}
process.exit(failed ? 1 : 0);
