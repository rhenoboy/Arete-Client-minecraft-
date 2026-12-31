// Four screens with a metal edge, one for each client, and the Arete logo in metal.
// `still(scene)` puts it in one scene, `between(place)` anywhere on the way from one scene to the next.
import * as T from './three.js';

const APPS = [
  { name: 'MC', light: '#ffb45a', picture: 'wardrobe' },
  { name: 'RBLX', light: '#35e0a0', picture: 'rblx-lake' },
  { name: 'DC', light: '#5b8cff', picture: 'dc-overview' },
  { name: 'SP', light: '#ffffff', picture: null },
];

// ---- The shape, from the logo itself (80 by 80) ----

const arc = (x, y, r, from, to, steps = 18) => Array.from({ length: steps + 1 }, (_, i) => {
  const a = from + (to - from) * i / steps;
  return [x + Math.cos(a) * r, y + Math.sin(a) * r];
});
const DEG = Math.PI / 180;
const long = Math.atan2(66.4 - 13.6, 13.5 - 38); // the way the long leg leans
const outlines = [
  [...arc(38, 13.6, 11, long + Math.PI / 2, long + Math.PI * 1.5), ...arc(13.5, 66.4, 11, long - Math.PI / 2, long + Math.PI / 2)],
  [...arc(53.85, 25.04, 4, 205 * DEG, 332.5 * DEG), ...arc(67.5, 66.4, 11, -27.5 * DEG, 152.5 * DEG), ...arc(46.42, 41.07, 4, 152.5 * DEG, 205 * DEG, 6)],
  arc(41, 63.4, 8, 0, Math.PI * 1.96, 40),
];
const S = 1 / 27;
const inset = (points, by) => points.map(([x, y], i) => {
  const [ax, ay] = points[(i + points.length - 1) % points.length], [bx, by_] = points[(i + 1) % points.length];
  const l = Math.hypot(bx - ax, by_ - ay) || 1;
  return [x - (by_ - ay) / l * by, y + (bx - ax) / l * by];
});
const trace = (path, points) => {
  points.forEach(([x, y], i) => path[i ? 'lineTo' : 'moveTo']((x - 40.4) * S, (40 - y) * S));
  path.closePath();
  return path;
};
const shapes = (by, hole) => outlines.map((points) => {
  const shape = trace(new T.Shape(), inset(points, by));
  if (hole !== undefined) shape.holes.push(trace(new T.Path(), inset(points, hole)));
  return shape;
});
const solid = (by, depth, bevel, hole) => {
  const geometry = new T.ExtrudeGeometry(shapes(by, hole), { depth, bevelThickness: bevel, bevelSize: bevel, bevelOffset: -bevel, bevelSegments: 4, curveSegments: 1 });
  geometry.translate(0, 0, -depth / 2);
  const place = geometry.attributes.position, uv = geometry.attributes.uv;
  for (let i = 0; i < place.count; i++) uv.setXY(i, place.getX(i) / S / 78 + 0.5, place.getY(i) / S / 78 + 0.5);
  return geometry;
};

// A screen, 16 by 10
const WIDE = 3.6, HIGH = 2.25;
const screen = () => {
  const w = WIDE / 2, h = HIGH / 2, r = 0.09, shape = new T.Shape();
  shape.moveTo(-w + r, -h);
  shape.lineTo(w - r, -h); shape.absarc(w - r, -h + r, r, -Math.PI / 2, 0);
  shape.lineTo(w, h - r); shape.absarc(w - r, h - r, r, 0, Math.PI / 2);
  shape.lineTo(-w + r, h); shape.absarc(-w + r, h - r, r, Math.PI / 2, Math.PI);
  shape.lineTo(-w, -h + r); shape.absarc(-w + r, -h + r, r, Math.PI, Math.PI * 1.5);
  const geometry = new T.ExtrudeGeometry(shape, { depth: 0.07, bevelThickness: 0.022, bevelSize: 0.022, bevelSegments: 4, curveSegments: 10 });
  geometry.translate(0, 0, -0.035);
  const place = geometry.attributes.position, uv = geometry.attributes.uv;
  for (let i = 0; i < place.count; i++) uv.setXY(i, place.getX(i) / WIDE + 0.5, place.getY(i) / HIGH + 0.5);
  return geometry;
};

// ---- What it is made of ----

