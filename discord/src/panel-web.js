// The panel as a page for on a phone (public/panel). It asks the same as the app Arete Panel, and src/panel.js decides
// everything. The difference is the key: a cookie that no script can read, only over https and only for this address.
import { APP, panel } from './panel.js';

const KEY = '__Host-arete-panel';
const TRY = '__Host-arete-try';
const MONTH = 30 * 86_400;
const cookie = (name, value, seconds, site) => `${name}=${value}; Path=/; Max-Age=${seconds}; Secure; HttpOnly; SameSite=${site}`;
const cookieOf = (request, name) => (request.headers.get('cookie') ?? '').split(/;\s*/).find((one) => one.startsWith(`${name}=`))?.slice(name.length + 1) ?? '';
const hex = (amount) => [...crypto.getRandomValues(new Uint8Array(amount))].map((b) => b.toString(16).padStart(2, '0')).join('');
const go = (to, cookies) => {
  const headers = new Headers({ location: to, 'cache-control': 'no-store', 'referrer-policy': 'no-referrer' });
  for (const one of cookies) headers.append('set-cookie', one);
  return new Response(null, { status: 302, headers });
};
const originOf = (request) => new URL(request.url).origin;
const backTo = (request) => `${originOf(request)}/panel/back`;
const ask = (request, body, env) => panel(new Request(request.url, { method: 'POST', body: JSON.stringify(body) }), env);

/** Sends someone to Discord's own page, where they say yes or no. */
export async function signIn(request) {
  const [state, secret] = [hex(16), hex(32)];
  const proof = btoa(String.fromCharCode(...new Uint8Array(await crypto.subtle.digest('SHA-256', new TextEncoder().encode(secret)))))
    .replaceAll('+', '-').replaceAll('/', '_').replaceAll('=', '');
  const question = new URLSearchParams({
    response_type: 'code', client_id: APP, scope: 'identify', redirect_uri: backTo(request), state, code_challenge: proof, code_challenge_method: 'S256',
  });
  return go(`https://discord.com/oauth2/authorize?${question}`, [cookie(TRY, `${state}.${secret}`, 600, 'Lax')]);
}

/** Discord sends them back here. The access is used once, to ask who they are, and then given back. */
export async function comeBack(request, env) {
  const { discord } = env;
  const { searchParams } = new URL(request.url);
  const [state, secret] = cookieOf(request, TRY).split('.');
  const end = (why, more = []) => go(`/panel/${why ? `?why=${why}` : ''}`, [cookie(TRY, '', 0, 'Lax'), ...more]);
  // Without the same state someone else could have made this link
  if (!state || !secret || searchParams.get('state') !== state) return end('again');
  const code = searchParams.get('code') ?? '';
  if (!/^[\w-]{5,200}$/.test(code)) return end('no');

  const post = (path, form) => {
    discord.spend();
    return fetch(`${discord.base}${path}`, { method: 'POST', body: new URLSearchParams({ client_id: APP, ...form }) });
  };
  const given = await post('/oauth2/token', { grant_type: 'authorization_code', code, redirect_uri: backTo(request), code_verifier: secret });
  if (!given.ok) {
    console.error(`Panel, signing in: ${given.status} ${(await given.text()).slice(0, 200)}`);
    return end('again');
  }
  const { access_token: token } = await given.json();
  const answer = await ask(request, { do: 'enter', token }, env);
  await post('/oauth2/token/revoke', { token, token_type_hint: 'access_token' }).catch((error) => console.error(`Panel, giving access back: ${error.message}`));
  const { key, team } = await answer.json();
  if (key) return end('', [cookie(KEY, key, MONTH, 'Strict')]);
  return end(team === false ? 'team' : answer.status === 429 ? 'busy' : answer.status === 401 ? 'again' : 'later');
}

/** Everything the page asks. */
export async function fromPage(request, env) {
  const say = (error, status) => Response.json({ error }, { status, headers: { 'cache-control': 'no-store' } });
  // Another site can't press buttons here
  if (request.headers.get('origin') !== originOf(request)) return say('Not from this page.', 403);
  const body = await request.json().catch(() => null);
  if (!body || typeof body !== 'object' || body.do === 'enter') return say('That is not a question I know.', 400);
  const answer = await ask(request, { ...body, key: cookieOf(request, KEY) }, env);
  if (body.do === 'leave' && answer.ok) answer.headers.append('set-cookie', cookie(KEY, '', 0, 'Strict'));
  return answer;
}
