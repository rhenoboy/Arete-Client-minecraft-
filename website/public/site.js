{
  const $ = (query) => document.querySelector(query);
  const all = (query) => [...document.querySelectorAll(query)];

  // ---- Rides: scrolling down moves these parts sideways ----

  const asked = matchMedia('(prefers-reduced-motion: reduce)');
  const small = matchMedia('(max-width: 760px)');
  let chosen = false; // someone whose computer asks for less motion can still turn it on
  try { chosen = localStorage.getItem('motion') === 'on'; } catch {}
  const calm = () => asked.matches && !chosen;

  const rides = all('.ride').map((ride) => ({ ride, pin: ride.querySelector('.pin'), track: ride.querySelector('.track'), back: ride.classList.contains('back'), before: ride.previousElementSibling, after: ride.nextElementSibling, way: 0, top: 0 }));
  for (const part of all('.screen, .worlds')) part.glide = part.querySelector('.glide');
  const words = all('.ride .scene').map((scene) => ({ scene, word: scene.querySelector('.word'), left: 0 }));
  // A scene is mirrored at its sides, so that there is something to dissolve into the next one
  for (const image of all('.ride .land:not(.front) img')) {
    for (const side of ['before', 'after']) {
      if (side === 'before' && image.closest('.hill')) continue;
      const mirror = image.cloneNode();
      mirror.alt = '';
      mirror.className = `mirror ${side}`;
      image.parentNode.append(mirror);
    }
  }
  // The part after the first ride glides in from the right, so its mirror image is on the left
  const twin = (image) => {
    const mirror = image.cloneNode();
    mirror.alt = '';
    mirror.classList.add('mirror');
    image.after(mirror);
    return mirror;
  };
  twin($('.game > img'));
  twin($('#view img'));

  // Everything is measured beforehand, so moving never has to ask the browser where things are
  let wide = 1, bend = 0;
  const quarter = Math.PI / 2;
  const between = (least, value, most) => Math.min(Math.max(value, least), most);
  const push = (element, x, y) => {
    element.style.transform = x || y ? `translate3d(${x.toFixed(2)}px, ${y.toFixed(2)}px, 0)` : '';
  };
  // The page travels along a line: down, a quarter circle, sideways, a quarter circle, down.
  // `item.start` is where its first bend begins, or its sideways part when nothing comes before it
  const move = (y) => {
    for (const { ride, pin, track, back, way, start, straight, before, after } of rides) {
      if (!way) continue;
      const side = back ? 1 : -1;
      const first = before ? bend * quarter : 0;
      let along = y - start, gone = 0;
      if (before) {
        const turn = between(0, along / bend, quarter);
        gone = bend * (1 - Math.cos(turn));
        // Scrolling already moves everything up by itself, so this is only the difference
        push(ride, 0, bend * (1 - Math.sin(turn)) - between(0, bend - along, bend));
        push(before, 0, turn * bend - bend * Math.sin(turn));
        if (along > 0 && along < first) push(before.glide, side * gone, 0);
        else if (along >= first || before.moved === ride) push(before.glide, 0, 0);
        before.moved = along > 0 && along < first ? ride : null;
      }
      gone += between(0, along - first, straight);
      const turn = between(0, (along - first - straight) / bend, quarter);
      gone += bend * Math.sin(turn);
      push(pin, 0, -bend * (1 - Math.cos(turn)));
      push(after, 0, turn < quarter ? bend * Math.cos(turn) - bend * (quarter - turn) : 0);
      if (turn < quarter) push(after.glide, -side * bend * (1 - Math.sin(turn)), 0);
      else if (after.turning) push(after.glide, 0, 0);
      after.turning = turn < quarter;
      track.style.transform = `translate3d(${(back ? gone - way : -gone).toFixed(2)}px, 0, 0)`;
      if (back) continue;
      // The words are far away, so they pass more slowly than the land
      for (const { word, left } of words) {
        const place = left - gone;
        if (Math.abs(place) <= wide * 1.3) word.style.transform = `translate3d(${Math.round(place * -0.22)}px, 0, 0)`;
      }
    }
  };
  // The other way around: where to scroll to have `gone` pixels of a ride behind you
  const scrollFor = ({ way, start, straight, before }, gone) => {
    const first = before ? bend : 0;
    if (gone < first) return start + bend * Math.acos(1 - gone / bend);
    const rest = Math.min(gone - first - straight, bend);
    const from = start + first * quarter;
    return rest <= 0 ? from + gone - first : from + straight + bend * Math.asin(rest / bend);
  };
  const measure = () => {
    const on = !calm() && !small.matches;
    wide = document.documentElement.clientWidth;
    bend = Math.min(innerHeight * 0.7, wide * 0.34);
    for (const item of rides) {
      item.ride.classList.toggle('on', on);
      item.way = on ? item.track.offsetWidth - wide : 0;
      item.straight = item.way - bend * (item.before ? 2 : 1);
      // How far you scroll while it stands still. The first bend starts before that
      item.still = item.straight + bend * quarter + (item.before ? bend * (quarter - 1) : 0);
      item.ride.style.height = on ? `${item.still + innerHeight}px` : '';
      if (!on) for (const element of [item.ride, item.pin, item.track, item.before, item.before?.glide, item.after, item.after.glide]) if (element) element.style.transform = '';
    }
    for (const item of rides) {
      item.top = item.ride.offsetTop;
      item.start = item.top - (item.before ? bend : 0);
    }
    for (const item of words) {
      item.left = item.scene.offsetLeft;
      if (!on) item.word.style.transform = '';
    }
    move(scrollY);
  };
  new ResizeObserver(measure).observe(document.documentElement);
  for (const { track } of rides) new ResizeObserver(measure).observe(track);
  asked.addEventListener('change', measure);

  const motion = $('#motion');
  const label = () => {
    motion.hidden = !asked.matches || small.matches;
    motion.textContent = chosen ? 'Turn off motion' : 'Turn on motion';
  };
  motion.addEventListener('click', () => {
    chosen = !chosen;
    try { localStorage.setItem('motion', chosen ? 'on' : 'off'); } catch {}
    label();
    flow();
    measure();
  });
  // ---- Streaming in ----

  const pieces = all('.say, .paper dl > div, .paper .note, .over, .chip, .keys, .controls, .gallery h2, .gallery header p, figure, .picks, .questions h2, details');
  for (const piece of pieces) {
    piece.classList.add('stream');
    if (piece.matches('dl > div, details, .chip')) piece.style.setProperty('--turn', [...piece.parentNode.children].indexOf(piece));
  }
  for (const word of all('.ride .word, .end .word')) {
    word.setAttribute('aria-label', word.textContent);
    word.replaceChildren(...[...word.textContent].map((sign, turn) => {
      const letter = document.createElement('span');
      letter.className = 'letter';
      letter.setAttribute('aria-hidden', 'true');
      letter.textContent = sign;
      letter.style.setProperty('--turn', turn);
      return letter;
    }));
    pieces.push(word);
  }
  const arrive = new IntersectionObserver((entries) => {
    for (const { target, isIntersecting } of entries) {
      if (!isIntersecting) continue;
      target.classList.add('here');
      arrive.unobserve(target);
    }
  // A bit below the screen counts too: what stands at the bottom waits lower than its own place
  }, { rootMargin: '0px -3% 6% -3%' });
  for (const piece of pieces) arrive.observe(piece);
  const flow = () => document.documentElement.classList.toggle('flow', !calm());
  flow();
  asked.addEventListener('change', flow);

  for (const query of [asked, small]) query.addEventListener('change', label);
  label();

  // Big pictures are unpacked before they are needed, one by one. Doing that in the middle of a scroll makes it stutter
  addEventListener('load', async () => {
    if (small.matches) return;
    for (const image of all('.land img:not(.mirror), .game > img, .gallery img')) {
      image.loading = 'eager';
      await image.decode().catch(() => {});
    }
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
    const time = Math.min(Math.max(now - last, 0), 50) / 1000;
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
    const start = goal === null;
    goal = Math.min(Math.max(place, 0), document.documentElement.scrollHeight - innerHeight);
    pull = strength;
    if (!start) return;
    here = scrollY;
    speed = 0;
    last = performance.now();
    requestAnimationFrame(step);
  };
  addEventListener('wheel', (event) => {
    if (calm() || event.ctrlKey || event.shiftKey) return;
    const sideways = Math.abs(event.deltaX) > Math.abs(event.deltaY);
    // Sideways on a touchpad also moves a ride along, but not the rest of the page
    const riding = rides.find(({ way, top, still }) => way && scrollY >= top - 1 && scrollY <= top + still + 1);
    if (sideways && !riding) return;
    event.preventDefault();
    const by = (sideways ? event.deltaX * (riding.back ? -1 : 1) : event.deltaY) * [1, 36, innerHeight][event.deltaMode];
    // A touchpad sends many small steps that are soft already, so follow those closely
    glide((goal ?? scrollY) + by, Math.abs(by) < 40 ? 28 : 9);
  }, { passive: false });
  addEventListener('keydown', stop);
  addEventListener('pointerdown', stop);

  // Where the page has to be to see something, also when it is inside a ride
  const placeOf = (element) => {
    const item = rides.find(({ ride, way }) => way && ride !== element && ride.contains(element));
    if (!item) {
      const ride = rides.find((other) => other.ride === element);
      if (ride?.way) return ride.before ? ride.start + bend * quarter : ride.top;
      return element.offsetTop;
    }
    const box = element.getBoundingClientRect();
    const left = box.left - item.track.getBoundingClientRect().left - Math.max(0, (wide - box.width) / 2);
    const along = between(0, left, item.way);
    return scrollFor(item, item.back ? item.way - along : along);
  };
  const show = (element) => {
    if (calm()) scrollTo(0, placeOf(element)); else glide(placeOf(element), 6);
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
      twin(back);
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
  const launch = new Date(document.documentElement.dataset.soon);
  const open = () => {
    if (launch > Date.now()) return setTimeout(open, Math.min(launch - Date.now(), 1e9));
    delete document.documentElement.dataset.soon;
    findRelease().catch(() => {}); // no answer: the page stays as it is
  };
  $('#launch').textContent = launch.toLocaleString('en-GB', { weekday: 'long', day: 'numeric', month: 'long', hour: '2-digit', minute: '2-digit', timeZoneName: 'short' });
  open();
}
