// Builds the pages of the Oculo site: index.html (English, the main language), fr/index.html (French),
// install/index.html (English install guide) and 404.html. No dependency: `node site/build.mjs`.
// The output is committed, so the site stays plain static files (GitHub Pages serves them as is).
import { readFileSync, writeFileSync, mkdirSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { qrSvg } from './qr.mjs';

const here = dirname(fileURLToPath(import.meta.url));
const SITE = 'https://francoisauger.github.io/oculo/';
const REPO = 'https://github.com/francoisauger/oculo';
const UPSTREAM = 'https://github.com/yuliskov/SmartTube';
const INSTALL_URL = `${SITE}install/`;
// Fixed download address: scripts/publish-release.sh uploads a copy of the armeabi-v7a APK as oculo.apk
// with every release, so this always gives the latest version (it runs on every ARM TV, 32 and 64 bit).
const APK_URL = `${REPO}/releases/latest/download/oculo.apk`;
const APK_SHORT = APK_URL.replace(/^https:\/\//, ''); // what to type in Downloader (it adds the scheme itself)
// The Downloader short code (aftv.news) for APK_URL. Empty until it is created: the install page then shows
// a placeholder where the code goes and asks to type APK_SHORT instead.
const DOWNLOADER_CODE = '';
const addr = () => `<code class="addr">${APK_SHORT.replace(/\//g, '/<wbr>')}</code>`;
const logo = readFileSync(join(here, 'assets/logo-dark.svg'), 'utf8').trim().replace(' xmlns="http://www.w3.org/2000/svg"', '');

const a = (href, text) => `<a href="${href}">${text}</a>`;

const COPY = {
  en: {
    path: '', other: { href: 'fr/', lang: 'fr', label: 'Français' },
    title: 'Oculo: a calm video app for Android TV',
    description: 'Oculo is a free, open-source app for Android TV and Google TV, made for the remote: optional AI search in plain words with your own key, a one-row player bar, Continue watching, SponsorBlock, no tracking.',
    skip: 'Skip to content', home: 'Oculo, home', navLabel: 'Main',
    nav: ['Features', 'Privacy', 'Source', 'Install'], navAi: 'AI search',
    h1: 'Your videos, on the big screen.',
    lead: 'Oculo is a free, open-source app for Android TV and Google TV. It plays YouTube in a calm interface made for the remote and readable from the couch.',
    cta: 'How to install', ctaHref: 'install/', cta2: 'View the code on GitHub',
    teaser: {
      tag: 'New · optional AI search',
      q: '“Find me the trailer of the latest film of the lead actor of Indiana Jones”',
      a: 'Ask like that, by voice or by typing, with your own AI key: Oculo finds the trailer of Harrison Ford’s latest film.',
      more: 'How it works',
    },
    ai: {
      eyebrow: 'AI search, with your own key',
      h: 'Ask for a video in plain words.',
      intro: [
        'Add an AI key and the search understands whole sentences. Ask for “the trailer of the latest film of the lead actor of Indiana Jones”: the AI works out that the actor is Harrison Ford and which of his films came out last, and Oculo searches for its trailer.',
        'Oculo shows what it understood, and “Search the exact words” stays one click away. Without a key, nothing changes.',
      ],
      shot: ['smart-search.webp', 'Oculo after a request in plain words. At the top: “Search: Harrison Ford — Captain America: Brave New World, official trailer”, a “Search the exact words” button, then the trailers found.', 'What Oculo understood is at the top, with the exact words one click away.'],
      points: [
        ['By voice or by typing', 'Type the sentence, or press the mic and say it. With Gemini, OpenAI or OpenRouter, the AI hears your voice too. Anthropic has no speech-to-text, so with an Anthropic key the mic stays on Android’s recognizer.'],
        ['Today’s answers', 'Each service runs its own web search before it answers, so “latest” means the latest today, not the latest when the model was trained.'],
        ['No key, no change', 'Search works as it always did. Plain keywords never go to the AI, even with a key.'],
      ],
      servicesH: 'Four services',
      services: [['Gemini', 'Search and voice'], ['OpenAI', 'Search and voice'], ['OpenRouter', 'Search and voice'], ['Anthropic', 'Search; the mic stays on Android']],
      keyH: 'Your key, added from your phone',
      key: [
        'In Settings › AI, choose the service. The TV shows a QR code: scan it, paste your key on your phone, and it goes to the TV.',
        'The key is kept encrypted on the TV, and only its last 4 characters are ever shown. One key does everything; a second key just for the voice is possible.',
        'Calls are billed to your own account with that service.',
      ],
      keyShot: ['ai-key.webp', 'The AI key screen for OpenAI: a QR code, the address to open on the phone, a one-time code and “Paste your key and send it to the TV”.', 'The key screen: scan, paste, done.'],
    },
    newH: 'Also new',
    feats: [
      ['player-bar.webp', 'The player, on one row', [
        'Under the progress bar, one row of buttons in three groups, as in the YouTube app: the channel, Description and Subscribe at left; previous, play / pause and next in the middle; like, dislike, comments, save, subtitles and the gear at right.',
        'When the bar appears, the focus is on play / pause. The focused button turns into a white disc, with its name under it.',
        'The gear opens “Settings &amp; more”: quality, speed, playback mode, sleep timer, and every button you took off the bar. Choose what stays on the bar in Settings › Playback › Player buttons, up to 12.',
      ], 'The player bar, the focus on play / pause.', 'Video: Big Buck Bunny, Blender Foundation (CC BY).'],
      ['shorts.webp', 'Shorts, in their own section', [
        'A Shorts section in the left rail shows them as a grid of vertical cards, and they play in the regular player.',
        'Rather not see them? Hide Shorts everywhere, or only in some places, in Settings › SponsorBlock &amp; Filters.',
      ], 'The Shorts section: a grid of vertical cards, the left rail at left.', ''],
    ],
    heroTv: 'The Oculo home screen. The arrow keys move the selection.',
    keys: 'This TV works. Click it, then try the arrow keys.', touch: 'This TV works. Tap a video.',
    tourTv: 'Oculo, showing the feature described beside it',
    steps: [
      ['continue', 'Pick up where you left off', ['The Continue watching row keeps what you started in the last 48 hours and did not finish. It is built from what is on the TV, with no network call.', 'Long-press a video and it stops showing up there.']],
      ['glow', 'Free, and made with care', ['Open source does not have to look unfinished. Every screen was redrawn with the same attention: calm colors, clear type, smooth movement.', 'Easy to follow from the couch, and easy on the eyes.']],
      ['remote', 'Made for a remote', ['One press left opens the sections. One press up reaches search, by voice or by typing. The clock stays in its corner.']],
      ['player', 'Sponsor segments skip themselves', ['SponsorBlock skips the segments its community has flagged. A small notice says so, then gets out of the way.', 'The progress bar shows the chapters and those segments together.']],
      ['signin', 'Nothing leaves the TV without a reason', ['No analytics, no crash reports. Even the sign-in QR code is made on the TV instead of by an outside service.']],
    ],
    talksH: 'What Oculo talks to',
    talksIntro: 'Every network call in the code has been read, submodules included. This is where the app connects, when, and what goes there.',
    talksCols: ['Where', 'When', 'What goes there'],
    talks: [
      ['YouTube and Google', 'Always', 'Browsing and playback requests, as with any YouTube app. If you sign in: your account, and your watch history unless you turn it off.'],
      ['SponsorBlock', 'At each video, until you turn it off', 'The ID of the video. Read only: Oculo never votes.'],
      ['Return YouTube Dislike', 'At each video, until you turn it off', 'The ID of the video.'],
      ['Your TV’s speech service', 'When you press the mic, unless an AI key hears your voice', 'Your voice, handled by the TV itself. Oculo only receives the text.'],
      ['The AI service of your key (Gemini, OpenAI, Anthropic or OpenRouter)', 'Only if you add a key: once to check it, then at a search in plain words, and at the mic if your key hears your voice', 'Your search sentence; with voice, your recording. Sent with your own key, billed to your account. Searches with plain keywords never go there.'],
      ['GitHub', 'At launch, to look for an update', 'Nothing about you or your TV.'],
      ['Analytics and crash reports', 'Never', 'That code is not in the app.', true],
      ['QR code services', 'Never', 'The codes are drawn on the TV.', true],
    ],
    talksNote: 'Off until you turn them on: DeArrow titles, the phone remote and Google Drive backup.',
    sourceH: 'Where Oculo comes from',
    source: [
      `Oculo is based on ${a(UPSTREAM, 'SmartTube by yuliskov')} (MIT license). The playback engine is his, untouched. Oculo changes what you see: the home screen, the navigation, the focus and the colors.`,
      `All of it is public: ${a(REPO, 'the repository')}, ${a(REPO + '/blob/oculo/LICENSE', 'the license')} and ${a(REPO + '/blob/oculo/OCULO.md', 'the list of every changed file')}.`,
    ],
    installH: 'Installing',
    install: [
      'Four steps on the TV with the free Downloader app, about five minutes. After that, Oculo updates itself.',
      'It runs on Android TV and Google TV, Android 5 and up. It is not made for phones or tablets.',
    ],
    installLink: 'Follow the install steps',
    installQr: 'Scan with your phone to follow the steps in front of the TV.',
    foot: ['Oculo is not affiliated with YouTube or Google.', 'This site loads nothing from anywhere else: no trackers, no outside fonts.'],
    by: 'Oculo',
    nf: ['Nothing on this channel', 'This page does not exist.', 'Back to Oculo'],
  },
  fr: {
    path: 'fr/', other: { href: '../', lang: 'en', label: 'English' },
    title: 'Oculo : une app vidéo calme pour Android TV',
    description: 'Oculo est une app libre et gratuite pour Android TV et Google TV, faite pour la télécommande : recherche par IA facultative avec votre propre clé, barre du lecteur sur une rangée, Continuer à regarder, SponsorBlock, aucun pistage.',
    skip: 'Aller au contenu', home: 'Oculo, accueil', navLabel: 'Principale',
    nav: ['Fonctions', 'Vie privée', 'Code source'], navAi: 'Recherche IA',
    h1: 'Vos vidéos, sur le grand écran.',
    lead: 'Oculo est une app libre et gratuite pour Android TV et Google TV. Elle lit YouTube dans une interface calme, faite pour la télécommande et lisible du divan.',
    cta: 'Voir le code sur GitHub', ctaNote: 'Installation : à la sortie de la version 1.0.',
    teaser: {
      tag: 'Nouveau · recherche par IA, facultative',
      q: '« Trouve-moi la bande-annonce du dernier film de l’acteur principal d’Indiana Jones »',
      a: 'Demandez comme ça, à la voix ou au clavier, avec votre propre clé d’IA : Oculo trouve la bande-annonce du dernier film de Harrison Ford.',
      more: 'Comment ça marche',
    },
    ai: {
      eyebrow: 'Recherche par IA, avec votre propre clé',
      h: 'Demandez une vidéo dans vos mots.',
      intro: [
        'Ajoutez une clé d’IA et la recherche comprend les phrases entières. Demandez « la bande-annonce du dernier film de l’acteur principal d’Indiana Jones » : l’IA trouve que l’acteur est Harrison Ford et lequel de ses films est sorti en dernier, puis Oculo cherche sa bande-annonce.',
        'Oculo affiche ce qu’il a compris, et « Chercher les mots exacts » reste à un clic. Sans clé, rien ne change.',
      ],
      shot: ['smart-search-fr.webp', 'Oculo après une demande en phrase. En haut : « Recherche : Harrison Ford — Captain America: Brave New World, bande-annonce », un bouton « Chercher les mots exacts », puis les bandes-annonces trouvées.', 'Ce qu’Oculo a compris est en haut, et les mots exacts restent à un clic.'],
      points: [
        ['À la voix ou au clavier', 'Tapez la phrase, ou appuyez sur le micro et dites-la. Avec Gemini, OpenAI ou OpenRouter, l’IA entend aussi votre voix. Anthropic n’a pas de reconnaissance vocale : avec une clé Anthropic, le micro reste sur la reconnaissance d’Android.'],
        ['Des réponses d’aujourd’hui', 'Chaque service fait sa propre recherche sur le web avant de répondre : « dernier » veut dire le plus récent aujourd’hui, pas à la date où le modèle a été entraîné.'],
        ['Sans clé, rien ne change', 'La recherche fonctionne comme avant. Les simples mots-clés ne vont jamais à l’IA, même avec une clé.'],
      ],
      servicesH: 'Quatre services',
      services: [['Gemini', 'Recherche et voix'], ['OpenAI', 'Recherche et voix'], ['OpenRouter', 'Recherche et voix'], ['Anthropic', 'Recherche ; le micro reste sur Android']],
      keyH: 'Votre clé, ajoutée depuis votre téléphone',
      key: [
        'Dans Paramètres › IA, choisissez le service. La télé affiche un code QR : balayez-le, collez votre clé sur votre téléphone, et elle part vers la télé.',
        'La clé est gardée chiffrée sur la télé, et seuls ses 4 derniers caractères sont affichés. Une seule clé fait tout ; une deuxième clé, seulement pour la voix, est possible.',
        'Les appels sont facturés à votre propre compte chez ce service.',
      ],
      keyShot: ['ai-key-fr.webp', 'L’écran Clé d’IA pour OpenRouter : un code QR, l’adresse à ouvrir sur le téléphone, un code à usage unique et « Colle ta clé et envoie-la à la télé ».', 'L’écran de la clé : balayer, coller, c’est fait.'],
    },
    newH: 'Aussi du nouveau',
    feats: [
      ['player-bar.webp', 'Le lecteur, sur une seule rangée', [
        'Sous la barre de progression, une rangée de boutons en trois groupes, comme dans l’app YouTube : la chaîne, « Description » et « S’abonner » à gauche ; précédente, lecture / pause et suivante au centre ; j’aime, je n’aime pas, commentaires, enregistrer, sous-titres et la roue à droite.',
        'Quand la barre apparaît, la sélection est sur lecture / pause. Le bouton sélectionné devient un disque blanc, avec son nom dessous.',
        'La roue ouvre « Réglages et plus » : qualité, vitesse, mode de lecture, minuterie de sommeil, et chaque bouton retiré de la barre. Choisissez ce qui reste sur la barre dans Paramètres › Lecture › Boutons du lecteur, jusqu’à 12.',
      ], 'La barre du lecteur, sélection sur lecture / pause (écran en anglais).', 'Vidéo : Big Buck Bunny, Blender Foundation (CC BY).'],
      ['shorts.webp', 'Les Shorts, dans leur propre section', [
        'Une section Shorts dans le menu de gauche les montre en grille de cartes verticales, et ils jouent dans le lecteur habituel.',
        'Vous préférez ne pas les voir ? Masquez les Shorts partout, ou seulement à certains endroits, dans Paramètres › SponsorBlock et filtres.',
      ], 'La section Shorts : une grille de cartes verticales, le menu à gauche (écran en anglais).', ''],
    ],
    heroTv: 'L’accueil d’Oculo. Les flèches du clavier déplacent la sélection.',
    keys: 'Cette télé fonctionne. Cliquez dessus, puis essayez les flèches du clavier.', touch: 'Cette télé fonctionne. Touchez une vidéo.',
    tourTv: 'Oculo, montrant la fonction décrite à côté',
    steps: [
      ['continue', 'Reprendre où vous étiez', ['La rangée « Continuer à regarder » garde ce que vous avez commencé depuis 48 heures sans le terminer. Elle se remplit à partir de ce qui est sur la télé, sans aucun appel réseau.', 'Un appui long sur une vidéo, et elle n’y revient plus.']],
      ['glow', 'Gratuite, et soignée', ['Libre ne veut pas dire négligé. Chaque écran a été redessiné avec le même soin : des couleurs calmes, un texte clair, des mouvements doux.', 'Facile à suivre du divan, et agréable pour les yeux.']],
      ['remote', 'Faite pour la télécommande', ['Une pression à gauche ouvre les sections. Une pression en haut mène à la recherche, à la voix ou au clavier. L’heure reste dans son coin.']],
      ['player', 'Les commandites passent toutes seules', ['SponsorBlock saute les segments signalés par sa communauté. Un petit avis le dit, puis s’efface.', 'La barre de progression montre les chapitres et ces segments en même temps.']],
      ['signin', 'Rien ne sort de la télé sans raison', ['Aucune statistique d’usage, aucun rapport de plantage. Même le code QR de connexion est fabriqué sur la télé plutôt que par un service externe.']],
    ],
    talksH: 'Ce qu’Oculo contacte',
    talksIntro: 'Chaque appel réseau du code a été lu, sous-modules compris. Voici où l’app se connecte, quand, et ce qui y part.',
    talksCols: ['Où', 'Quand', 'Ce qui y part'],
    talks: [
      ['YouTube et Google', 'Toujours', 'Les demandes de navigation et de lecture, comme toute app YouTube. Si vous vous connectez : votre compte, et votre historique de visionnage sauf si vous le coupez.'],
      ['SponsorBlock', 'À chaque vidéo, tant que vous ne le coupez pas', 'L’identifiant de la vidéo. En lecture seule : Oculo ne vote jamais.'],
      ['Return YouTube Dislike', 'À chaque vidéo, tant que vous ne le coupez pas', 'L’identifiant de la vidéo.'],
      ['La reconnaissance vocale de la télé', 'Quand vous appuyez sur le micro, sauf si une clé d’IA écoute votre voix', 'Votre voix, traitée par la télé elle-même. Oculo ne reçoit que le texte.'],
      ['Le service d’IA de votre clé (Gemini, OpenAI, Anthropic ou OpenRouter)', 'Seulement si vous ajoutez une clé : une fois pour la vérifier, puis à une recherche en phrase, et au micro si votre clé écoute votre voix', 'Votre phrase de recherche ; avec la voix, votre enregistrement. Envoyés avec votre propre clé, facturés à votre compte. Les recherches par simples mots-clés n’y vont jamais.'],
      ['GitHub', 'Au démarrage, pour chercher une mise à jour', 'Rien sur vous ni sur votre télé.'],
      ['Statistiques et rapports de plantage', 'Jamais', 'Ce code n’est pas dans l’app.', true],
      ['Services de codes QR', 'Jamais', 'Les codes sont dessinés sur la télé.', true],
    ],
    talksNote: 'Coupés tant que vous ne les activez pas : les titres DeArrow, la télécommande par téléphone et la sauvegarde Google Drive.',
    sourceH: 'D’où vient Oculo',
    source: [
      `Oculo est basé sur ${a(UPSTREAM, 'SmartTube de yuliskov')} (licence MIT). Le moteur de lecture est le sien, intact. Oculo change ce qu’on voit : l’accueil, la navigation, la sélection et les couleurs.`,
      `Tout est public : ${a(REPO, 'le dépôt')}, ${a(REPO + '/blob/oculo/LICENSE', 'la licence')} et ${a(REPO + '/blob/oculo/OCULO.md', 'la liste de chaque fichier changé')} (en anglais).`,
    ],
    installH: 'Installer',
    install: [
      'Pas encore. La version 1.0 sera la première publiée, et les étapes seront ici.',
      'Elle fonctionnera sur Android TV et Google TV, Android 5 et plus. Elle n’est pas faite pour les téléphones ni les tablettes.',
    ],
    foot: ['Oculo n’est pas affilié à YouTube ni à Google.', 'Ce site ne charge rien d’ailleurs : ni pisteur, ni police externe.'],
    by: 'Oculo',
    nf: ['Rien sur cette chaîne', 'Cette page n’existe pas.', 'Retour à Oculo'],
  },
};

// French typography: no line break inside « » or before : ; ? ! (non-breaking space; narrow before ; ? !).
const frSpaces = (v) => typeof v === 'string'
  ? v.replace(/« /g, '«\u00a0').replace(/ »/g, '\u00a0»').replace(/ :/g, '\u00a0:').replace(/ ([;?!])/g, '\u202f$1')
  : Array.isArray(v) ? v.map(frSpaces) : v && typeof v === 'object' ? Object.fromEntries(Object.entries(v).map(([k, x]) => [k, frSpaces(x)])) : v;
COPY.fr = frSpaces(COPY.fr);

function head(c, lang, root, extra = '', tv = true) {
  return `<!doctype html>
<html lang="${lang}">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>${c.title}</title>
<meta name="description" content="${c.description}">
<meta name="theme-color" content="#020505">
${extra}<link rel="icon" href="${root}assets/favicon.png" type="image/png">
<link rel="apple-touch-icon" href="${root}assets/apple-touch-icon.png">
<link rel="preload" href="${root}assets/fonts/nunito-latin-800-normal.woff2" as="font" type="font/woff2" crossorigin>
<link rel="stylesheet" href="${root}assets/site.css">
${tv ? `<link rel="stylesheet" href="${root}assets/tv.css">
` : ''}</head>`;
}

function page(lang) {
  const c = COPY[lang];
  const root = lang === 'en' ? '' : '../';
  const meta = `<link rel="canonical" href="${SITE}${c.path}">
<link rel="alternate" hreflang="en" href="${SITE}">
<link rel="alternate" hreflang="fr" href="${SITE}fr/">
<link rel="alternate" hreflang="x-default" href="${SITE}">
<meta property="og:type" content="website">
<meta property="og:title" content="${c.title}">
<meta property="og:description" content="${c.description}">
<meta property="og:url" content="${SITE}${c.path}">
<meta property="og:image" content="${SITE}assets/og.jpg">
<meta name="twitter:card" content="summary_large_image">
`;
  const steps = c.steps.map(([show, h, ps], i) => `      <article class="step${i === 0 ? ' on' : ''}" data-show="${show}">
        <h2>${h}</h2>
${ps.map((p) => `        <p>${p}</p>`).join('\n')}
      </article>`).join('\n');
  const img = (file, alt, w = 1280, h = 720, lazy = true) => `<img src="${root}assets/shots/${file}" width="${w}" height="${h}" alt="${alt}"${lazy ? ' loading="lazy"' : ''} decoding="async">`;
  const A = c.ai;
  const aiPoints = A.points.map(([h, p]) => `        <article class="ai-pt"><h3>${h}</h3><p>${p}</p></article>`).join('\n');
  const services = A.services.map(([n, what]) => `            <li><b>${n}</b><span>${what}</span></li>`).join('\n');
  const feats = c.feats.map(([file, h, ps, cap, credit], i) => `    <div class="feat${i % 2 ? ' flip' : ''}">
      <figure class="shot">${img(file, cap)}<figcaption>${cap}${credit ? ` <span class="credit">${credit}</span>` : ''}</figcaption></figure>
      <div class="feat-text">
        <h2>${h}</h2>
${ps.map((p) => `        <p>${p}</p>`).join('\n')}
      </div>
    </div>`).join('\n');
  const rows = c.talks.map(([where, when, what, never]) => `          <tr${never ? ' class="never"' : ''}><th scope="row">${where}</th><td>${when}</td><td>${what}</td></tr>`).join('\n');

  return `${head(c, lang, root, meta)}
<body>
<div class="room" aria-hidden="true"></div>
<a class="skip" href="#main">${c.skip}</a>
<header class="wrap head">
  <a class="logo" href="./" aria-label="${c.home}" data-oculo-logo>${logo}</a>
  <nav aria-label="${c.navLabel}">
    <a href="#ai">${c.navAi}</a>
    <a href="#tour">${c.nav[0]}</a>
    <a href="#privacy">${c.nav[1]}</a>
    <a href="#source">${c.nav[2]}</a>
${c.nav[3] ? `    <a class="keep" href="install/">${c.nav[3]}</a>
` : ''}    <a class="lang" href="${c.other.href}" lang="${c.other.lang}" hreflang="${c.other.lang}">${c.other.label}</a>
  </nav>
</header>

<main id="main">
  <section class="wrap hero">
    <h1>${c.h1}</h1>
    <p class="lead">${c.lead}</p>
    <a class="ai-teaser" href="#ai">
      <span class="tag"><svg viewBox="0 0 24 24" aria-hidden="true"><path fill="currentColor" d="M10 2.5 12 8l5.5 2-5.5 2-2 5.5L8 12l-5.5-2L8 8zM18 13.5l1 2.5 2.5 1-2.5 1-1 2.5-1-2.5-2.5-1 2.5-1z"/></svg>${c.teaser.tag}</span>
      <span class="q">${c.teaser.q}</span>
      <span class="a">${c.teaser.a} <span class="more">${c.teaser.more} <span aria-hidden="true">→</span></span></span>
    </a>
    <div class="cta">
${c.ctaHref ? `      <a class="btn" href="${c.ctaHref}">${c.cta}</a>
      <a class="btn ghost" href="${REPO}">${c.cta2}</a>` : `      <a class="btn" href="${REPO}">${c.cta}</a>
      <span>${c.ctaNote}</span>`}
    </div>
    <div class="set"><div id="tv-hero" data-oculo-tv aria-label="${c.heroTv}"></div></div>
    <p class="keys" aria-hidden="true"><kbd>←</kbd><kbd>↑</kbd><kbd>↓</kbd><kbd>→</kbd><span class="mouse">${c.keys}</span><span class="touch">${c.touch}</span></p>
  </section>

  <section class="wrap ai" id="ai">
    <div class="ai-head">
      <p class="eyebrow">${A.eyebrow}</p>
      <h2>${A.h}</h2>
      <div class="ai-intro">
${A.intro.map((p) => `        <p>${p}</p>`).join('\n')}
      </div>
    </div>
    <figure class="shot ai-main"><picture><source media="(max-width: 600px)" srcset="${root}assets/shots/${A.shot[0].replace('.webp', '-crop.webp')}" width="680" height="86">${img(A.shot[0], A.shot[1])}</picture><figcaption>${A.shot[2]}</figcaption></figure>
    <div class="ai-points">
${aiPoints}
        <article class="ai-pt"><h3>${A.servicesH}</h3>
          <ul class="svc">
${services}
          </ul>
        </article>
    </div>
    <div class="feat ai-key">
      <figure class="shot">${img(A.keyShot[0], A.keyShot[1])}<figcaption>${A.keyShot[2]}</figcaption></figure>
      <div class="feat-text">
        <h2>${A.keyH}</h2>
${A.key.map((p) => `        <p>${p}</p>`).join('\n')}
      </div>
    </div>
  </section>

  <section class="wrap tour" id="tour">
    <div class="stick"><div class="set"><div id="tv-tour" data-oculo-tv data-auto="0" data-keys="0" aria-label="${c.tourTv}"></div></div></div>
    <div>
${steps}
    </div>
  </section>

  <section class="wrap" id="new">
    <div class="part">
      <p class="eyebrow">${c.newH}</p>
${feats}
    </div>
  </section>

  <section class="wrap" id="privacy">
    <div class="part">
      <h2>${c.talksH}</h2>
      <p style="margin-top:14px">${c.talksIntro}</p>
      <table class="talks">
        <thead><tr><th scope="col">${c.talksCols[0]}</th><th scope="col">${c.talksCols[1]}</th><th scope="col">${c.talksCols[2]}</th></tr></thead>
        <tbody>
${rows}
        </tbody>
      </table>
      <p class="note">${c.talksNote}</p>
    </div>
  </section>

  <section class="wrap" id="source">
    <div class="part pair">
      <h2>${c.sourceH}</h2>
      <div>
${c.source.map((p) => `        <p>${p}</p>`).join('\n')}
      </div>
    </div>
    <div class="part pair" id="install">
      <h2>${c.installH}</h2>
      <div${c.installLink ? ' class="install-home"' : ''}>
${c.install.map((p) => `        <p>${p}</p>`).join('\n')}
${c.installLink ? `        <p><a class="btn" href="install/">${c.installLink}</a></p>
        <figure class="qr-card">${qrSvg(INSTALL_URL, 'QR code that opens ' + INSTALL_URL.replace('https://', ''))}<figcaption>${c.installQr}</figcaption></figure>` : ''}
      </div>
    </div>
  </section>
</main>

<footer class="wrap foot">
  <span>${c.foot[0]}</span>
  <span>${c.foot[1]}</span>
  <span class="by">${c.by}</span>
</footer>

<script src="${root}assets/tv.js" defer></script>
<script src="${root}assets/site.js" defer></script>
</body>
</html>
`;
}

// The install page (English only for now). Every menu name below was checked on the Google TV 14 emulator;
// the pictures in assets/install/ are its screenshots, cropped. Step 1 is a drawing: the emulator's Play Store
// needs a Google account.
const ui = (t) => `<span class="ui">${t}</span>`;
const shot = (file, w, h, alt, cap) => `      <figure class="shot">
        <img src="../assets/install/${file}" width="${w}" height="${h}" alt="${alt}" loading="lazy" decoding="async">
        <figcaption>${cap}</figcaption>
      </figure>`;

function installPage() {
  const c = COPY.en;
  const t = {
    title: 'Install Oculo on Google TV and Android TV',
    description: 'Four steps with the free Downloader app to install Oculo on a Chromecast with Google TV, a Google TV set or any Android TV. After that, Oculo updates itself.',
  };
  const code = DOWNLOADER_CODE
    ? `      <div class="code"><span class="code-label">Type this code</span><strong class="code-value">${DOWNLOADER_CODE}</strong></div>
      <p class="alt">Or type this address instead:</p>
      <p>${addr()}</p>`
    : `      <div class="code empty"><span class="code-label">Downloader code</span><strong class="code-value" aria-hidden="true">• • • • •</strong><span class="code-soon">Coming soon. Until then, type this address, with a capital O in <b>oculo.apk</b>:</span></div>
      <p>${addr()}</p>`;
  const meta = `<link rel="canonical" href="${INSTALL_URL}">
<meta property="og:type" content="website">
<meta property="og:title" content="${t.title}">
<meta property="og:description" content="${t.description}">
<meta property="og:url" content="${INSTALL_URL}">
<meta property="og:image" content="${SITE}assets/og.jpg">
<meta name="twitter:card" content="summary_large_image">
`;
  return `${head({ ...c, ...t }, 'en', '../', meta, false)}
<body class="inst">
<div class="room" aria-hidden="true"></div>
<a class="skip" href="#main">${c.skip}</a>
<header class="wrap head">
  <a class="logo" href="../" aria-label="${c.home}">${logo}</a>
  <nav aria-label="${c.navLabel}">
    <a href="../#ai">${c.navAi}</a>
    <a href="../#tour">${c.nav[0]}</a>
    <a href="../#privacy">${c.nav[1]}</a>
    <a href="../#source">${c.nav[2]}</a>
    <a class="keep" href="./" aria-current="page">${c.nav[3]}</a>
  </nav>
</header>

<main id="main">
  <section class="wrap hero inst-hero">
    <div>
      <h1>Install Oculo</h1>
      <p class="lead">Four steps on your Google TV or Android TV, about five minutes. Keep this page open on your phone and follow along with the remote.</p>
      <p class="need">You need the TV’s remote and an internet connection. Oculo is free, and so is everything below.</p>
    </div>
    <figure class="qr-card">${qrSvg(INSTALL_URL, 'QR code that opens ' + INSTALL_URL.replace('https://', ''))}<figcaption>On a computer? Scan this with your phone to have the steps in your hand.</figcaption></figure>
  </section>

  <ol class="wrap isteps">
    <li class="istep" id="step-1">
      <div class="itext">
        <h2><span class="num" aria-hidden="true">1</span>Get Downloader</h2>
        <p>On the TV’s home screen, go to ${ui('Search')} and type <b>Downloader</b>. Pick <b>Downloader</b> by <b>AFTVnews</b> and choose ${ui('Install')}. It is free.</p>
        <p class="aside">Oculo is not on Google Play. Downloader is a well-known app that brings it to the TV.</p>
      </div>
      <figure class="shot illo">
        <div class="illo-tv" aria-hidden="true">
          <div class="illo-search"><svg viewBox="0 0 24 24" width="22" height="22"><circle cx="10.5" cy="10.5" r="6.5" fill="none" stroke="currentColor" stroke-width="2.4"/><path d="M15.5 15.5 21 21" stroke="currentColor" stroke-width="2.4" stroke-linecap="round"/></svg>Downloader</div>
          <div class="illo-app"><span class="illo-icon"><svg viewBox="0 0 24 24" width="30" height="30"><path d="M12 4v10m-4.5-4.5L12 14l4.5-4.5M6 19h12" fill="none" stroke="#fff" stroke-width="2.6" stroke-linecap="round" stroke-linejoin="round"/></svg></span><span><b>Downloader</b><small>AFTVnews</small></span><span class="illo-btn">Install</span></div>
        </div>
        <figcaption>Drawing: look for this name and the orange icon. Your TV’s screen looks different.</figcaption>
      </figure>
    </li>

    <li class="istep" id="step-2">
      <div class="itext">
        <h2><span class="num" aria-hidden="true">2</span>Turn on developer options</h2>
        <p>Open ${ui('Settings')} (the gear at the top right of the home screen), then ${ui('System')} › ${ui('About')}.</p>
        <p>Scroll down to ${ui('Android TV OS build')} and press the center button of the remote <b>7 times</b>, until the TV says <q>You are now a developer!</q></p>
        <p class="aside">This only unlocks the setting used in step 4. Nothing else to change.</p>
      </div>
      <div class="shots">
${shot('system-about.webp', 860, 460, 'Google TV settings, System screen, with About selected.', 'Settings › System › About')}
${shot('build-toast.webp', 1120, 320, 'About screen: Android TV OS build is selected and a message says: You are now a developer!', 'Seven presses on Android TV OS build.')}
      </div>
    </li>

    <li class="istep" id="step-3">
      <div class="itext">
        <h2><span class="num" aria-hidden="true">3</span>Type the code in Downloader</h2>
        <p>Open Downloader. It shows a web page, sometimes with a privacy notice: close the notice, then select the box at the top, <q>Click here to enter a URL, Short Code, or Search Term…</q></p>
${code}
        <p>Choose ${ui('Load')}. The download takes a few seconds.</p>
      </div>
${shot('downloader-address.webp', 1200, 402, 'Downloader’s entry box with the Oculo address typed in, and the Clear, Cancel and Load buttons.', DOWNLOADER_CODE ? 'The code or the address both work here.' : 'The address typed in Downloader.')}
    </li>

    <li class="istep" id="step-4">
      <div class="itext">
        <h2><span class="num" aria-hidden="true">4</span>Allow Downloader, then install</h2>
        <p>The first time, the TV stops with a message: your TV <q>isn’t allowed to install unknown apps from this source</q>. Choose ${ui('Settings')}.</p>
        <p>On ${ui('Install unknown apps')}, select ${ui('Downloader')}: it changes to <b>Allowed</b>.</p>
        <p>Android then asks <q>Do you want to install this app?</q> Choose ${ui('Install')}, then ${ui('Open')}.</p>
        <p class="aside">Back in Downloader instead? Choose ${ui('Install')} in its Status window.</p>
      </div>
      <div class="shots">
${shot('not-allowed.webp', 992, 427, 'Message from Downloader: For your security, your TV currently isn’t allowed to install unknown apps from this source. You can change this in Settings. Buttons: Settings, Cancel.', 'The message: choose Settings.')}
${shot('unknown-sources.webp', 760, 600, 'Install unknown apps screen, with Downloader marked Not allowed and its switch off.', 'Select Downloader to turn it on.')}
${shot('install-prompt.webp', 992, 415, 'Android’s prompt for Oculo: Do you want to install this app? Buttons: Install, Cancel.', 'Install, then Open.')}
      </div>
    </li>
  </ol>

  <section class="wrap done" id="update">
    <div class="itext">
      <h2>That’s it. Oculo updates itself.</h2>
      <p>When a new version comes out, an ${ui('Update')} section appears at the top of Oculo’s left rail. Choose it, then ${ui('Install update')}. The first time, Android asks to allow Oculo to install apps: turn on ${ui('Oculo')}, as you did for Downloader.</p>
      <p>Oculo no longer needs Downloader. Keep it or uninstall it, as you like.</p>
    </div>
    <figure class="shot">
      <img src="../assets/tv-poster.webp" width="1128" height="636" alt="Oculo’s home screen: the left rail, a search bar and rows of videos." loading="lazy" decoding="async">
      <figcaption>Oculo’s home screen, drawn for this site (the videos are invented).</figcaption>
    </figure>
  </section>

  <section class="wrap more" aria-label="More help">
    <details>
      <summary>Other Android TV (not Google TV)</summary>
      <p>Sony, Philips and other TVs with the older Android TV home, NVIDIA Shield, Xiaomi Mi Box and other boxes: skip step 2. Install Downloader from the Play Store, then do steps 3 and 4.</p>
      <p>If the TV does not offer ${ui('Settings')} at step 4, look in Settings for ${ui('Unknown sources')} or ${ui('Install unknown apps')}, often under ${ui('Device Preferences')} › ${ui('Security &amp; restrictions')}, and turn on Downloader. Names vary between brands.</p>
      <p>Amazon Fire TV with Fire OS: Downloader is in the Amazon Appstore, and the switch is in ${ui('Settings')} › ${ui('My Fire TV')} › ${ui('Developer options')} › ${ui('Install unknown apps')}.</p>
    </details>
    <details>
      <summary>Other ways to install</summary>
      <p>With a USB stick: download the APK on a computer from ${a(REPO + '/releases/latest', 'GitHub Releases')}, copy it to the stick and open it with a file manager on the TV.</p>
      <p>With ADB from a computer: <code>adb install</code> followed by the APK. Details in the ${a(REPO + '#installation', 'installation notes')}.</p>
    </details>
    <details>
      <summary>It doesn’t install?</summary>
      <ul>
        <li>Free some space (${ui('Settings')} › ${ui('System')} › ${ui('Storage')}), then try again.</li>
        <li>Install to the TV’s internal storage, not to a USB drive or an SD card.</li>
        <li>Download it again: in Downloader’s Status window choose ${ui('Delete')}, then type the address again and choose ${ui('Load')}.</li>
        <li>Google Play Protect may warn that it does not know the app, since Oculo is not on Google Play. If it does, choose ${ui('More details')}, then ${ui('Install anyway')}.</li>
        <li>Another Oculo is already there (one you built yourself, for example)? Uninstall it first.</li>
        <li>On Android 5, the current Downloader does not install (it needs Android 6). Use a USB stick or ADB instead.</li>
        <li>Updates never show? If you use a DNS filter, allow <code>github.com</code> and <code>release-assets.githubusercontent.com</code>.</li>
      </ul>
    </details>
    <details>
      <summary>What it runs on</summary>
      <p>Android TV and Google TV, Android 5 and up: TVs from Sony, TCL, Hisense, Philips and others, Chromecast with Google TV, Google TV Streamer, NVIDIA Shield, Android TV boxes, and Fire TV devices with Fire OS.</p>
      <p>Not on phones or tablets, and not on TVs that don’t run Android: Fire TV with Vega OS, Samsung (Tizen), LG (webOS), Roku, Apple TV. ${a(REPO + '/blob/oculo/docs/DEVICE-SUPPORT.md', 'Device support')} has the details.</p>
    </details>
  </section>
</main>

<footer class="wrap foot">
  <span>${c.foot[0]}</span>
  <span>${c.foot[1]}</span>
  <span class="by">${c.by}</span>
</footer>
</body>
</html>
`;
}

// GitHub Pages serves one 404.html for the whole site: English, with absolute paths under /oculo/.
function notFound() {
  const c = COPY.en;
  return `${head({ ...c, title: 'Oculo: page not found', description: c.nf[1] }, 'en', '/oculo/', '<meta name="robots" content="noindex">\n')}
<body>
<div class="room" aria-hidden="true"></div>
<header class="wrap head"><a class="logo" href="/oculo/" aria-label="${c.home}">${logo}</a></header>
<main class="wrap hero">
  <h1>${c.nf[0]}</h1>
  <p class="lead">${c.nf[1]}</p>
  <div class="cta"><a class="btn" href="/oculo/">${c.nf[2]}</a></div>
</main>
</body>
</html>
`;
}

mkdirSync(join(here, 'fr'), { recursive: true });
mkdirSync(join(here, 'install'), { recursive: true });
writeFileSync(join(here, 'index.html'), page('en'));
writeFileSync(join(here, 'fr/index.html'), page('fr'));
writeFileSync(join(here, 'install/index.html'), installPage());
writeFileSync(join(here, '404.html'), notFound());
console.log('Built index.html, fr/index.html, install/index.html, 404.html');
