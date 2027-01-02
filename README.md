# Halte

Une pause avant les apps qui te mangent ton temps.

Halte est une app Android open source de bien-être numérique. Tu choisis les apps que tu ouvres par réflexe (Instagram, TikTok, YouTube…) et, pour chacune, ce qui se passe quand tu les lances :

- **une pause**, avec un défi au choix : respirer, secouer le téléphone, retenir une suite de cases ou écrire une chose bien de ta journée. Si tu en coches plusieurs, Halte en tire un au hasard ;
- **une question** (« Pourquoi tu ouvres Instagram, là ? »), en réponse libre ou à choix ;
- **une confirmation** : « Es-tu sûr de vouloir ouvrir Instagram ? C'est la 4e fois que tu essaies aujourd'hui. Tu y as déjà passé 52 min. » ;
- **une durée** : « Tu y vas pour combien de temps ? » de 2 à 15 min, ou jusqu'à 2 h pour les apps à vidéos longues comme YouTube, et Halte revient à la fin ;
- **une interruption** à la fin du temps choisi, ou toutes les N minutes, avec une idée de quoi faire plutôt, piochée au hasard dans ta liste ;
- **le blocage de Reels, Shorts ou Spotlight**, icône comprise, en gardant le reste de l'app (en option, voir plus bas) ;
- **Instagram sans suggestions** : le fil suggéré et Explorer sont masqués, et un bouton ouvre le fil des comptes que tu suis (en option) ;
- **tes apps à la place** : pendant la pause, Halte te propose celles que tu as choisies (un livre, de la musique…) ;
- **une limite par jour et par app**, des **heures de repos** et des **sessions focus** pendant lesquelles tes apps restent fermées ;
- **des règles qui tiennent** : mettre une app en pause, la retirer ou l'alléger demande une minute d'attente, et le mode strict l'interdit pendant 1 à 21 jours ;
- **des raccourcis** vers la partie utile de l'app, par exemple tes messages Instagram, sans passer par le fil.

L'accueil montre où tu en es de ton objectif du jour et ta série de jours réussis. Les stats couvrent le jour, la semaine, le mois et l'année : temps passé, ouvertures évitées, détail par app, heure à risque et raisons que tu donnes le plus souvent. Android oublie ses propres données après quelques jours : l'historique long se construit donc à partir de l'installation.

Tout reste sur le téléphone. Halte n'a pas accès à Internet.

## Installer

Télécharge le dernier `halte-x.y.z.apk` dans [Releases](../../releases), ouvre-le sur ton téléphone, puis dans Halte :

1. **Active le service d'accessibilité « Halte ».** C'est ce qui permet de voir qu'une app s'ouvre. Sur Android 13 et plus, si le réglage est grisé (« paramètre restreint ») : Infos de l'appli, menu en haut à droite, *Autoriser les paramètres restreints*, puis réessaie.
2. *(Optionnel)* **Autorise l'accès aux données d'utilisation** pour voir le temps passé par app.
3. Sur certains téléphones (Xiaomi, Samsung, Huawei…), désactive l'optimisation de batterie pour Halte, sinon le système peut couper le service.

### Mettre à jour

Pas besoin de désinstaller : dans Halte, *Réglages du téléphone* > *Télécharger la dernière version*, ouvre le fichier et touche « Mettre à jour ». Les réglages et les stats sont gardés.

## Ce que fait le service d'accessibilité

Par défaut, il écoute un seul type d'événement : « une nouvelle fenêtre est au premier plan », avec le nom de l'app. Il ne regarde pas ce qui est affiché.

Si tu actives le blocage de Reels, Shorts ou Spotlight pour une app, et seulement après ton accord, il regarde en plus l'écran de cette app pendant qu'elle est ouverte, pour y repérer le lecteur de vidéos courtes. Avec « Seulement mes abonnements », il repère aussi le fil suggéré d'Instagram pour le couvrir, et touche le menu d'Instagram à ta place quand tu demandes tes abonnements. Il cherche quelques éléments par leur nom et leur taille, ne regarde que des intitulés de boutons et de champs, et n'enregistre rien. Une mise à jour de l'app peut casser cette détection : rien n'est alors plus masqué, et l'app marche normalement.

Rien n'est envoyé nulle part. Voir [`LaunchWatcherService.kt`](app/src/main/java/app/halte/service/LaunchWatcherService.kt).

## Développer

```
./gradlew assembleDebug
adb install app/build/outputs/apk/debug/app-debug.apk
```

Le build debug a l'identifiant `io.github.pbschnedr.halte.debug` : il s'installe à côté de la version release.

Structure :

- `service/LaunchWatcherService` détecte l'app au premier plan et lance l'écran de friction.
- `service/OpenSessions` : après « Ouvrir quand même », l'app reste ouverte tant qu'on n'en sort pas ; la rouvrir redéclenche la pause.
- `friction/` : pause et défis, question, confirmation, durée, et interruption en cours d'usage.
- `shorts/` : reconnaissance des vidéos courtes, et masquage de parties d'une app. `shortcuts/` : raccourcis par app.
- `data/` : Room (règles par app, tentatives, historique d'usage, objectif) et lecture du temps d'écran.
- `ui/` : Jetpack Compose. Le thème est dans `ui/theme/Theme.kt`.

## Publier une version

```
git tag v0.2.0
git push origin v0.2.0
```

Le workflow [`release.yml`](.github/workflows/release.yml) construit l'APK signé et le publie dans une Release. La signature vient de quatre secrets du dépôt (`ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD`). Il faut toujours signer avec la même clé, sinon les mises à jour ne s'installent pas par-dessus.

## Licence

[MIT](LICENSE). Polices Outfit et Bricolage Grotesque sous [SIL Open Font License](https://openfontlicense.org).
