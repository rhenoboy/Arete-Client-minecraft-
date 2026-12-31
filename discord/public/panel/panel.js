// The panel of the team on a phone. It only shows things: the bot decides what someone may do, at every button.
const $ = (id) => document.getElementById(id);
let state;
let chosen;
let place = 0;
let busy = false;

function make(tag, { on, ...given } = {}, ...inside) {
  const one = Object.assign(document.createElement(tag), tag === 'button' ? { type: 'button' } : {}, given);
  if (on) one.addEventListener('click', on);
  one.append(...inside);
  return one;
}

function face(to, { id, name }) {
  to.className = `face c${Number((BigInt(id) >> 22n) % 5n)}`;
  to.textContent = [...name][0]?.toUpperCase() ?? '';
  to.ariaHidden = 'true';
  return to;
}
const faceOf = (one) => face(make('span'), one);

const WORDS = {
  start: 'For the team of the Arete server.',
  again: 'Signing in did not work. Try it once more.',
  no: 'You did not sign in, so nothing changed.',
  team: 'This panel is only for people with the Team role in the Arete server.',
  busy: 'Too many people try this now. Wait ten minutes.',
  later: 'The bot does not answer now. Check your internet, or try again in a few minutes.',
};
function door(words, signIn = true) {
  $('panel').hidden = true;
  $('door').hidden = false;
  $('door-words').textContent = words;
  $('door-in').hidden = !signIn;
  $('door-again').hidden = signIn;
}

let noteTimer;
function tell(words, bad) {
  $('note').textContent = words;
  $('note').className = bad ? 'note bad' : 'note';
  $('note').hidden = false;
  clearTimeout(noteTimer);
  noteTimer = setTimeout(() => { $('note').hidden = true; }, bad ? 15_000 : 6000);
}
$('note').addEventListener('click', () => { $('note').hidden = true; });

/** Asks the bot something. Gives null when there is nothing to go on with, and then it already said why. */
async function ask(what, more = {}) {
  let answer;
  let status;
  try {
    const response = await fetch('/panel/do', { method: 'POST', headers: { 'content-type': 'application/json' }, body: JSON.stringify({ ...more, do: what }) });
    status = response.status;
    answer = await response.json();
  } catch {
    status = 0;
    answer = { error: WORDS.later };
  }
  if (status === 401 || answer.team === false) {
    const before = state;
    state = undefined;
    door(status !== 401 ? WORDS.team : before ? 'You were signed out. Sign in again.' : WORDS.start);
    return null;
  }
  if (answer.error) {
    if (state) tell(answer.error, true);
    else door(answer.error, false);
    return null;
  }
  if (answer.note) tell(answer.note, answer.bad);
  return answer;
}

/** One change at a time, so nothing happens twice. */
async function change(what, more) {
  if (busy) return null;
  busy = true;
  const stopped = [...document.querySelectorAll('section button:not(:disabled)')];
  for (const button of stopped) button.disabled = true;
  const answer = await ask(what, more);
  for (const button of stopped) button.disabled = false;
  busy = false;
  return answer;
}

/** A button for something that can't be taken back: it asks once more in the same place. */
function sure(to, { label, kind, yes, may = () => true, run }) {
  const first = () => {
    const button = make('button', { className: kind, on: () => {
      if (!may()) return;
      const no = make('button', { on: () => first().focus() }, 'No');
      // After it, something else can be here already
      const go = make('button', { className: kind, on: async () => { await run(); if (go.isConnected) first(); } }, yes());
      to.replaceChildren(go, no);
      no.focus();
    } }, label);
    to.replaceChildren(button);
    return button;
  };
  first();
}

/** For a button that is only there when it is about something else than before, so "are you sure" stays while the numbers change. */
const drawn = {};
function onChange(name, value, draw) {
  if (drawn[name] === value) return;
  drawn[name] = value;
  draw();
}

