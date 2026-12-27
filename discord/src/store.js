// The token and the bot's memory live in the user's own data folder, never next to the code.
import { mkdirSync, readFileSync, renameSync, writeFileSync } from 'node:fs';
import { homedir } from 'node:os';
import { join } from 'node:path';
import { createInterface } from 'node:readline';
import { Writable } from 'node:stream';

export const DATA_DIR = process.env.ARETE_BOT_DATA
  ?? join(process.env.APPDATA ?? join(homedir(), '.config'), 'Arete', 'DiscordBot');

const read = (name) => {
  try {
    return readFileSync(join(DATA_DIR, name), 'utf8');
  } catch (error) {
    if (error.code === 'ENOENT') return null;
    throw error;
  }
};

const write = (name, text) => {
  mkdirSync(DATA_DIR, { recursive: true });
  const path = join(DATA_DIR, name);
  writeFileSync(`${path}.new`, text, { mode: 0o600 });
  renameSync(`${path}.new`, path);
};

export const loadState = () => JSON.parse(read('state.json') ?? '{"guilds":{}}');
export const saveState = (state) => write('state.json', JSON.stringify(state, null, 2));

export const loadToken = () => process.env.DISCORD_TOKEN?.trim() || read('token.txt')?.trim() || null;
export const saveToken = (token) => write('token.txt', token);

export function askToken() {
  const hidden = new Writable({ write: (chunk, encoding, done) => done() });
  const input = createInterface({ input: process.stdin, output: hidden, terminal: Boolean(process.stdin.isTTY) });
  process.stdout.write('Plak hier je bot-token en druk op Enter (je ziet niets verschijnen, dat klopt): ');
  return new Promise((resolve) => {
    input.once('close', () => resolve(''));
    input.question('', (answer) => {
      resolve(answer.trim());
      input.close();
      process.stdout.write('\n');
    });
  });
}
