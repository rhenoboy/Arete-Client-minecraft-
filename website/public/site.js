{
  const $ = (query) => document.querySelector(query);
  const all = (query) => [...document.querySelectorAll(query)];
  const calm = matchMedia('(prefers-reduced-motion: reduce)');
  const small = matchMedia('(max-width: 760px)');

  // ---- Rides: scrolling down moves these parts sideways ----

  const rides = all('.ride').map((ride) => ({ ride, track: ride.querySelector('.track'), back: ride.classList.contains('back'), way: 0 }));
  const words = all('.ride .scene').map((scene) => ({ scene, word: scene.querySelector('.word') }));
  const move = () => {
    for (const { ride, track, back, way } of rides) {
      if (!way) continue;
      const done = Math.min(Math.max(-ride.getBoundingClientRect().top, 0), way);
      track.style.transform = `translate3d(${back ? done - way : -done}px, 0, 0)`;
    }
    // The words are far away, so they pass more slowly than the land
    for (const { scene, word } of words) {
      const place = rides[0].way ? scene.getBoundingClientRect().left / innerWidth : 0;
      if (Math.abs(place) <= 1) word.style.transform = `translate3d(${(place * -22).toFixed(3)}vw, 0, 0)`;
    }
  };
  const measure = () => {
    const on = !calm.matches && !small.matches;
    for (const item of rides) {
      item.ride.classList.toggle('on', on);
      item.way = on ? item.track.offsetWidth - document.documentElement.clientWidth : 0;
      item.ride.style.height = on ? `${item.way + innerHeight}px` : '';
      if (!on) item.track.style.transform = '';
    }
    move();
  };
  new ResizeObserver(measure).observe(document.documentElement);
  for (const { track } of rides) new ResizeObserver(measure).observe(track);
  calm.addEventListener('change', measure);
  addEventListener('scroll', move, { passive: true });

  // ---- Soft scrolling ----

  // The page glides to where the wheel wants it. Touch, the keyboard and the scroll bar stay as the browser does them
  let goal = null, here = 0, last = 0, slow = 1;
  const stop = () => { goal = null; };
  const step = (now) => {
    if (goal === null) return;
    if (Math.abs(scrollY - here) > 3) return stop(); // something else scrolled
    const time = Math.min(now - last, 50);
    last = now;
    here += (goal - here) * (1 - Math.exp(-time / slow));
    if (Math.abs(goal - here) < 0.5) here = goal;
    scrollTo(0, here);
    move();
    if (here === goal) stop(); else requestAnimationFrame(step);
  };
  const glide = (place, speed) => {
    const start = goal === null;
    goal = Math.min(Math.max(place, 0), document.documentElement.scrollHeight - innerHeight);
    slow = speed;
    if (!start) return;
    here = scrollY;
    last = performance.now();
    requestAnimationFrame(step);
  };
  addEventListener('wheel', (event) => {
    if (calm.matches || event.ctrlKey || event.shiftKey) return;
    const sideways = Math.abs(event.deltaX) > Math.abs(event.deltaY);
    // Sideways on a touchpad also moves a ride along, but not the rest of the page
    const riding = rides.find(({ ride, way }) => way && ride.getBoundingClientRect().top <= 1 && ride.getBoundingClientRect().bottom >= innerHeight - 1);
    if (sideways && !riding) return;
    event.preventDefault();
    const by = sideways ? event.deltaX * (riding.back ? -1 : 1) : event.deltaY;
    glide((goal ?? scrollY) + by * [1, 36, innerHeight][event.deltaMode], 130);
  }, { passive: false });
  addEventListener('keydown', stop);
  addEventListener('pointerdown', stop);

  // Where the page has to be to see something, also when it is inside a ride
  const placeOf = (element) => {
    const item = rides.find(({ ride, way }) => way && ride !== element && ride.contains(element));
    if (!item) return element.getBoundingClientRect().top + scrollY;
    const box = element.getBoundingClientRect();
    const left = box.left - item.track.getBoundingClientRect().left - Math.max(0, (innerWidth - box.width) / 2);
    const along = Math.min(Math.max(left, 0), item.way);
    return item.ride.getBoundingClientRect().top + scrollY + (item.back ? item.way - along : along);
  };
  const show = (element) => {
    if (calm.matches) scrollTo(0, placeOf(element)); else glide(placeOf(element), 260);
  };
  document.addEventListener('click', (event) => {
    const link = event.target.closest('a[href^="#"]');
    const target = link && document.getElementById(link.hash.slice(1));
    if (!target || event.ctrlKey || event.metaKey || event.shiftKey) return;
    event.preventDefault();
    history.replaceState(null, '', link.hash);
    show(target);
    target.tabIndex = -1;
    target.focus({ preventScroll: true });
  });
  // Someone who walks through the links with Tab sees the part where they are
  document.addEventListener('focusin', ({ target }) => {
    if (!target.matches(':focus-visible') || target.tabIndex < 0 || !target.closest('.ride.on')) return;
    const box = target.getBoundingClientRect();
    if (box.left < 0 || box.right > innerWidth) show(target.closest('.track > *'));
  });
  if (location.hash.length > 1) addEventListener('load', () => {
    const target = document.getElementById(location.hash.slice(1));
    if (target) scrollTo(0, placeOf(target));
  });

  // ---- Versions ----

  // The number stands behind the land where there is a picture without sky, at `base` of its height
  const versions = [
    { version: '26.4.1', name: 'Deep Freeze', scene: 'Ice spikes above a frozen sea', ink: '#2f2852', base: 0.36 },
    { version: '26.3', name: 'Wilderness Bound', scene: 'An orange autumn forest by the sea', ink: '#4b161b', base: 0.52, front: true },
    { version: '26.2', name: 'Chaos Cubed', scene: 'A glowing yellow sulfur cave', ink: '#ffd36b', base: 0.42 },
    { version: '26.1.2', name: 'Tiny Takeover', scene: 'Cherry trees on green hills', ink: '#43203f', base: 0.46, front: true },
    { version: '1.21.11', name: 'Mounts of Mayhem', scene: 'A river through the jungle', ink: '#f3f7e6', base: 0.4 },
    { version: '1.21.1', name: 'Tricky Trials', scene: 'A trial chamber of copper and stone', ink: '#ffc79b', base: 0.42 },
    { version: '1.8.9', name: 'Bountiful Update', scene: 'A village between green hills', ink: '#12301c', base: 0.31, front: true },
  ];
  const layer = (name, alt) => {
    const picture = new Image();
    picture.sizes = 'max(100vw, 178vh)';
    picture.srcset = `img/${name}-960.webp 960w, img/${name}-1920.webp 1920w`;
    picture.src = `img/${name}-1920.webp`;
    picture.alt = alt;
    picture.className = 'new';
    return picture;
  };
  let wanted = '26.3';
  const place = (world) => {
    $('.worlds').style.setProperty('--base', world.base);
    $('.worlds').style.setProperty('--ink', world.ink);
  };
  for (const world of versions) {
    const { version } = world;
    const button = document.createElement('button');
    const round = new Image(50, 50);
    round.loading = 'lazy';
    round.src = `img/${version}-round.webp`;
    round.alt = '';
    button.setAttribute('aria-pressed', version === wanted);
    button.append(round, version);
    if (version === wanted) place(world);
    button.addEventListener('click', async () => {
      if (wanted === version) return;
      wanted = version;
      for (const other of button.parentNode.children) other.setAttribute('aria-pressed', other === button);
      const back = layer(version, `${world.scene}, in Minecraft with shaders`);
      const front = world.front ? layer(`${version}-front`, '') : null;
      try { await Promise.all([back.decode(), front?.decode()]); } catch { return; }
      if (wanted !== version) return; // another one was picked while this one was loading
      const old = [...$('#view').children];
      $('#view').append(back);
      $('#front').replaceChildren(...(front ? [front] : []));
      const number = $('#number');
      number.textContent = version;
      number.classList.remove('new');
      number.offsetWidth; // starts the fade again
      number.classList.add('new');
      place(world);
      $('#name').textContent = world.name;
      setTimeout(() => old.forEach((image) => image.remove()), 600);
    });
    $('#picks').append(button);
  }

  // ---- On your screen ----

  const game = $('#game');
  for (const input of all('.controls input')) {
    const show = () => $(`[data-part=${input.dataset.for}]`).classList.toggle('off', !input.checked);
    input.addEventListener('change', show);
    show();
  }
  const colors = { White: '#f4f2ec', Yellow: '#f8cf6a', Blue: '#8dd4ff', Green: '#98e28a', Red: '#ff9385', Purple: '#d2adff' };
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

  // ---- Download ----

  // The installer comes from this website itself, see src/worker.js
  const findRelease = async () => {
    const answer = await fetch('release');
    if (!answer.ok) return;
    const release = await answer.json();
    if (!release) {
      $('#get-text').textContent = 'The first version comes out very soon. Until then you can follow Arete on GitHub.';
      $('#get').textContent = 'Follow on GitHub';
      $('#get').href = 'https://github.com/rhenoboy/Arete-Client-minecraft-';
      return;
    }
    $('#get-text').textContent = `Arete Client ${release.version} for Windows, ${Math.round(release.size / 1e6)} MB. Free.`;
    $('#get').addEventListener('click', () => {
      $('#get-text').textContent = 'Open Arete Client Setup in your downloads. Windows may show a warning, because the installer has no paid signature yet.';
      $('#get').textContent = 'Download again';
    });
  };
  findRelease().catch(() => {}); // no answer: the page stays as it is
}
