# Arete website

One page of plain HTML, CSS and JavaScript in [`public`](public). There is nothing to build.

- **Look at it:** `python3 -m http.server -d website/public`, then open <http://localhost:8000>.
- **Change a text:** in [`public/index.html`](public/index.html).
- **Change a picture:** the landscapes come from the launcher and the game, the screenshots are in [`shots`](shots). Run
  `python3 website/make.py` after a change (needs `pillow`, `fonttools`, `brotli`, `numpy` and `scipy`).
- **The giant words** sit between a picture and the same picture without its sky. `front` in `make.py` cuts the sky out, by
  color. A new picture needs its own line in `SKY`. `--base` in the CSS says how high the letters stand.
- **Going sideways:** a `.ride` moves its `.track` sideways while the page scrolls down. On a phone, and for people who
  asked for less motion, the parts are just below each other.
- **Round bends:** between down and sideways the page travels along a quarter circle, with `--bend` (and `bend` in
  `site.js`, keep them the same) as its size. The parts before and after a ride move along in their `.glide`.
- **No hard edges:** every part is `--blend` taller than the screen and the next one fades in over that piece. In a ride,
  the pictures are mirrored at their sides for this.
- **The launch:** `data-soon` on `<html>` in `index.html` is the launch. Until then the page says "Coming soon", after that
  the download buttons are there by themselves. `/download` itself is not closed before that time.
- **Less motion:** when a computer asks for less motion (in Windows: animation effects off), the page stands still and has
  a "Turn on motion" button.
- **Bigger or smaller:** everything is in `rem`, so `font-size` of `html` in the CSS changes the whole site.
- **A new Minecraft version:** add it to `VERSIONS` in `make.py` and to `versions` in [`public/site.js`](public/site.js).

## The download

Visitors download the installer from the website itself: `/download` passes on the file of the newest GitHub release, see
[`src/worker.js`](src/worker.js). In every release the installer must be called **`Arete-Client-Setup.exe`**. As long as there is
none, the buttons lead to GitHub. A draft or a pre-release does not count. `npm test` tests it against a stand-in for GitHub.

## Put it online

In Cloudflare: **Workers & Pages > Create > Import a repository**. Choose this repository, set the root directory to
`website` and leave the build command empty. After that, every change on `main` goes online by itself.

The letters are [Figtree](https://github.com/erikdkennedy/figtree) and Google Sans Flex, both under the SIL Open Font License.
Their licences are in [`public/fonts`](public/fonts).