// The room it stands in is only there as a reflection: a few soft lamps in the dark
const room = (renderer) => {
  const scene = new T.Scene();
  const lamp = (x, y, z, w, h, power) => {
    const mesh = new T.Mesh(new T.PlaneGeometry(w, h), new T.MeshBasicMaterial({ color: new T.Color(power, power, power), side: T.DoubleSide }));
    mesh.position.set(x, y, z);
    mesh.lookAt(0, 0, 0);
    scene.add(mesh);
  };
  lamp(0, 9, 2, 12, 3, 9);
  lamp(-9, 2, 5, 2, 9, 7);
  lamp(9, 1, 1, 1.4, 10, 10);
  lamp(3, -7, 5, 7, 1, 1.6);
  lamp(0, 3, -9, 14, 1.5, 4);
  const maker = new T.PMREMGenerator(renderer);
  const map = maker.fromScene(scene, 0.03).texture;
  maker.dispose();
  return map;
};

// A screen shows a picture. The next one drives in from the left, like a car, and smears out while it is fast
const plateFace = (first) => {
  const material = new T.MeshStandardMaterial({ color: '#050505', roughness: 0.4, metalness: 0, envMapIntensity: 0.35 });
  const uniforms = { one: { value: first }, two: { value: first }, way: { value: 0 }, rush: { value: 0 }, bright: { value: 1 } };
  material.onBeforeCompile = (shader) => {
    Object.assign(shader.uniforms, uniforms);
    shader.vertexShader = shader.vertexShader.replace('void main() {', 'varying vec2 spot;\nvoid main() {\n  spot = uv;');
    shader.fragmentShader = shader.fragmentShader
      .replace('void main() {', `varying vec2 spot;
        uniform sampler2D one, two; uniform float way, rush, bright;
        vec3 look(vec2 at) {
          float x = at.x - way * 1.12;
          if (x >= 0.0) return texture2D(one, vec2(x, at.y)).rgb;
          return x > -0.12 ? vec3(0.0) : texture2D(two, vec2(x + 1.12, at.y)).rgb;
        }
        void main() {`)
      // The picture keeps its own colors, whatever the lamps do
      .replace('#include <opaque_fragment>', 'outgoingLight = totalEmissiveRadiance;\n#include <opaque_fragment>')
      .replace('#include <emissivemap_fragment>', `vec2 at = vec2(clamp(spot.x + (spot.y - 0.5) * rush * 0.5, 0.0, 1.0), spot.y);
        vec3 seen = vec3(0.0);
        if (rush > 0.005) { for (int i = 0; i < 9; i++) seen += look(vec2(clamp(at.x + (float(i) - 4.0) * rush * 0.03, 0.0, 1.0), at.y)) / 9.0; }
        else seen = look(spot);
        totalEmissiveRadiance += seen * bright * 1.08;`);
  };
  return { material, uniforms };
};

// Spotify has nothing to show yet, so its screen has a blank record
const record = () => {
  const canvas = Object.assign(document.createElement('canvas'), { width: 1280, height: 800 });
  const pen = canvas.getContext('2d');
  pen.fillStyle = '#101010';
  pen.fillRect(0, 0, 1280, 800);
  const disc = (r, color) => { pen.fillStyle = color; pen.beginPath(); pen.arc(640, 400, r, 0, 7); pen.fill(); };
  disc(350, '#030303');
  const shine = pen.createConicGradient(0.6, 640, 400);
  for (const [at, value] of [[0, 26], [0.1, 170], [0.2, 26], [0.5, 22], [0.6, 150], [0.7, 24], [1, 26]]) shine.addColorStop(at, `rgb(${value},${value},${value})`);
  pen.strokeStyle = shine;
  for (let r = 134; r < 346; r += 5) { pen.lineWidth = r % 3 === 0 ? 2.6 : 1.4; pen.beginPath(); pen.arc(640, 400, r, 0, 7); pen.stroke(); }
  disc(116, '#f2f2f2');
  disc(12, '#101010');
  return canvas;
};

// ---- The scenes: where every part is ----

