// Early access: whoever gets the role hears it in a DM and can download the newest version, only with a link of their own.
// The files are in the live connection's database (builds.js), so they are never on GitHub.
import {
  APPS, COLORS, EARLY, EARLY_ALL, GOLD, GREY, button, link, message, row, text,
} from './layout.js';
import { shareFile } from './shared.js';
import { fetchReleases, releaseMessage } from './releases.js';
import { findChannels, sameName } from './setup.js';
import { ownerOf } from './discord.js';

export const PART = 1_500_000; // bytes. One row of the database holds 2 MB at most
export const MOST = 100_000_000;
const megabytes = (size) => `${Math.round(size / 1_048_576)} MB`;
const about = (build) => `**Arete Client ${build.name}**\nWindows, ${megabytes(build.size)}`;
const WARNING = 'Windows can show a warning, because Arete is not signed yet.';

/** The DM for someone who just got the role. */
export const welcome = (guildId, build, bugs) => message(
  GOLD,
  text('### Welcome to early access\nYou can play Arete before everyone else. This download is only for you, so please don\'t share it.'),
  text(build ? about(build) : 'The first version is on its way. This button gives it to you as soon as it is there.'),
  row(button(`early:${guildId}`, 'Download')),
  text(`-# This button always gives you the newest version. ${WARNING} Found something broken? Tell us in ${bugs ? `<#${bugs}>` : 'the server'}.`),
);

/** Sends that DM. Says so in the log when it can't. */
export async function welcomeEarly(discord, { guildId, userId, build }) {
  const found = findChannels(await discord.get(`/guilds/${guildId}/channels`));
  const sent = await discord.dm(userId, welcome(guildId, build, found.bugs?.id));
  if (!sent && found.log) {
    await discord.send(found.log.id, message(COLORS.gold, text(`**No early access message**\n<@${userId}> got the role, but their DMs are closed. They can use \`/early-access\` in the server.`)));
  }
  return sent;
}

/** Only people with the role, and the owner. Looked up each time, so it stops when the role is taken away. */
export async function mayDownload(discord, { guildId, userId, app }) {
  const guild = await discord.get(`/guilds/${guildId}`);
  if (guild.owner_id !== ownerOf(app)) return false;
  if (userId === guild.owner_id) return true;
  const allowed = guild.roles.filter((r) => [EARLY, EARLY_ALL].some((name) => sameName(r.name, name))).map((r) => r.id);
  const member = await discord.get(`/guilds/${guildId}/members/${userId}`).catch((error) => {
    if (error.status === 404) return null;
    throw error;
  });
  return Boolean(member?.roles.some((id) => allowed.includes(id)));
}

/** The answer to the button and to /early-access. */
export async function earlyAnswer(discord, { inServer, ...more }) {
  const { found, body } = await newest(discord, more);
  // From the server it goes to their DMs, and only when those are closed they get it right there
  if (!found || !inServer || !await discord.dm(more.userId, body)) return body;
  return message(GOLD, text('**Look in your DMs**\nI sent you the newest version.'));
}

async function newest(discord, { env, guildId, userId, app, live, origin, out }) {
  const no = (words) => ({ body: message(COLORS.gold, text(words)) });
  if (!await mayDownload(discord, { guildId, userId, app })) return no(`**Only for early access**\nYou need the role ${EARLY} or ${EARLY_ALL} for this. Only the team gives it.`);
  const state = await live('/early', {});
  if (!state) return no('**That did not work**\nI can\'t reach the file now. Try again in a few minutes.');
  const { build } = state;
  // After the launch the public version can be the newest
  const [latest] = out ? await fetchReleases(env).catch(() => []) : [];
  if (latest && Date.parse(latest.published_at) > (build?.made ?? 0)) return { found: true, body: releaseMessage(latest) };
  if (!build) return no('**There is no early version yet**\nTry again later. This always gives you the newest one.');
  const { key } = await live('/early', { link: 'get', user: userId, guild: guildId });
  return { found: true, body: message(
    GOLD, text(about(build)), row(link('Download for Windows', `${origin}/early/${key}`), button(`early:${guildId}`, 'New link', null, GREY)),
    text(`-# This link is only for you and works for 1 hour. ${WARNING}`),
  ) };
}

/** What the admin panel shows. */
export const earlyCard = (build, done) => message(
  GOLD,
  ...(done ? [text(done)] : []),
  text(`### Early access\n${build ? `${about(build)}\nPut here <t:${Math.floor(build.made / 1000)}:R>` : 'There is no version yet.'}`),
  row(button('admin:early-new', 'New version'), button('admin:early-try', 'Send me the DM', null, GREY)),
  text('-# Whoever gets the role gets this DM. Its button always gives the newest version.'),
);
export const earlyForm = {
  type: 9,
  data: {
    custom_id: 'admin:early-link', title: 'New early access version',
    components: [{ type: 18, label: 'Version', component: { type: 4, custom_id: 'version', style: 1, max_length: 40, required: true, placeholder: '0.1.0' } }],
  },
};
export const uploadCard = (version, url) => message(
  GOLD, text(`**Arete Client ${version}**\nOpen the page and choose the file on your computer. When it is done, everyone with the role gets this version.`),
  row(link('Choose the file', url)), text('-# Only for you. The page works for 1 hour.'),
);

const HEADERS = {
  'cache-control': 'no-store', 'referrer-policy': 'no-referrer', 'x-robots-tag': 'noindex', 'x-content-type-options': 'nosniff',
};
const page = (body, status = 200) => new Response(`<!doctype html><html lang="en"><meta charset="utf-8"><meta name="viewport" content="width=device-width"><title>Arete early access</title>
<style>body{font:18px/1.6 system-ui,sans-serif;max-width:32rem;margin:15vh auto;padding:0 1.5rem;background:#121214;color:#f4f1ea}
label{display:inline-block;margin-top:1rem;padding:.7rem 1.4rem;border-radius:99px;background:#f4b942;color:#121214;font-weight:600;cursor:pointer}
label:focus-within{outline:3px solid #f4f1ea;outline-offset:3px}input{position:absolute;opacity:0;width:1px;height:1px}
progress{display:block;width:100%;height:.8rem;margin-top:1.5rem;accent-color:#f4b942}[hidden]{display:none}</style>
${body}</html>`, {
  status, headers: { ...HEADERS, 'content-type': 'text/html; charset=utf-8', 'content-security-policy': 'default-src \'none\'; style-src \'unsafe-inline\'; script-src \'unsafe-inline\'; connect-src \'self\'; frame-ancestors \'none\'' },
});

const uploader = page.bind(null, `<h1>New early access version</h1><p id="say" role="status">Choose the installer (.exe) or the .zip.</p>
<label id="pick">Choose the file<input type="file" id="file" accept=".exe,.zip"></label><progress id="bar" max="1" value="0" hidden></progress>
<script>
const [say, pick, file, bar] = ['say', 'pick', 'file', 'bar'].map((id) => document.getElementById(id));
file.onchange = async () => {
  const [one] = file.files;
  if (!one) return;
  if (one.size > ${MOST}) { say.textContent = 'This file is too big. 95 MB is the most.'; return; }
  pick.hidden = true; bar.hidden = false; say.textContent = 'One moment. Keep this page open.';
  try {
    const parts = Math.ceil(one.size / ${PART});
    for (let n = 0; n < parts; n++) {
      for (let again = 0; ; again++) {
        const answer = await fetch(location.pathname + '/' + n, { method: 'PUT', body: one.slice(n * ${PART}, (n + 1) * ${PART}) }).catch(() => null);
        if (answer && answer.ok) break;
        if (again === 3 || (answer && answer.status < 500)) throw new Error(answer ? await answer.text() : 'The connection was lost.');
        await new Promise((next) => setTimeout(next, 1000));
      }
      bar.value = (n + 1) / parts;
    }
    const answer = await fetch(location.pathname, { method: 'POST', body: JSON.stringify({ size: one.size, parts }) });
    if (!answer.ok) throw new Error(await answer.text());
    say.textContent = 'Done. Everyone with the role gets this version now. You can close this page.';
  } catch (error) {
    say.textContent = error.message + ' Choose the file again.';
    file.value = ''; pick.hidden = false; bar.hidden = true; bar.value = 0;
  }
};
</script>`);

const GONE = () => page('<h1>This link does not work any more</h1><p>Press <b>Download</b> again in the message of the Arete bot, or in the channel of the app.</p>', 404);

/** Everything under /early/. `ask` gives the whole answer of the live connection, or null. */
export async function earlyPage(request, { discord, app, ask, logId }) {
  const [, , key, part] = new URL(request.url).pathname.split('/');
  if (!/^[0-9a-f]{64}$/.test(key ?? '')) return GONE();
  const found = await ask('/early', { check: key });
  if (!found) return page('<h1>That did not work</h1><p>Try again in a few minutes.</p>', 503);
  const { kind, user, guild } = await found.json();
  const plain = (words, status) => new Response(words, { status, headers: HEADERS });
  const pass = async (answer) => (answer ? plain(await answer.text(), answer.status) : plain('The bot could not be reached.', 503));

  if (kind === 'put') {
    if (request.method === 'GET' && !part) return uploader();
    if (request.method === 'PUT' && /^\d{1,2}$/.test(part ?? '')) {
      if (!(Number(request.headers.get('content-length')) <= PART)) return plain('This part is too big.', 413);
      return pass(await ask(`/early/part?key=${key}&n=${part}`, request.body));
    }
    if (request.method === 'POST' && !part) {
      const { size, parts } = await request.json().catch(() => ({}));
      const answer = await ask('/early/done', { key, size, parts });
      if (answer?.ok) {
        const { build } = await answer.json();
        const log = await logId(guild);
        if (log) await discord.send(log, message(COLORS.gold, text(`<@${user}> put a new early access version here: **${build.name}**, ${megabytes(build.size)}`))).catch((error) => console.error(`Log: ${error.message}`));
        return plain('Done', 200);
      }
      return pass(answer);
    }
    return GONE();
  }
  // A test version of one of the new apps, that everyone in the server may have
  if (APPS.some((one) => one.key === kind)) {
    return (['GET', 'HEAD'].includes(request.method) && [undefined, 'source'].includes(part) && await shareFile(request, { kind, part, ask, headers: HEADERS })) || GONE();
  }
  if (kind !== 'get' || part || !['GET', 'HEAD'].includes(request.method) || !await mayDownload(discord, { guildId: guild, userId: user, app })) return GONE();
  const file = await ask('/early/file', {});
  if (!file?.ok) return GONE();
  const headers = {
    ...HEADERS, 'content-type': 'application/octet-stream', 'content-length': file.headers.get('content-length'),
    'content-disposition': file.headers.get('content-disposition'),
  };
  if (request.method === 'HEAD') await file.body?.cancel();
  return new Response(request.method === 'HEAD' ? null : file.body, { headers });
}

/** The button in the DM about the trap. The team hears it, and the button is gone. */
export async function askForMercy(discord, { guildId, userId, app }) {
  const [guild, channels, member] = await Promise.all([
    discord.get(`/guilds/${guildId}`), discord.get(`/guilds/${guildId}/channels`), discord.get(`/guilds/${guildId}/members/${userId}`).catch(() => null),
  ]);
  const { log } = findChannels(channels);
  if (guild.owner_id !== ownerOf(app) || !log || !(Date.parse(member?.communication_disabled_until ?? 0) > Date.now())) return 'You can talk in the server again, or you are not in it any more.';
  const team = guild.roles.find((r) => sameName(r.name, 'Team'));
  await discord.send(log.id, message(
    COLORS.red, text(`**It was a mistake, says <@${userId}>**\nThey were caught in the trap.${team ? `\n<@&${team.id}>` : ''}`),
    row(button(`admin:free:${userId}`, 'Let them talk')),
  ), team ? { roles: [team.id] } : {});
  return '**The team knows**\nSomeone looks at it. You don\'t have to do anything.';
}
