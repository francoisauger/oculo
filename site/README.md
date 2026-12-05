# Oculo website

The site for Oculo: one dark page where a drawn, working copy of the app's interface is the subject,
with real screenshots for AI search, the AI key, the player bar and Shorts (0.17.0), plus an install guide (`install/index.html`, English only until it is approved; the French one follows).
English is the main language (`index.html`), French is second (`fr/index.html`). Plain static files,
no dependency, nothing loaded from another host (fonts and pictures are local).

**Not published.** GitHub Pages is not enabled for this repository and there is no download link:
publishing is François's decision, not taken yet. Planned address: `https://francoisauger.github.io/oculo/`.

## Files

```
build.mjs            the template and every piece of copy (EN and FR); writes the four HTML files
qr.mjs               small QR code encoder used by build.mjs (inline SVG, drawn at build time)
index.html           English page (generated, committed)
fr/index.html        French page (generated, committed)
install/index.html   install guide, English (generated, committed)
404.html             GitHub Pages error page (generated; absolute /oculo/ paths)
assets/site.css      the page
assets/site.js       the room takes the TV's light; the tour's TV follows the text
assets/tv.css|js     the TV: Oculo's home screen, player and sign-in screen, drawn at 1920 x 1080
assets/shots/        real screens of the app, WebP: images/oculo/*.jpg (EN) and docs/mockups/0.16.0/built/
                     19 and 22 (FR AI key and smart search); *-crop.webp = the smart search's top lines for phones
assets/thumbs/       invented video pictures (gen.sh = how they were made, with Codex CLI)
assets/fonts/        Nunito (site) and Roboto Condensed (TV), SIL Open Font License
assets/logo-*.svg    the approved logo, from docs/mockups/logos-v3.html, unchanged
assets/tv-poster.webp  still of the TV shown before the script runs; og.jpg = share image
assets/install/      install guide screenshots: Google TV 14 emulator (arm64), cropped, WebP
```

## The install guide

Four steps on the TV: get Downloader (AFTVnews), turn on developer options, type the code in Downloader,
allow Downloader and install. The menu names and messages are the ones the Google TV 14 emulator shows.
Step 1 is a drawing (the emulator's Play Store needs a Google account); the "done" picture is the site's
drawn TV, since the real app shows real videos.

- `DOWNLOADER_CODE` in `build.mjs`: the Downloader short code for the fixed address. Empty for now: the page
  shows a dashed placeholder where the code goes and asks to type the address instead. Set it and rebuild.
- Fixed address: `https://github.com/francoisauger/oculo/releases/latest/download/Oculo.apk`.
  `scripts/publish-release.sh` uploads a copy of the armeabi-v7a APK as `Oculo.apk` with each release
  (from the release after 0.14.2 on; before that, the address answers 404).
- The QR codes (home page "Installing" block, top of the install page on wide screens) open
  `https://francoisauger.github.io/oculo/install/`. To recheck one after a change, decode the SVG with any
  QR reader (`zbarimg`, or jsQR on a rasterized copy).
- To retake the screenshots: a Google TV 14 AVD started with `-no-window`, Downloader from
  `https://www.aftvnews.com/downloader.apk`, `adb exec-out screencap -p`, then crop and `cwebp -q 82`.

## Change the text

Edit `COPY` in `build.mjs` (both languages), then:

```bash
node site/build.mjs
```

The TV's own strings (rows, video titles, rail labels) are in `assets/tv.js`, per language.

## See it locally

The pages use relative paths, except `404.html`. To get the same paths as on GitHub Pages, serve the
folder under `/oculo/`:

```bash
mkdir -p site/.serve && ln -sfn .. site/.serve/oculo
python3 -m http.server 3043 --bind 127.0.0.1 --directory site/.serve
# http://127.0.0.1:3043/oculo/   and   http://127.0.0.1:3043/oculo/fr/
# stop: kill $(lsof -ti tcp:3043 -sTCP:LISTEN)
```

## Rules for this site

- Nothing from YouTube on the drawn TV: channels, titles and pictures there are invented. No logo, no red
  play button, and no "YouTube" in a title or heading. Since 0.17.0 the home page also shows the README's
  real screenshots (`assets/shots/`, emulator, signed out), which include real search results and Shorts
  thumbnails, as the owner asked for AI search.
- Footer keeps "Oculo is not affiliated with YouTube or Google" and the credit to SmartTube by
  yuliskov (MIT), with links to the repository and the license.
- No mention of ads, no donations. The APK address appears on the install page only, which awaits
  approval before the site is published.
- No personal or studio signature on the site or the logo: the name is Oculo only.
- The "What Oculo talks to" table follows the network audit (`docs/mockups/communications.html`):
  update it when the app's network behaviour changes.

## Publishing, when decided

GitHub Pages can only serve a branch's root or `/docs`, and `docs/` holds the mockup boards, so the
site would be deployed from `site/` by a GitHub Actions workflow (`actions/upload-pages-artifact`
with `path: site`, then `actions/deploy-pages`), with Pages set to "GitHub Actions" in the
repository settings. Nothing of this exists yet, on purpose.