const scenes = (wide, tall) => {
  // On a wide window the screens stand next to the words, on a phone above them
  const phone = wide < tall;
  const side = phone ? 0 : wide * 0.215, up = phone ? tall * 0.17 : 0.1, size = phone ? wide / 3.95 : Math.min(1.12, wide / 7.7);
  // Every part: x, y, z and how bright it is. The logo comes first, then the four screens
  const left = [-9, 0, 0.6, 1], right = (turn) => [9 + turn, 0, 0.6 - turn * 0.2, 1];
  // One screen in front. The ones before it have driven off to the right, the ones after it wait behind it
  const show = (app) => [left, ...APPS.map((_, turn) => {
    const from = turn - app;
    return from < 0 ? right(app - turn) : [0, from * 0.1, -from * 0.55, from ? 0.13 : 1];
  })];
  const line = [[0, 0, 2.5, 1], ...APPS.map((_, turn) => [0, 0, 1.15 - turn * 1.15, 1])];
  const alone = [[0, 0, 0, 1], ...APPS.map((_, turn) => right(turn))];
  const lean = phone ? 0.2 : 0.3;
  return [
    { x: side, y: phone ? tall * 0.23 : 0.46, size: phone ? size * 0.94 : size * 0.95, tilt: 0.05, turn: -lean, spin: 0, light: 0, parts: show(0) },
    { x: side, y: up, size, tilt: 0.05, turn: -lean, spin: 0, light: 0, parts: show(0) },
    { x: -side, y: up, size, tilt: 0.05, turn: lean, spin: 0, light: 1, parts: show(1) },
    { x: side, y: up, size, tilt: 0.05, turn: -lean, spin: 0, light: 2, parts: show(2) },
    { x: -side, y: up, size, tilt: 0.05, turn: lean, spin: 0, light: 3, parts: show(3) },
    { x: phone ? wide * 0.06 : wide * 0.05, y: phone ? up : -0.3, size: size * (phone ? 0.56 : 0.72), tilt: 0.2, turn: -0.95, spin: 0.3, light: 3, parts: line },
    { x: side, y: up, size: size * (phone ? 1.1 : 0.96), tilt: 0.04, turn: -0.5, spin: Math.PI * 2, light: 3, parts: alone },
    { x: 0, y: phone ? up : 0.32, size: size * (phone ? 0.9 : 0.8), tilt: 0.02, turn: -0.3, spin: Math.PI * 2, light: 0, parts: alone },
  ];
};

