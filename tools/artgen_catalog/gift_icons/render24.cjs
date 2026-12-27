'use strict';

// ToolGT's CLI presets skip 24. Project once at 24*8, sample neighbouring
// subpixel phases and average only covered colours (straight alpha).
const fs = require('node:fs');
const path = require('node:path');
const tool = require('node:module').createRequire(path.resolve(process.argv[2]));
const gt = tool('./src/delivery');
const { project } = tool('./src/raster');
const { collect } = tool('./src/surface');
const { resolve } = tool('./src/paint');
const { PNG } = tool('pngjs');

function translate(view, x, y) {
  const { N, basis } = view;
  const result = { N, basis, local: i => view.local(i - x - y * N) };
  for (const name of ['normals', 'depth', 'colors', 'ids']) {
    const src = view[name];
    const dest = result[name] = new src.constructor(src.length);
    if (name === 'ids') dest.fill(-1);
    const stride = name === 'normals' ? 3 : 1;
    const count = (N - Math.abs(x)) * stride;
    for (let row = Math.max(0, y); row < N + Math.min(0, y); row++) {
      const start = ((row - y) * N + Math.max(-x, 0)) * stride;
      dest.set(src.subarray(start, start + count), (row * N + Math.max(x, 0)) * stride);
    }
  }
  return result;
}

function render(model, recipe, [x, y]) {
  if (recipe.size !== 24 || recipe.samples !== 8) throw Error('Expected 24px and 8 samples');
  const options = { ...gt.config({ ...recipe, size: 32 }), size: 24 };
  const view = project(model, options);
  const image = new PNG({ width: 24, height: 24 });
  const phases = [-2, -1, 1, 2];
  const sum = new Uint16Array(image.data.length);
  for (const dx of phases) {
    for (const dy of phases) {
      const surface = collect(translate(view, x + dx, y + dy), options);
      const { data } = resolve(surface, options, 'bare');
      for (let i = 0; i < sum.length; i += 4) {
        if (!data[i + 3]) continue;
        for (let k = 0; k < 3; k++) sum[i + k] += data[i + k];
        sum[i + 3]++;
      }
    }
  }
  for (let i = 0; i < sum.length; i += 4) {
    const count = sum[i + 3];
    if (!count) continue;
    for (let k = 0; k < 3; k++) image.data[i + k] = Math.round(sum[i + k] / count);
    image.data[i + 3] = Math.round(255 * count / phases.length ** 2);
  }
  return image;
}

function bake({ model, png, recipe, offset }) {
  const mesh = gt.load(model);
  const image = render(mesh.model, recipe, offset);
  const bytes = PNG.sync.write(image);
  const bounds = [24, 24, -1, -1];
  const empty = [];
  for (let y = 0; y < 24; y++) {
    for (let x = 0; x < 24; x++) {
      if (!image.data[(y * 24 + x) * 4 + 3]) continue;
      bounds[0] = Math.min(bounds[0], x);
      bounds[1] = Math.min(bounds[1], y);
      bounds[2] = Math.max(bounds[2], x);
      bounds[3] = y;
    }
    if (bounds[3] !== y) empty.push(y);
  }
  if (bounds[3] < 0 || empty.some(y => y > bounds[1] && y < bounds[3])) throw Error(model);
  fs.mkdirSync(path.dirname(png), { recursive: true });
  fs.writeFileSync(png, bytes);
  return {
    source: model, source_sha256: mesh.source_sha256, faces: gt.inspect(mesh.model).faces,
    png: path.basename(png), png_sha256: gt.sha256(bytes), bounds, settings: recipe, offset
  };
}

const models = JSON.parse(fs.readFileSync(process.argv[3], 'utf8')).map(bake);
console.log(JSON.stringify({ ok: true, total: models.length, failed: 0, models }));
