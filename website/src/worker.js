// The pages of the website are plain files. This only answers /download and /release: the installer comes from the
// newest GitHub release, but the visitor stays on our own address.

const REPO = 'rhenoboy/Arete-Client-minecraft-';
// The installer needs exactly this name in every release
const INSTALLER = 'Arete-Client-Setup.exe';

const newest = (env) => `${env.GITHUB ?? 'https://github.com'}/${REPO}/releases/latest/download/${INSTALLER}`;

// GitHub sends the address of the newest release on to one with the version in it, like /releases/download/v1.0.0/
async function findRelease(env) {
  const link = await fetch(newest(env), { method: 'HEAD', redirect: 'manual' });
  const version = link.headers.get('location')?.match(/\/releases\/download\/v?([\w.-]+)\//)?.[1];
  if (!version) return null;
  const file = await fetch(newest(env), { method: 'HEAD' });
  return file.ok ? { version, size: Number(file.headers.get('content-length')) } : null;
}

async function download(request, env) {
  const file = await fetch(newest(env), { method: request.method });
  if (!file.ok) return Response.redirect(new URL('/#download', request.url), 302);
  const headers = new Headers({
    'content-type': 'application/vnd.microsoft.portable-executable',
    'content-disposition': 'attachment; filename="Arete Client Setup.exe"',
    'x-content-type-options': 'nosniff',
    'cache-control': 'no-store',
  });
  const size = file.headers.get('content-length');
  if (size) headers.set('content-length', size);
  return new Response(file.body, { headers });
}

export default {
  async fetch(request, env) {
    const { pathname } = new URL(request.url);
    if (request.method !== 'GET' && request.method !== 'HEAD') return new Response('Not allowed', { status: 405 });
    try {
      if (pathname === '/download') return await download(request, env);
      if (pathname === '/release') {
        return Response.json(await findRelease(env), { headers: { 'cache-control': 'public, max-age=300' } });
      }
    } catch {
      return new Response('GitHub can\'t be reached right now. Try again in a minute.', { status: 502 });
    }
    return new Response('Not found', { status: 404 });
  },
};
