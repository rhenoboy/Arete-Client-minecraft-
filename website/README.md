# Arete website

One page of plain HTML, CSS and JavaScript in [`public`](public). There is nothing to build.

- **Look at it:** `python3 -m http.server -d website/public`, then open <http://localhost:8000>.
- **Change a text:** in [`public/index.html`](public/index.html).
- **Change a picture:** put it in [`shots`](shots), name it in `CUTS` of `make.py`, and run
  `python3 website/make.py` (needs `pillow`).
- **The 3D part:** [`logo.js`](public/logo.js) builds three screens, one for each client, and the Arete logo in metal. `scenes` says where every part is in each scene, `APPS` which light and picture belong to a client.
- **Scrolling:** [`site.js`](public/site.js) moves them from scene to scene, one for every `.step` in `index.html`.
- **The band at the top scene:** pictures drive over the first screen from the left and stay 5 seconds (`HOLD`). The name in the
  band never stops moving, and the next name starts when it is gone. `apps` says which pictures belong to which name.
- **Speed:** it only draws when something moves, and with fewer pixels when a computer can't keep up. Without a graphics
  chip the page is just words.
- **Less motion:** when a computer asks for less motion (in Windows: animation effects off), everything jumps from scene to
  scene and stands still, and there is a "Turn on motion" button.
- **Bigger or smaller:** everything is in `rem`, so `font-size` of `html` in the CSS changes the whole site.

`public/three.js` is the part of [three.js](https://threejs.org) 0.188.0 (MIT) that `logo.js` needs, made with esbuild from one
line: `export { ... } from 'three'`, with the names that `logo.js` uses as `T.`.

## The download

Visitors download the installer from the website itself: `/download` passes on the file of the newest GitHub release, see
[`src/worker.js`](src/worker.js). In every release the installer must be called **`Arete-Client-Setup.exe`**. As long as there is
none, the buttons lead to GitHub. A draft or a pre-release does not count. `npm test` tests it against a stand-in for GitHub.

## Put it online

In Cloudflare: **Workers & Pages > Create > Import a repository**. Choose this repository, set the root directory to
`website` and leave the build command empty. After that, every change on `main` goes online by itself.

The letters are [Host Grotesk](https://github.com/Element-Type/HostGrotesk), under the SIL Open Font License. Its licence is
in [`public/fonts`](public/fonts).
