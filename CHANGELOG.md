# Oculo — notes de version

Shown by the in-app updater (« Update available » panel) and used as the GitHub Release notes by
`scripts/publish-release.sh`. One section per version, `## MAJOR.MINOR.PATCH`, then short user-facing bullets
(`- `), in French. Newest first. Everything outside the bullets (this paragraph, sub-headings) is ignored.

## 0.18.0

- Basé sur SmartTube 32.99 (version stable) : le moteur de lecture suit les derniers changements de YouTube, avec de meilleures reprises après une erreur.
- Directs : ils passent par le nouveau protocole de YouTube, comme les autres vidéos. Reculer fonctionne sur les directs où YouTube le permet ; sur ceux où la chaîne l'a désactivé, ce n'est plus possible pour l'instant et la lecture revient au direct.

## 0.17.0

- Nouvelle barre du lecteur, sur une seule rangée sous la barre de progression, comme dans l'app YouTube : la chaîne, « Description » et « S'abonner » à gauche ; précédente, lecture / pause et suivante au centre ; j'aime, je n'aime pas, commentaires, enregistrer, sous-titres et la roue à droite.
- Quand la barre apparaît, le focus est sur lecture / pause. Haut : la barre de progression ; bas : les suggestions. Gauche / droite, barre cachée, avance et recule comme avant.
- Le bouton qui a le focus devient un disque blanc, avec son nom (ou le nombre de j'aime) dessous.
- La roue ouvre « Réglages et plus » : qualité, vitesse, mode de lecture, minuterie de sommeil, lecture en arrière-plan, écran éteint, recherche, statistiques vidéo, et tout bouton retiré de la barre.
- Réglages › Lecture › Boutons du lecteur : choisis ce qui reste sur la barre, par groupe (12 au plus), avec « Rétablir par défaut ».

## 0.16.0

- L'IA a sa propre section dans les Réglages : Réglages › IA regroupe la clé, la recherche intelligente et la reconnaissance vocale, avec une courte explication.
- Quatre services au choix : Gemini, OpenAI, Anthropic et OpenRouter (une seule clé pour les modèles de plusieurs compagnies). La télé te demande le service avant d'afficher le code QR, et la page du téléphone te prévient si la clé collée semble venir d'un autre service.
- Une seule clé fait tout par défaut. « Une autre clé pour la voix » ajoute une deuxième clé, seulement pour le micro de la recherche.
- Anthropic n'entend pas la voix : avec une clé Anthropic seule, le micro reste sur la reconnaissance d'Android, et les Réglages le disent clairement en offrant d'ajouter une clé pour la voix.
- Ta clé Gemini de la version 0.15.0 est gardée telle quelle, rien à refaire.

## 0.15.0

- Clé d'IA (facultatif) : ajoute ta propre clé Gemini depuis ton téléphone (Réglages › Système › Clé d'IA, code QR), gardée chiffrée sur la télé. Les appels sont facturés à ton compte Google ; l'offre gratuite suffit d'habitude. Gemini aujourd'hui ; Anthropic et OpenAI sont prévus.
- Recherche intelligente : demande en phrases, comme « trouve-moi la bande-annonce du dernier film de l'acteur principal d'Indiana Jones ». Oculo affiche ce qu'il a compris, et « Chercher les mots exacts » reste à un clic.
- Recherche vocale par Gemini avec une clé : plus précise ; si Gemini ne répond pas, la reconnaissance d'Android prend le relais.
- Sans clé, rien ne change.

## 0.14.2

- Mise à jour dans l'app : l'écran final « App installed. » affiche maintenant « Oculo » au lieu d'un long nom technique.

## 0.14.1

- Basé sur SmartTube 32.85 : corrections du lecteur (reprise après erreur, vidéo qui recommençait à zéro, directs…).
- Nouveau raccourci : la flèche du haut passe au chapitre suivant pendant une vidéo (Réglages › Télécommande et appareils › Raccourcis des boutons, mode avancé).

## 0.14.0

- Écran de pause : après quelques secondes en pause, le titre, la chaîne, le temps restant et l'heure de fin sur l'image figée.
- « Ajouter à Regarder plus tard » est maintenant le premier choix du menu d'une vidéo (appui long), avec une confirmation.
- La barre de lecture est découpée en chapitres, et les segments SponsorBlock s'y affichent en même temps.
- Le nom du chapitre en cours s'affiche à côté du temps quand les commandes sont à l'écran.

## 0.13.0

- Pastille « nouveau » sur chaque vidéo d'Abonnements publiée depuis ta dernière visite.
- Masquer les vidéos vues dans Abonnements, en un geste (réglage et menu de la vidéo).
- Minuterie de sommeil dans le panneau du lecteur : 15, 30, 45, 60, 90 min ou fin de la vidéo.
- Écran de veille Oculo : heure, date et miniatures de tes vidéos.
- Depuis 0.9.0 : numéros de version Oculo, typographie revue, nouveaux Réglages et panneau Oculo partout.
