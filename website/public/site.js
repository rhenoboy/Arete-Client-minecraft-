import { makeLogo } from './logo.js';

const $ = (query) => document.querySelector(query);
const all = (query) => [...document.querySelectorAll(query)];
const between = (least, value, most) => Math.min(Math.max(value, least), most);

const asked = matchMedia('(prefers-reduced-motion: reduce)');
let chosen = false; // someone whose computer asks for less motion can still turn it on
try { chosen = localStorage.getItem('motion') === 'on'; } catch {}
const calm = () => asked.matches && !chosen;

const show = $('.show'), stage = $('#stage'), canvas = $('#logo'), steps = all('.step'), huge = $('.huge'), road = $('#road');
const LAST = steps.length - 1;
const logo = await makeLogo(canvas).catch((error) => { console.warn(error); document.documentElement.classList.add('plain'); return null; });

// ---- Scrolling goes from scene to scene ----

let way = 1, place = 0, scene = -1, dirty = true, awake = true;
const top = (step) => step * way;
// Every scene stands still for a moment, and then goes over into the next one
const ease = (value) => {
  const whole = Math.floor(value), part = between(0, (value - whole - 0.22) / 0.56, 1);
  return whole + part * part * part * (part * (part * 6 - 15) + 10);
};
const words = (step, at) => {
  const far = at - step, seen = between(0, 1 - (Math.abs(far) - 0.12) / 0.3, 1);
  return { far, seen };
};
const move = (y) => {
  if (!logo) return;
  awake = y < show.offsetHeight;
  const next = calm() ? Math.round(between(0, y / way, LAST)) : ease(between(0, y / way, LAST));
  if (next === place && scene >= 0) return;
  place = next;
  dirty = true;
  logo.place = place;
  steps.forEach((step, turn) => {
    const { far, seen } = words(turn, place);
    step.style.opacity = seen;
    step.style.visibility = seen ? '' : 'hidden';
    step.style.transform = calm() ? '' : `translate3d(0, ${(-far * 9).toFixed(2)}vh, 0)`;
    step.style.filter = seen > 0 && seen < 1 && !calm() ? `blur(${((1 - seen) * 9).toFixed(1)}px)` : '';
    step.classList.toggle('on', seen > 0.5);
  });
  for (const part of [road, $('#pause')]) {
    part.style.opacity = between(0, 1 - place * 4, 1);
    part.style.visibility = place < 0.25 ? '' : 'hidden';
  }
  huge.style.opacity = between(0, (place - LAST + 0.6) / 0.6, 1);
  const now = Math.round(place);
  if (now === scene) return;
  if (scene === 0) logo.minecraft();
  if (now === 0 && scene > 0) roll(false);
  if (now === 6) count();
  scene = now;
};

// The numbers run up when they come in
const count = () => {
  if (calm()) return;
  const start = performance.now();
  const run = (time) => {
    const t = between(0, (time - start) / 1100, 1);
    for (const number of all('[data-to]')) number.textContent = Math.round(number.dataset.to * (1 - (1 - t) ** 4));
    if (t < 1) requestAnimationFrame(run);
  };
  requestAnimationFrame(run);
};

// ---- The name in the band decides which picture is on the screen ----