function show(look) {
  if (!look) return;
  state = look;
  $('door').hidden = true;
  $('panel').hidden = false;
  $('counts').textContent = `${look.online} online, ${look.members} members`;
  $('my-name').textContent = look.me.name;
  face($('my-picture'), look.me);
  $('waiting').textContent = look.tickets.length;
  $('waiting').hidden = !look.tickets.length;
  $('alarm').hidden = !look.locked && !look.paused;

  $('ticket-list').replaceChildren(...(look.tickets.length ? look.tickets.map((one) => make('div', { className: 'ticket' },
    make('div', {}, make('b', {}, one.name), make('p', { className: 'dim' }, one.note)),
    make('a', { className: 'button', href: `https://discord.com/channels/${look.server}/${one.id}`, target: '_blank', rel: 'noreferrer' }, 'Open'))) : [make('p', { className: 'dim' }, 'Nobody is waiting for help.')]));

  $('lock-words').textContent = look.locked ? 'Locked. Only the team can write now.' : 'Only the team can write until you open it again. Nothing is deleted.';
  onChange('lock', look.locked, () => {
    if (look.locked) $('lock').replaceChildren(make('button', { className: 'gold', on: async () => show(await change('lock', { on: false })) }, 'Open the server'));
    else sure($('lock'), { label: 'Lock the server', kind: 'red', yes: () => 'Yes, lock it', run: async () => show(await change('lock', { on: true })) });
  });
  $('pause-words').textContent = look.paused ? 'Paused. Nobody new can join now.' : 'Nobody new can join for one hour.';
  onChange('pause', look.paused, () => $('pause').replaceChildren(make('button', { className: look.paused ? 'gold' : 'red', on: async () => show(await change('pause', { on: !look.paused })) }, look.paused ? 'Let people join' : 'Pause for 1 hour')));

  onChange('places', look.places.join(), places);
}

function places() {
  if (!state.places[place]) place = 0;
  $('places').replaceChildren(...state.places.map((name, i) => {
    const button = make('button', { className: i === place ? 'gold' : '', on: () => { place = i; places(); } }, name);
    button.ariaPressed = i === place;
    return button;
  }));
  newsEnd();
}

function newsEnd() {
  sure($('news-end'), {
    label: 'Post it', kind: 'gold',
    yes: () => `Yes, post ${$('news-ping').checked ? 'and ping' : 'it for'} ${state.places[place]}`,
    may: () => $('news-form').reportValidity(),
    run: async () => {
      const answer = await change('news', { place, title: $('news-title').value, text: $('news-text').value, link: $('news-link').value, ping: $('news-ping').checked });
      if (answer && !answer.bad) $('news-form').reset();
    },
  });
}

function showPerson(one) {
  chosen = one?.id;
  $('members').classList.toggle('chosen', Boolean(one));
  for (const button of $('people').children) button.toggleAttribute('aria-current', button.dataset.id === chosen);
  if (!one) return $('person').replaceChildren(make('p', { className: 'dim' }, 'Choose someone from the list.'));
  const act = async (what, more) => {
    const answer = await change(what, { id: one.id, ...more });
    if (answer?.gone) {
      close();
      await find();
    } else if (answer?.person && chosen === one.id) {
      showPerson(answer.person);
      const old = [...$('people').children].find((button) => button.dataset.id === one.id);
      old?.replaceWith(line(answer.person));
    }
  };
  const parts = [make('button', { className: 'plain back', on: close }, 'Back to the list'),
    make('div', { className: 'who' }, faceOf(one), make('div', {}, make('h1', {}, one.name), make('p', { className: 'dim' }, `@${one.user} · ${one.note}`)))];
  if (one.roles.length) {
    parts.push(make('h2', {}, 'Roles'), make('div', { className: 'roles' }, ...one.roles.map((role) => {
      const button = make('button', { className: role.has ? 'gold' : '', on: () => act('role', { role: role.id, on: !role.has }) }, role.name);
      button.ariaPressed = role.has;
      return button;
    })));
  }
  if (one.mute || one.quiet) {
    const times = one.mute ? [[600, '10 minutes'], [3600, '1 hour'], [86400, '1 day']] : [];
    parts.push(make('h2', {}, 'Mute'), make('div', { className: 'row' }, ...times.map(([seconds, name]) => make('button', { on: () => act('mute', { seconds }) }, name)),
      ...(one.quiet ? [make('button', { className: 'gold', on: () => act('mute', { seconds: 0 }) }, 'Let them talk again')] : [])));
  }
  if (one.ban) {
    const end = make('div', { className: 'row' });
    sure(end, { label: `Ban ${one.name}`, kind: 'red', yes: () => `Yes, ban ${one.name}`, run: () => act('ban') });
    parts.push(make('div', { className: 'end' }, make('b', {}, 'Ban from the server'), make('p', { className: 'dim' }, 'Only you see this button. Undoing it goes in Discord.'), end));
  }
  if (!one.roles.length && !one.mute && !one.quiet && !one.ban) parts.push(make('h2', {}, 'You can\'t change anything for this member.'));
  return $('person').replaceChildren(...parts);
}

