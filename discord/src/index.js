import { existsSync, readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { createBot } from './bot.js';
import { askToken, loadState, loadToken, saveState, saveToken } from './store.js';

const asset = (name) => {
  // Next to the code in the repository, next to bot.mjs in the bundle
  for (const place of ['../assets/', './assets/']) {
    const path = fileURLToPath(new URL(place + name, import.meta.url));
    if (existsSync(path)) return readFileSync(path);
  }
  return null;
};
const assets = { startBanner: asset('start-here.gif'), serverBanner: asset('server-banner.jpg') };
const state = loadState();

async function start(token, welcomes) {
  const client = createBot({ state, save: saveState, assets, welcomes });
  const closed = new Promise((resolve, reject) => {
    client.once('shardDisconnect', (event) => reject(Object.assign(new Error('closed'), { closeCode: event.code })));
  });
  closed.catch(() => {});
  client.once('areteReady', () => {
    console.log(`\n${client.user.username} staat aan. Laat dit venster open zolang de bot moet werken.`);
    if (client.guilds.cache.size === 0) console.log(`\nZet de bot in je server met deze link:\n${client.inviteLink()}`);
    else console.log(`In: ${client.guilds.cache.map((g) => g.name).join(', ')}. Typ daar /setup om de server te bouwen.`);
    const check = () => client.checkReleases().catch((error) => console.log(`GitHub nakijken lukte niet: ${error.message}`));
    check();
    setInterval(check, 10 * 60_000);
  });
  client.on('guildCreate', (guild) => console.log(`\nToegevoegd aan ${guild.name}. Typ daar nu /setup.`));
  try {
    await client.login(token);
    return closed;
  } catch (error) {
    await client.destroy();
    throw error;
  }
}

let token = loadToken();
const fresh = !token;
if (fresh) token = await askToken();
if (!token) {
  console.log('Geen token gekregen, dus de bot start niet.');
  process.exit(1);
}

const wrongToken = (error) => error.code === 'TokenInvalid' || error.status === 401 || error.closeCode === 4004;
const noMembers = (error) => error.closeCode === 4014 || /disallowed intents/i.test(error.message);
const run = async (welcomes) => {
  const running = start(token, welcomes);
  if (fresh) saveToken(token);
  await running;
};

try {
  try {
    await run(true);
  } catch (error) {
    if (!noMembers(error)) throw error;
    console.log('Let op: "Server Members Intent" staat uit bij Bot op de Discord-site. De bot werkt, maar Discord zelf doet dan de welkomstberichten.');
    await run(false);
  }
} catch (error) {
  if (wrongToken(error)) {
    saveToken('');
    console.log('Dit token klopt niet. Start opnieuw en plak een nieuw token.');
  } else {
    console.log(`De bot is gestopt: ${error.message}`);
  }
  process.exit(1);
}
