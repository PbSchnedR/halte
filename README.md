# Halte

Une pause avant les apps qui te mangent ton temps.

Halte est une app Android open source de bien-être numérique. Tu choisis les apps que tu ouvres par réflexe (Instagram, TikTok, YouTube…) et, pour chacune, ce qui se passe quand tu les lances :

- **une pause** de quelques secondes, avec un minuteur à attendre ;
- **une question** (« Pourquoi tu ouvres Instagram, là ? »), en réponse libre ou à choix ;
- **une confirmation** : « Es-tu sûr de vouloir ouvrir Instagram ? C'est la 4e fois que tu essaies aujourd'hui. Tu y as déjà passé 52 min. » ;
- **une interruption** toutes les N minutes si tu y restes, avec une idée de quoi faire plutôt, piochée au hasard dans ta liste.

L'écran d'accueil montre combien de fois tu as renoncé dans la journée. Les stats montrent ta semaine jour par jour, le détail par app, le temps passé et les raisons que tu donnes le plus souvent.

Tout reste sur le téléphone. Halte n'a pas accès à Internet.

## Installer

Télécharge le dernier `halte-x.y.z.apk` dans [Releases](../../releases), ouvre-le sur ton téléphone, puis dans Halte :

1. **Active le service d'accessibilité « Halte ».** C'est ce qui permet de voir qu'une app s'ouvre. Sur Android 13 et plus, si le réglage est grisé (« paramètre restreint ») : Infos de l'appli, menu en haut à droite, *Autoriser les paramètres restreints*, puis réessaie.
2. *(Optionnel)* **Autorise l'accès aux données d'utilisation** pour voir le temps passé par app.
3. Sur certains téléphones (Xiaomi, Samsung, Huawei…), désactive l'optimisation de batterie pour Halte, sinon le système peut couper le service.

### Mettre à jour

Pas besoin de désinstaller : dans Halte, *Réglages du téléphone* > *Télécharger la dernière version*, ouvre le fichier et touche « Mettre à jour ». Les réglages et les stats sont gardés.

## Ce que fait le service d'accessibilité

Il écoute un seul type d'événement : « une nouvelle fenêtre est au premier plan », avec le nom de l'app. Il ne lit pas le contenu des écrans (`canRetrieveWindowContent="false"`) et n'envoie rien nulle part. Voir [`LaunchWatcherService.kt`](app/src/main/java/app/halte/service/LaunchWatcherService.kt).

## Développer

```
./gradlew assembleDebug
adb install app/build/outputs/apk/debug/app-debug.apk
```

Le build debug a l'identifiant `io.github.pbschnedr.halte.debug` : il s'installe à côté de la version release.

Structure :

- `service/LaunchWatcherService` détecte l'app au premier plan et lance l'écran de friction.
- `service/OpenSessions` : après « Ouvrir quand même », l'app reste ouverte tant qu'on n'en sort pas ; la rouvrir redéclenche la pause.
- `friction/FrictionActivity` : pause, question, confirmation, et interruption en cours d'usage.
- `data/` : Room (règles par app, historique des tentatives) et lecture du temps d'écran.
- `ui/` : Jetpack Compose. Le thème est dans `ui/theme/Theme.kt`.

## Publier une version

```
git tag v0.2.0
git push origin v0.2.0
```

Le workflow [`release.yml`](.github/workflows/release.yml) construit l'APK signé et le publie dans une Release. La signature vient de quatre secrets du dépôt (`ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD`). Il faut toujours signer avec la même clé, sinon les mises à jour ne s'installent pas par-dessus.

## Licence

[MIT](LICENSE). Police Outfit sous [SIL Open Font License](https://openfontlicense.org).
