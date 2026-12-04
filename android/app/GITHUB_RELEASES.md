# Construction et publication GitHub

Le dépôt cible est `fensoft/CANorama`. La clé privée ne doit apparaître ni dans
les fichiers Git, ni dans l'historique, ni dans les assets d'une release.

## Configuration initiale des secrets

Trois secrets Actions de dépôt sont utilisés :

- `ANDROID_KEYSTORE_BASE64` : le keystore PKCS12 encodé en base64 ;
- `ANDROID_KEYSTORE_PASSWORD` : son mot de passe ;
- `ANDROID_KEY_ALIAS` : l'alias de signature.

Le script suivant utilise la clé locale déjà gérée par CANorama et transmet les
valeurs à la CLI officielle par stdin, sans valeur en argument ni fichier temporaire :

```powershell
gh auth login --hostname github.com --git-protocol https --web --scopes repo,workflow
powershell -NoProfile -ExecutionPolicy Bypass -File android/app/configure-github-signing.ps1
```

`-GhPath` permet de désigner une installation portable. Le script est limité au
dépôt de ce projet. Il vérifie ensuite uniquement les noms des secrets, jamais
leur contenu. GitHub chiffre les secrets au stockage ; le job de signature les
reçoit temporairement pour produire les APK. Ne pas les remplacer par des variables
GitHub ordinaires ni les fournir aux workflows d'une pull request non approuvée.

La copie locale et sa sauvegarde hors PC restent utiles pour conserver l'identité
de signature et reconstruire sans dépendre de GitHub.

## Publier une version

1. Augmenter `versionCode` et `versionName` dans le manifeste, puis écrire
   `android/app/RELEASE_NOTES_<version>.md`.
   Dans ces notes, utiliser des liens GitHub complets vers les documents : la page
   de release ne résout pas les liens relatifs depuis le dossier Android.
2. Exécuter les contrôles appropriés, examiner les sources et vérifier qu'aucun
   secret ou fichier utilisateur n'est indexé.
3. Créer le commit et pousser `main`. Attendre la validation hébergée, qui vérifie
   les contrats et compile l'application sans clé de diffusion ni publication.
4. Après validation, créer et pousser le tag `v<versionName>` sur ce commit.
   Le [workflow](../../.github/workflows/release.yml) revalide le contrat de version,
   l'updater et les métadonnées, puis compile sans clé de diffusion.
5. Après validation, un job distinct reconstruit avec le keystore temporaire,
   vérifie le certificat attendu et prépare APK, SHA-256 et `update.json`.
6. La release reste en brouillon pendant l'envoi des trois assets. Elle devient
   publique et « latest » seulement après leur contrôle.

Les publications sont sérialisées globalement pour éviter qu'un ancien tag finisse
après un nouveau et fasse régresser « latest ». Une release déjà publiée n'est pas
écrasée : préparer une nouvelle version. Un brouillon interrompu peut être repris.
Un lancement manuel sur une branche effectue seulement la validation. Pour publier,
il doit sélectionner le tag correspondant au manifeste.

## Contrat de mise à jour

L'application lit `releases/latest/download/update.json`. Ce fichier contient
version, code interne, paquet, Android minimal, URL APK, taille et SHA-256 issus
des octets réellement signés. Les URL restent dans les releases de ce dépôt ;
les redirections HTTPS sont limitées aux hôtes d'assets GitHub autorisés.

La signature de l'APK doit aussi correspondre à celle de l'application installée.
La seule modification d'un fichier JSON ou d'un checksum ne permet donc pas
d'installer une application signée autrement. Android conserve sa propre validation
et sa confirmation d'installation.
