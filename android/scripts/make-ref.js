// Builds the reference .hwt files used by the Kotlin unit tests.
// usage: node android/scripts/make-ref.js   (writes into android/app/src/test/resources/ref/)
const fs = require('fs');
const path = require('path');
const HW = require('../../editor/core.js');

async function main() {
  const out = path.join(__dirname, '..', 'app', 'src', 'test', 'resources', 'ref');
  fs.mkdirSync(out, { recursive: true });
  const put = (name, data) => {
    fs.writeFileSync(path.join(out, name), Buffer.from(data));
    console.log('wrote', name, data.length);
  };

  const blank = await HW.newFace('Blank', 'HWHD07');
  put('blank.hwt', await HW.saveHwt(blank, 'Blank'));

  const retitled = await HW.newFace('Blank', 'HWHD07');
  put('retitled.hwt', await HW.saveHwt(retitled, 'A & <B>'));

  // one of everything the editor can add, on a fresh face
  const base = await HW.newFace('Sample', 'HWHD07');
  const images = [...base.images];
  const pic = (w, h, v) => {
    const raw = new Uint8Array(w * h * 4);
    for (let i = 0; i < raw.length; i += 4) { raw[i] = v; raw[i + 1] = 255 - v; raw[i + 2] = (v * 3) & 255; raw[i + 3] = 255; }
    images.push({ fmt: HW.ARGB8888, w, h, raw });
    return images.length - 1;
  };
  const p10 = pic(10, 20, 40);
  const p12 = pic(12, 12, 120);
  let layout = base.layout;
  const specs = [
    [2, { kind: 'text', x: 1, y: 2, w: 60, h: 30, color: [1, 2, 3, 255], font: 149, align: 1, source: 231, ambient: 0 }],
    [1, { kind: 'image', x: 3, y: 4, image: p10, ambient: 1 }],
    [1, { kind: 'digit', x: 5, y: 6, digits: [p12, p12, p12, p12, p12, p12, p12, p12, p12, p12], source: 62, ambient: 1 }],
    [1, { kind: 'bar', x: 7, y: 8, w: 10, h: 20, image: p10, source: 163 }],
    [2, { kind: 'number', x: 60, y: 130, w: 72, h: 20, digits: [p12, p12, p12, p12, p12, p12, p12, p12, p12, p12], defaults: [p12, p12], align: 1, source: 2 }],
  ];
  let ids = [];
  for (const [label, spec] of specs) { const r = HW.addLayer(layout, label, spec); layout = r.layout; ids.push(r.id); }
  const w = HW.addWidget(layout, {
    rect: { x: 0, y: 0, w: 50, h: 40 }, preview: p12, tapApp: 11,
    layers: [{ kind: 'number', x: 9, y: 10, w: 30, h: 20, digits: [p12, p12, p12, p12, p12, p12, p12, p12, p12, p12], defaults: [p12, p12], align: 1, source: 2 }],
  });
  layout = w.layout;
  const sample = await HW.openHwt(await HW.saveHwt({ ...base, layout, images }, 'Sample'));
  put('sample.hwt', await HW.saveHwt(sample, 'Sample'));
  put('sample.json', JSON.stringify({ ids, widget: w.id, images: images.length, picIndex: [p10, p12] }));

  // XML, flatten and hash references
  const text = new TextDecoder().decode(sample.entries.find((e) => e.name === 'description.xml').data);
  put('description.xml', text);
  const w194 = 64, h = 40, sky = new Uint8ClampedArray(w194 * h * 4);
  for (let y = 0; y < h; y++) for (let x = 0; x < w194; x++) sky.set([40 + (x >> 3), 90 + (y >> 2) + ((x * 7 + y * 13) % 3), 200 - (x >> 4), 255], (y * w194 + x) * 4);
  put('sky.bin', sky);
  const flat = HW.flatten(sky, w194, h, 6, 2);
  put('sky-flat.bin', flat);
  put('sky-flat-info.json', JSON.stringify({
    packed: HW.packedSize(HW.fromRGBA(HW.RGB565, w194, h, flat, false)),
    packedDither: HW.packedSize(HW.fromRGBA(HW.RGB565, w194, h, sky, true)),
  }));
  const few = HW.fewColours(sky, w194, h, 3, 1);
  put('sky-few.bin', few);
  put('sha.txt', await HW.sha256(new Uint8Array(Buffer.from('watchface test vector'))));
  const probe = Uint8Array.from({ length: 40 * 30 * 4 }, (_, i) => (i * 7919 + (i >> 5) * 31) % 256);
  put('speck.bin', probe);
  put('speck-mid.bin', HW.despeckle(probe, 40, 30));
}
main().catch((e) => { console.error(e); process.exit(1); });