const HOLD = 6000; // a picture stands still for 5 seconds, and needs one to drive in
const apps = [
  [['wardrobe', 'title', 'crystal'], ['launcher', 'dragon', 'ice']],
  [['rblx-city', 'rblx-canyon', 'rblx-lake']],
  [['dc-overview', 'dc-colors']],
  [['sp']],
];
const names = all('.names li');
let app = 0, picture = 0, tour = 0, running = null, paused = false;
const shots = () => apps[app][Math.floor(tour / apps.length) % apps[app].length];
const view = () => {
  logo?.show(shots()[picture], app, calm());
  dirty = true;
  const next = shots()[picture + 1] ?? apps[(app + 1) % apps.length][0][0];
  if (next !== 'sp') logo?.picture(next);
};
// One name at a time, always moving. The next one starts when this one is gone on the right
function roll(first) {
  running?.cancel();
  if (first !== 'next') { tour = 0; app = 0; }
  picture = 0;
  const time = Math.max(shots().length * HOLD, 11000), name = names[app];
  for (const other of names) other.style.visibility = other === name ? 'visible' : '';
  if (calm()) running = name.animate([], time);
  else {
    // The very first name is already in the band, so the page doesn't open with an empty one
    const from = first === 'next' ? -name.offsetWidth : road.clientWidth * 0.04;
    running = name.animate([{ transform: `translateX(${from}px)` }, { transform: `translateX(${road.clientWidth}px)` }], { duration: time, fill: 'both' });
  }
  if (paused) running.pause();
  if (first !== true) view();
}
setInterval(() => {
  if (paused || !running || document.hidden || scene !== 0) return;
  if (running.playState === 'finished') {
    tour += 1;
    app = tour % apps.length;
    roll('next');
  } else if (Math.floor(Number(running.currentTime ?? 0) / HOLD) > picture && picture < shots().length - 1) {
    picture += 1;
    view();
  }
}, 60);
$('#pause').addEventListener('click', () => {
  paused = !paused;
  $('#pause').classList.toggle('off', paused);
  $('#pause').setAttribute('aria-label', paused ? 'Play' : 'Pause');
  if (paused) running?.pause(); else running?.play();
});

// ---- Drawing: only when something moves, and with fewer pixels when a computer can't keep up ----

let scale = 1, sway = 0, before = 0, slow = 0, quick = 0;
const fit = () => {
  way = (show.offsetHeight - stage.offsetHeight) / LAST;
  logo?.size(scale);
  scene = -1;
  move(scrollY);
  dirty = true;
};
const frame = (time) => {
  requestAnimationFrame(frame);
  if (!logo || !awake || document.hidden) { before = 0; return; }
  const past = before ? time - before : 16;
  before = time;
  const driving = logo.step(time);
  if (!calm() && !paused) { sway += Math.min(past, 50) / 1000; logo.sway = sway; dirty = true; }
  if (!dirty && !driving) return;
  dirty = false;
  logo.draw();
  if (past > 24 && past < 400) slow += 1; else if (++quick > 90) slow = quick = 0;
  if (slow > 20 && scale > 0.65) { scale -= 0.2; slow = quick = 0; logo.size(scale); }
};

// ---- Less motion ----

const motion = $('#motion');
const label = () => {
  motion.hidden = !asked.matches;
  motion.textContent = chosen ? 'Turn off motion' : 'Turn on motion';
  document.documentElement.classList.toggle('calm', calm());
};
const change = () => { label(); scene = -1; move(scrollY); roll(false); };
motion.addEventListener('click', () => {
  chosen = !chosen;
  try { localStorage.setItem('motion', chosen ? 'on' : 'off'); } catch {}
  change();
});
asked.addEventListener('change', change);

label();
if (logo) {
  await document.fonts.ready;
  new ResizeObserver(fit).observe(stage);
  fit();
  roll(true);
  requestAnimationFrame(frame);
  if (!calm()) {
    // The page opens in the dark: first the words, one by one, then the logo
    const title = $('h1');
    title.replaceChildren(...title.textContent.split(' ').flatMap((word) => [Object.assign(document.createElement('span'), { className: 'word', textContent: word }), ' ']));
    const arrive = { duration: 900, easing: 'cubic-bezier(.2, .7, .2, 1)', fill: 'backwards' };
    all('.word, .hero p').forEach((piece, turn) => piece.animate([{ opacity: 0, filter: 'blur(14px)', transform: 'translateY(.15em)' }, { opacity: 1, filter: 'blur(0)', transform: 'none' }], { ...arrive, delay: 100 + turn * 170 }));
    canvas.animate([{ opacity: 0 }, { opacity: 1 }], { ...arrive, duration: 1600, delay: 500 });
    road.animate([{ opacity: 0 }, { opacity: 1 }], { ...arrive, duration: 1600, delay: 500 });
  }
  for (const name of ['title', 'rblx-city', 'crystal']) logo.picture(name);
}
// The keyboard can reach a button in a scene that is not on the screen
stage.addEventListener('focusin', (event) => {
  const turn = steps.indexOf(event.target.closest('.step'));
  if (turn >= 0 && turn !== scene) scrollTo(0, top(turn));
});