// The back button of a phone goes from a member to the list, and not out of the panel
function close() {
  if (history.state?.member) history.back();
  else showPerson(null);
}
addEventListener('popstate', () => { if (state) showPerson(null); });

function line(one) {
  const button = make('button', { on: async () => {
    chosen = one.id;
    const more = await ask('person', { id: one.id });
    if (!more || chosen !== one.id) return;
    if (!history.state?.member) history.pushState({ member: true }, '');
    showPerson(more.person);
    $('person').scrollTop = 0;
  } }, faceOf(one), make('span', {}, make('b', {}, one.name), make('span', { className: 'dim' }, one.note)));
  button.dataset.id = one.id;
  button.toggleAttribute('aria-current', one.id === chosen);
  return button;
}

let asked = 0;
async function find() {
  const mine = ++asked;
  const name = $('find').value.trim();
  const answer = await ask('find', { name });
  // Someone typed on, so a newer answer comes
  if (!answer || mine !== asked) return;
  $('people').replaceChildren(...(answer.people.length ? answer.people.map(line) : [make('p', { className: 'dim' }, 'Nobody has that name.')]));
}

function open(page) {
  $('note').hidden = true;
  if (page === 'members' && !$('members').hidden && chosen) close();
  for (const button of document.querySelectorAll('[data-page]')) {
    button.toggleAttribute('aria-current', button.dataset.page === page);
    $(button.dataset.page).hidden = button.dataset.page !== page;
  }
}
for (const button of document.querySelectorAll('[data-page]')) button.addEventListener('click', () => open(button.dataset.page));

let typing;
$('find').addEventListener('input', () => {
  clearTimeout(typing);
  typing = setTimeout(find, 400);
});
$('news-form').addEventListener('submit', (event) => event.preventDefault());
// What was asked is not what gets posted any more
$('news-form').addEventListener('input', newsEnd);
$('leave').addEventListener('click', async () => {
  if (await ask('leave')) location.replace('/panel/');
});
$('door-again').addEventListener('click', () => location.reload());

// Only while someone can see it, so it costs nothing in the background
let last = Date.now();
async function refresh() {
  if (document.hidden || busy || !state || Date.now() - last < 55_000) return;
  last = Date.now();
  const answer = await ask('look');
  if (!busy) show(answer);
}
setInterval(refresh, 60_000);
document.addEventListener('visibilitychange', refresh);

const why = new URLSearchParams(location.search).get('why');
history.replaceState(null, '', '/panel/');
if (Object.hasOwn(WORDS, why ?? '')) door(WORDS[why]);
else {
  const look = await ask('look');
  if (look) {
    show(look);
    showPerson(null);
    open('members');
    $('people').replaceChildren(make('p', { className: 'dim' }, 'One moment...'));
    find();
  }
}