export const makeLogo = async (canvas) => {
  const renderer = new T.WebGLRenderer({ canvas, alpha: true, antialias: true, powerPreference: 'high-performance' });
  renderer.toneMapping = T.NeutralToneMapping;
  const scene = new T.Scene();
  scene.environment = room(renderer);
  const camera = new T.PerspectiveCamera(26, 1, 0.1, 60);
  camera.position.z = 10;
  const tall = 2 * camera.position.z * Math.tan(13 * DEG);

  const loader = new T.TextureLoader();
  const ready = {};
  const picture = (name) => ready[name] ??= loader.loadAsync(`img/${name}.webp`).then((map) => {
    map.colorSpace = T.SRGBColorSpace;
    map.anisotropy = 4;
    renderer.initTexture(map); // hands it to the graphics chip now, so the drive itself doesn't stutter
    return map;
  });
  const blank = new T.CanvasTexture(record());
  blank.colorSpace = T.SRGBColorSpace;
  ready.sp = Promise.resolve(blank);

  const steel = new T.MeshStandardMaterial({ color: '#c9ccd1', metalness: 1, roughness: 0.2 });
  const dark = new T.MeshStandardMaterial({ color: '#53565c', metalness: 1, roughness: 0.34 });
  const black = new T.MeshStandardMaterial({ color: '#3a3c42', metalness: 1, roughness: 0.3 });
  const faces = await Promise.all(APPS.map(async (app) => plateFace(await picture(app.picture ?? 'sp'))));
  const plate = screen();
  const badge = new T.Group();
  const front = new T.Mesh(solid(1.7, 0.03, 0.014), black), rim = new T.Mesh(solid(0, 0.1, 0.035, 2.4), steel), back = new T.Mesh(solid(0, 0.3, 0.045), dark);
  front.position.z = 0.17;
  rim.position.z = 0.19;
  badge.add(front, rim, back);
  const parts = [badge, ...faces.map((face) => new T.Mesh(plate, [face.material, steel]))];
  const logo = new T.Group();
  logo.add(...parts);
  scene.add(logo);
  const lamp = new T.PointLight('#fff', 40, 0, 1.6);
  scene.add(lamp);

  // The light on the ground
  const spot = document.createElement('canvas');
  spot.width = spot.height = 256;
  const pen = spot.getContext('2d'), soft = pen.createRadialGradient(128, 128, 0, 128, 128, 128);
  for (let i = 0; i <= 10; i++) soft.addColorStop(i / 10, `rgba(255,255,255,${(1 - i / 10) ** 2.4})`);
  pen.fillStyle = soft;
  pen.fillRect(0, 0, 256, 256);
  const glow = new T.Mesh(new T.PlaneGeometry(1, 1), new T.MeshBasicMaterial({ map: new T.CanvasTexture(spot), transparent: true, blending: T.AdditiveBlending, depthWrite: false, toneMapped: false }));
  glow.renderOrder = -1;
  scene.add(glow);
  // On the first screen a small metal logo stands at the bottom, and the names drive past behind it
  const small = badge.clone(), ground = glow.clone();
  ground.material = glow.material.clone();
  scene.add(small, ground);

  const colors = APPS.map((app) => new T.Color(app.light));
  const now = new T.Color(), aim = new T.Color();
  let list = [], place = 0, sway = 0, hero = 0, heroColor = colors[0].clone(), drive = null, heroApp = 0, round = 0;

  const size = (scale) => {
    const w = canvas.clientWidth, h = canvas.clientHeight;
    renderer.setPixelRatio(Math.min(devicePixelRatio, 1.5) * scale);
    renderer.setSize(w, h, false);
    camera.aspect = w / h;
    camera.updateProjectionMatrix();
    list = scenes(tall * camera.aspect, tall);
  };
  const mix = T.MathUtils.lerp;
  const draw = () => {
    const from = Math.min(Math.floor(place), list.length - 2), t = place - from, a = list[from], b = list[from + 1];
    const s = mix(a.size, b.size, t);
    logo.position.set(mix(a.x, b.x, t), mix(a.y, b.y, t) + Math.sin(sway * 0.9) * 0.03, 0);
    logo.rotation.set(mix(a.tilt, b.tilt, t) + Math.sin(sway * 0.7) * 0.025, mix(a.turn, b.turn, t) + Math.sin(sway * 0.5) * 0.09, 0);
    logo.scale.setScalar(s);
    parts.forEach((part, i) => {
      const p = a.parts[i], q = b.parts[i];
      part.position.set(mix(p[0], q[0], t), mix(p[1], q[1], t), mix(p[2], q[2], t));
      part.visible = Math.abs(part.position.x) < 8.5;
      if (i > 0) faces[i - 1].uniforms.bright.value = mix(p[3], q[3], t);
    });
    badge.rotation.y = mix(a.spin, b.spin, t);
    now.copy(from === 0 ? heroColor : colors[a.light]).lerp(aim.copy(colors[b.light]), t);
    lamp.color.copy(now);
    lamp.position.set(logo.position.x + 0.6, logo.position.y - 2.3 * s, 1.6);
    glow.material.color.copy(now).multiplyScalar(0.24);
    glow.position.set(logo.position.x, logo.position.y - 1.42 * s, -1.4);
    glow.scale.set(8 * s, 2 * s, 1);
    // It sinks into the ground when the scrolling starts
    small.visible = ground.visible = place < 0.6;
    if (small.visible) {
      const phone = camera.aspect < 1, big = phone ? tall * camera.aspect * 0.15 : 0.4, low = -tall / 2 + (phone ? tall * 0.165 : 0.92) - place * 5;
      small.position.set(0, low + Math.sin(sway * 0.8) * 0.02, 1);
      small.rotation.set(0.04, -0.35 + Math.sin(sway * 0.5) * 0.25 + round, 0);
      small.scale.setScalar(big);
      ground.material.color.copy(now).multiplyScalar(0.3 * Math.max(0, 1 - place * 3));
      ground.position.set(0, low - 2.3 * big, -1.4);
      ground.scale.set(big * 13, big * 2.6, 1);
    }
    renderer.render(scene, camera);
  };

  const face = faces[0].uniforms;
  return {
    count: () => list.length, size, draw, picture,
    set place(value) { place = value; },
    set sway(value) { sway = value; },
    // A new picture on the front, only at the top of the page
    async show(name, app, calm) {
      const map = await picture(name);
      if (drive) { face.one.value = face.two.value; drive = null; }
      face.two.value = map;
      const start = performance.now(), old = heroColor.clone(), turn = app === heroApp || calm ? 0 : Math.PI * 2;
      heroApp = app;
      drive = (time) => {
        const t = calm ? 1 : T.MathUtils.clamp((time - start) / 1000, 0, 1);
        const ease = t < 0.5 ? 8 * t ** 4 : 1 - 8 * (1 - t) ** 4;
        face.way.value = ease;
        face.rush.value = calm ? 0 : Math.min(32 * Math.min(t, 1 - t) ** 3 / 4, 1);
        heroColor.copy(old).lerp(colors[app], ease);
        round = t < 1 ? turn * ease : 0; // a new client: the small logo turns around once
        if (t < 1) return;
        face.one.value = map;
        face.way.value = face.rush.value = 0;
        drive = null;
      };
    },
    step(time) { drive?.(time); return Boolean(drive); },
    // The first screen belongs to Minecraft again before the scrolling starts
    async minecraft() { if (drive) drive(Infinity); face.one.value = face.two.value = await picture('wardrobe'); face.way.value = 0; heroColor.copy(colors[0]); },
  };
};