// ---- Soft scrolling ----

// The page follows the wheel like a weight on a spring: it starts softly and stops softly.
// Touch, the keyboard and the scroll bar stay as the browser does them
let goal = null, here = 0, speed = 0, last = 0, pull = 10;
const stop = () => { goal = null; speed = 0; };
addEventListener('scroll', () => {
  if (goal !== null && Math.abs(scrollY - here) <= 2) return; // this is our own step
  stop();
  move(scrollY);
}, { passive: true });
const step = (now) => {
  if (goal === null) return;
  const time = between(0, now - last, 50) / 1000;
  last = now;
  // The exact answer for a spring that never swings past its goal, so slow frames can't make it jump
  const away = here - goal, push = speed + pull * away, fade = Math.exp(-pull * time);
  here = goal + (away + push * time) * fade;
  speed = (speed - pull * push * time) * fade;
  const done = Math.abs(goal - here) < 0.3 && Math.abs(speed) < 8;
  if (done) here = goal;
  scrollTo(0, here);
  move(here);
  if (done) stop(); else requestAnimationFrame(step);
};
const glide = (place, strength) => {
  const begin = goal === null;
  goal = between(0, place, document.documentElement.scrollHeight - innerHeight);
  pull = strength;
  if (!begin) return;
  here = scrollY;
  speed = 0;
  last = performance.now();
  requestAnimationFrame(step);
};
addEventListener('wheel', (event) => {
  if (calm() || event.ctrlKey || event.shiftKey || Math.abs(event.deltaX) > Math.abs(event.deltaY)) return;
  event.preventDefault();
  const by = event.deltaY * [1, 36, innerHeight][event.deltaMode];
  // A touchpad sends many small steps that are soft already, so follow those closely
  glide((goal ?? scrollY) + by, Math.abs(by) < 40 ? 28 : 9);
}, { passive: false });
addEventListener('keydown', stop);
addEventListener('pointerdown', stop);
document.addEventListener('click', (event) => {
  const link = event.target.closest('a[href^="#"]');
  const target = link && document.getElementById(link.hash.slice(1));
  if (!target || event.ctrlKey || event.metaKey || event.shiftKey) return;
  event.preventDefault();
  history.replaceState(null, '', link.hash);
  const place = target.id === 'download' ? top(LAST) : target.id === 'minecraft' ? top(1) : target.getBoundingClientRect().top + scrollY;
  if (calm()) scrollTo(0, place); else glide(place, 6);
  target.tabIndex = -1;
  target.focus({ preventScroll: true });
});

// ---- Download ----

// The installer comes from this website itself, see src/worker.js
const findRelease = async () => {
  const answer = await fetch('release');
  if (!answer.ok) return;
  const release = await answer.json();
  const links = all('[data-get]');
  if (!release) {
    $('#get-text').textContent = 'The newest version is on its way. Until then you can follow Arete on GitHub.';
    for (const link of links) { link.textContent = 'GitHub'; link.href = 'https://github.com/rhenoboy/Arete-Client-minecraft-'; }
    return;
  }
  $('#get-text').textContent = `Version ${release.version} for Minecraft on Windows, free and open source`;
  $('#mb').textContent = $('#mb').dataset.to = Math.round(release.size / 1e6);
  for (const link of links) link.addEventListener('click', () => {
    $('#get-text').textContent = 'Open Arete Client Setup in your downloads. Windows may show a warning, because the installer has no paid signature yet.';
    link.textContent = 'Download again';
  });
};
findRelease().catch(() => {}); // no answer: the page stays as it is
