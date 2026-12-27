import assert from 'node:assert/strict';
import { randomBytes } from 'node:crypto';
import { createServer } from 'node:http';
import { afterEach, test } from 'node:test';
import worker from '../src/worker.js';

let server;
afterEach(() => server?.close());

// GitHub, as far as the website needs it: the newest release sends you on twice before the file comes
async function github(file) {
  server = createServer((request, response) => {
    if (file && request.url.includes('/releases/latest/download/Arete-Client-Setup.exe')) {
      response.writeHead(302, { location: '/rhenoboy/Arete-Client-minecraft-/releases/download/v1.2.0/Arete-Client-Setup.exe' }).end();
    } else if (file && request.url.includes('/releases/download/v1.2.0/')) {
      response.writeHead(302, { location: '/storage/1' }).end();
    } else if (file && request.url === '/storage/1') {
      response.writeHead(200, { 'content-length': file.length }).end(request.method === 'HEAD' ? undefined : file);
    } else {
      response.writeHead(404).end('Not Found');
    }
  });
  await new Promise((done) => server.listen(0, '127.0.0.1', done));
  const env = { GITHUB: `http://127.0.0.1:${server.address().port}` };
  return (path, options) => worker.fetch(new Request(`https://arete.example${path}`, options), env);
}

test('the installer comes through whole, under its own name', async () => {
  const file = randomBytes(300_000);
  const answer = await (await github(file))('/download');
  assert.equal(answer.status, 200);
  assert.match(answer.headers.get('content-disposition'), /^attachment; filename="Arete Client Setup\.exe"$/);
  assert.equal(answer.headers.get('content-length'), String(file.length));
  assert.ok(file.equals(Buffer.from(await answer.arrayBuffer())));
});

test('the page hears the version and the size', async () => {
  const answer = await (await github(Buffer.alloc(1234)))('/release');
  assert.deepEqual(await answer.json(), { version: '1.2.0', size: 1234 });
});

test('without a release there is nothing to download', async () => {
  const get = await github(null);
  assert.equal(await (await get('/release')).json(), null);
  const answer = await get('/download');
  assert.equal(answer.status, 302);
  assert.equal(answer.headers.get('location'), 'https://arete.example/#download');
});

test('other addresses and methods are refused', async () => {
  const get = await github(null);
  assert.equal((await get('/nothing')).status, 404);
  assert.equal((await get('/download', { method: 'POST' })).status, 405);
});
