{
  const REPO = 'rhenoboy/Arete-Client-minecraft-';
  const $ = (query) => document.querySelector(query);
  const all = (query) => [...document.querySelectorAll(query)];

  // ---- Round shapes ----

  // A path along points that only turn at right angles, with every corner round, inside and outside
  const roundPath = (points, radius) => {
    const real = points.filter(([x, y], i) => {
      const [px, py] = points.at(i - 1);
      return Math.abs(x - px) > 0.5 || Math.abs(y - py) > 0.5;
    });
    const toward = ([x, y], [tx, ty], far) => {
      const length = Math.hypot(tx - x, ty - y);
      return `${(x + ((tx - x) * far) / length).toFixed(1)} ${(y + ((ty - y) * far) / length).toFixed(1)}`;
    };
    return real.map((point, i) => {
      const before = real.at(i - 1), after = real[(i + 1) % real.length];
      const room = Math.min(...[before, after].map(([x, y]) => Math.hypot(x - point[0], y - point[1]) / 2));
      const r = Math.min(radius, room);
      const turn = (point[0] - before[0]) * (after[1] - point[1]) - (point[1] - before[1]) * (after[0] - point[0]);
      return `${i ? 'L' : 'M'}${toward(point, before, r)}A${r} ${r} 0 0 ${turn > 0 ? 1 : 0} ${toward(point, after, r)}`;
    }).join('') + 'Z';
  };

  const view = $('#view'), top = $('.corner-top'), bottom = $('.corner-bottom'), stairs = $('#stairs');
  const cut = () => {
    const radius = innerWidth > 960 ? 40 : 30;
    const w = view.clientWidth, h = view.clientHeight;
    const a = top.offsetWidth, b = top.offsetHeight;
    const c = w - bottom.offsetWidth, d = h - bottom.offsetHeight;
    view.style.clipPath = `path("${roundPath(
      c > 1 ? [[a, 0], [w, 0], [w, d], [c, d], [c, h], [0, h], [0, b], [a, b]] : [[a, 0], [w, 0], [w, d], [0, d], [0, b], [a, b]],
      radius,
    )}")`;

    const box = stairs.getBoundingClientRect();
    const above = stairs.offsetTop;
    const edge = [[0, above]];
    for (const step of all('.step')) {
      const { width, top: y, bottom: end } = step.getBoundingClientRect();
      edge.push([width, y - box.top + above], [width, end - box.top + above]);
    }
    edge.push([0, box.height + above]);
    $('#glass').style.clipPath = `path("${roundPath(edge, 24)}")`;
  };
  all('.steps .step').forEach((step, i) => step.style.setProperty('--n', i + 1));
  const resized = new ResizeObserver(cut);
  for (const element of [view, top, bottom, stairs]) resized.observe(element);

  // ---- Versions ----

  const versions = [
    ['26.4.1', 'Deep Freeze', 'Ice spikes above a frozen sea'],
    ['26.3', 'Wilderness Bound', 'An orange autumn forest by the sea'],
    ['26.2', 'Chaos Cubed', 'A glowing yellow sulfur cave'],
    ['26.1.2', 'Tiny Takeover', 'Cherry trees on green hills'],
    ['1.21.11', 'Mounts of Mayhem', 'A river through the jungle'],
    ['1.21.1', 'Tricky Trials', 'A trial chamber of copper and stone'],
    ['1.8.9', 'Bountiful Update', 'A village between green hills'],
  ];
  const list = $('#versions');
  let wanted = versions[0][0];
  for (const [version, name, scene] of versions) {
    const button = document.createElement('button');
    const round = new Image(58, 58);
    round.src = `img/${version}-round.webp`;
    round.alt = '';
    button.title = name;
    button.setAttribute('aria-pressed', version === wanted);
    button.append(round, version);
    button.addEventListener('click', async () => {
      wanted = version;
      for (const other of list.children) other.setAttribute('aria-pressed', other === button);
      const picture = new Image();
      picture.sizes = '100vw';
      picture.srcset = `img/${version}-960.webp 960w, img/${version}-1920.webp 1920w`;
      picture.src = `img/${version}-1920.webp`;
      picture.alt = `${scene}, in Minecraft with shaders`;
      picture.className = 'new';
      try { await picture.decode(); } catch { return; }
      if (wanted !== version) return; // another one was picked while this one was loading
      const old = [...view.children];
      view.append(picture);
      document.documentElement.style.setProperty('--glow', `url(img/${version}-glow.webp)`);
      setTimeout(() => old.forEach((image) => image.remove()), 600);
    });
    list.append(button);
  }

  // ---- On your screen ----

  const game = $('#game');
  for (const input of all('.controls input')) {
    const show = () => $(`[data-part=${input.dataset.for}]`).classList.toggle('off', !input.checked);
    input.addEventListener('change', show);
    show();
  }
  const colors = { White: '#f4f2ec', Gold: '#f2bb4b', Blue: '#8dd4ff', Green: '#98e28a', Red: '#ff9385', Purple: '#d2adff' };
  for (const [name, color] of Object.entries(colors)) {
    const button = document.createElement('button');
    button.style.setProperty('--dot', color);
    button.setAttribute('aria-label', name);
    button.setAttribute('aria-pressed', name === 'White');
    button.addEventListener('click', () => {
      game.style.setProperty('--color', color);
      for (const other of button.parentNode.children) other.setAttribute('aria-pressed', other === button);
    });
    $('#colors').append(button);
  }

  let visible = false;
  new IntersectionObserver(([entry]) => { visible = entry.isIntersecting; }, { threshold: 0.4 }).observe(game);
  const key = (name) => $(`[data-key="${name}"]`);
  addEventListener('keydown', (event) => {
    if (!visible || event.ctrlKey || event.metaKey || event.altKey) return;
    // Space keeps scrolling the page and pressing buttons, except when the game itself is chosen
    if (event.key === ' ') {
      if (document.activeElement !== game) return;
      event.preventDefault();
    }
    if ('wasd '.includes(event.key.toLowerCase())) key(event.key.toLowerCase()).classList.add('down');
  });
  // A key can be held on the keyboard while the mouse clicks, so letting go of the mouse leaves it alone
  let touched = null;
  const letGo = () => { touched?.classList.remove('down'); touched = null; };
  addEventListener('keyup', (event) => {
    if (event.key.length === 1 && 'wasd '.includes(event.key.toLowerCase())) key(event.key.toLowerCase()).classList.remove('down');
  });
  addEventListener('blur', () => all('.keys .down').forEach((button) => button.classList.remove('down')));
  addEventListener('pointerup', letGo);
  addEventListener('pointercancel', letGo);

  const clicks = [[], []];
  const count = () => {
    const since = performance.now() - 1000;
    clicks.forEach((times) => { while (times[0] < since) times.shift(); });
    $('#cps').textContent = `${clicks[0].length} | ${clicks[1].length}`;
  };
  game.addEventListener('pointerdown', (event) => {
    const pressed = event.target.closest('[data-key]');
    if (pressed) {
      touched = pressed;
      pressed.classList.add('down');
      return;
    }
    clicks[event.button === 2 ? 1 : 0].push(performance.now());
    count();
    setTimeout(count, 1050);
  });
  game.addEventListener('contextmenu', (event) => event.preventDefault());
  game.addEventListener('pointermove', (event) => {
    const box = game.getBoundingClientRect();
    const x = (event.clientX - box.left) / box.width, y = (event.clientY - box.top) / box.height;
    $('#place').textContent = `${1761 + Math.round((x - 0.5) * 24)} 63 ${2555 + Math.round((y - 0.5) * 24)}`;
  });
  // A Minecraft day lasts 20 minutes, so a minute in the game is 5/6 of a second
  let minutes = 6 * 60 + 21;
  setInterval(() => {
    if (!visible) return;
    minutes = (minutes + 1) % 1440;
    $('#time').textContent = [minutes / 60, minutes % 60].map((n) => String(Math.floor(n)).padStart(2, '0')).join(':');
  }, 2500 / 3);

  // ---- Screenshots ----

  const shots = $('#shots'), prev = $('#prev'), next = $('#next');
  const atStart = () => shots.scrollLeft < 8;
  const atEnd = () => shots.scrollLeft + shots.clientWidth > shots.scrollWidth - 8;
  const arrows = () => { prev.disabled = atStart(); next.disabled = atEnd(); };
  const go = (direction) => {
    const start = parseFloat(getComputedStyle(shots).scrollPaddingLeft);
    const places = [...shots.children].map((shot) => shot.offsetLeft - shots.offsetLeft - start);
    const here = shots.scrollLeft;
    const place = direction > 0 ? places.find((x) => x > here + 8) : places.findLast((x) => x < here - 8);
    const calm = matchMedia('(prefers-reduced-motion: reduce)').matches;
    shots.scrollTo({ left: place ?? (direction > 0 ? shots.scrollWidth : 0), behavior: calm ? 'auto' : 'smooth' });
  };
  prev.addEventListener('click', () => go(-1));
  next.addEventListener('click', () => go(1));
  shots.addEventListener('keydown', (event) => {
    if (event.key !== 'ArrowLeft' && event.key !== 'ArrowRight') return;
    event.preventDefault();
    go(event.key === 'ArrowRight' ? 1 : -1);
  });
  shots.addEventListener('scroll', arrows, { passive: true });
  new ResizeObserver(arrows).observe(shots);

  // ---- Download ----

  // As soon as there is a release with an installer, the buttons become download buttons by themselves
  const findRelease = async () => {
    const answer = await fetch(`https://api.github.com/repos/${REPO}/releases/latest`);
    if (!answer.ok) return;
    const { tag_name: tag, assets } = await answer.json();
    const installer = assets.find(({ name }) => name.endsWith('.exe'));
    if (!installer) return;
    const url = installer.browser_download_url;
    if (!url.startsWith(`https://github.com/${REPO}/`)) return;
    $('#get-title').textContent = 'Ready to play?';
    $('#get-text').textContent = `Arete Client ${tag.replace(/^v/, '')} for Windows, ${Math.round(installer.size / 1e6)} MB. Windows may show a warning, because the installer has no paid signature yet.`;
    $('#get svg').removeAttribute('hidden');
    $('#get span').textContent = 'Download for Windows';
    $('#get').href = url;
    $('[data-download] span').textContent = 'Download';
    $('[data-download]').href = url;
  };
  findRelease().catch(() => {}); // GitHub can't be reached: the page stays as it is
}
