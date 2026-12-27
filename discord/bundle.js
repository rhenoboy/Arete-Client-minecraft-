// Makes dist/: the whole bot in a few files, so a computer only needs Node.js to run it.
import { cpSync, mkdirSync, rmSync, writeFileSync } from 'node:fs';
import { build } from 'esbuild';

rmSync('dist', { recursive: true, force: true });
mkdirSync('dist');
await build({
  entryPoints: ['src/index.js'], outfile: 'dist/bot.mjs', bundle: true, platform: 'node', format: 'esm', target: 'node22',
  external: ['zlib-sync', 'bufferutil', 'utf-8-validate', '@discordjs/opus', 'erlpack'],
  banner: { js: "import { createRequire } from 'node:module'; const require = createRequire(import.meta.url);" },
});
cpSync('assets', 'dist/assets', { recursive: true });
const start = `@echo off
chcp 65001 >nul
title Arete bot
cd /d "%~dp0"
where node >nul 2>nul
if errorlevel 1 (
  echo Node.js staat nog niet op deze pc. Installeer de LTS-versie van https://nodejs.org en open dit daarna opnieuw.
  pause
  exit /b 1
)
node bot.mjs
echo.
echo De bot staat uit.
pause
`;
writeFileSync('dist/Start Arete bot.cmd', start.replaceAll('\n', '\r\n'));
