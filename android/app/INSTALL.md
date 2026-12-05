# Installer et construire CANorama 0.1.1

La version préparée est **0.1.1**, `versionCode=2`, paquet `com.fensoft.c4`.
Une signature de diffusion distincte du mode développement est disponible.
Voir le [bilan de préparation](RELEASE_0.1_REVIEW.md) et la
[notice de confidentialité](PRIVACY.md). Les essais matériels ont été écartés
de cette préparation : cette version reste expérimentale.

## Compatibilité et limites

| Fonction | Périmètre du code | Validation disponible |
| --- | --- | --- |
| Interface Android native | Minimum déclaré Android 6 / API 23, cible API 28 | Émulateur Android 10 / API 29 et tests JVM ; Android 6 non validé physiquement |
| CAN par TCP | Protocole v1 de la passerelle Windows/ESP, port 29500 par défaut | Tests du protocole ; utiliser un réseau de confiance |
| CAN par USB | Hôte USB/OTG ; ESP32-C5 Serial/JTAG natif VID:PID 303A:1001 | Code et tests de transport ; essai Android physique restant |
| Adaptateurs USB série CH340/CP210x | Non pris en charge par le sélecteur actuel | Non compatible dans ce périmètre |
| DBC et associations | CAN classique standard/étendu ; références PSA-RE embarquées | Génération des 77 variantes et comparaison indépendante B5 |
| Radar en superposition | Niveaux en barres, échelles min/max DBC par capteur ; permission de superposition | Tests logiciels ; essais véhicule restants |
| Vidéo CVBS/AUX | Interfaces système spécifiques au QF 7862 | Validation sur cet autoradio restant nécessaire ; pas une compatibilité caméra universelle |
| Synchronisation HTTPS | Serveur et jeton configurés par l'utilisateur ; backend HA optionnel | Tests locaux du backend ; aucune preuve de déploiement HA réel donnée ici |

Le nom multimarque désigne la configuration par DBC et associations. Les références
fournies sont principalement PSA ; aucune compatibilité universelle véhicule n'est
annoncée. Les significations des signaux doivent être validées sur le véhicule cible.
Ne pas utiliser les indications expérimentales pour remplacer les instruments du véhicule.

## Installation d'un APK

1. Utiliser uniquement un APK identifié et sa somme SHA-256 fournie avec la version.
   L'APK de diffusion est `canorama-0.1.1.apk`, accompagné de son fichier `.sha256`.
   Le mode debug produit toujours `c4-vts-simulation.apk`, avec une autre signature.
2. Autoriser ponctuellement l'installation depuis la source choisie dans Android,
   puis installer l'APK. Les noms des écrans varient suivant l'autoradio.
3. Le rôle d'écran d'accueil est facultatif : conserver le lanceur existant tant
   que la configuration et les essais ne sont pas terminés.
4. Dans Réglages → Véhicule et DBC, choisir la référence ; créer les associations
   adaptées avant d'attendre des mesures. Les jauges sans signal affichent un tiret.
5. Dans Réglages → Liaison CAN, choisir TCP ou USB. En TCP, saisir l'adresse de la
   passerelle, pas celle du serveur de synchronisation. Pour un émulateur standard,
   `10.0.2.2` désigne la machine hôte ; ce n'est pas l'adresse d'un autoradio physique.
6. La synchronisation est facultative. Avant de saisir un serveur et un jeton,
   lire les déclenchements automatiques et limites d'effacement dans la notice.

Une future clé de release différente de la clé de développement peut empêcher
la mise à jour directe. Ne pas désinstaller ni effacer les données pour contourner
cela sans avoir décidé quoi conserver : les réglages et files locales seraient perdus.

## Autorisations

| Accès | Utilité | Si refusé ou non accordé |
| --- | --- | --- |
| Internet | TCP CAN et synchronisation HTTPS configurés | Pas de liaison réseau correspondante ; stockage local conservé |
| USB hôte et permission du périphérique | Liaison ESP32-C5 par USB | USB indisponible ; TCP peut être configuré séparément |
| Caméra | Prévisualisation CVBS/AUX compatible | Message d'autorisation nécessaire ; pas de prévisualisation |
| Installation d'applications depuis CANorama | Installer un APK de mise à jour vérifié | Téléchargement possible, installation différée jusqu'à autorisation et confirmation Android |
| Superposition | Popup radar au-dessus des autres applications | Superposition indisponible |
| Modification des réglages système | Luminosité selon les actions associées | Réglage système indisponible ou limité |
| Écran d'accueil HOME | Utilisation facultative comme lanceur | Lancement manuel depuis le lanceur existant |
| Service de premier plan et démarrage | Maintien/reprise des fonctions de fond | Comportement dépendant des restrictions Android et du constructeur |
| Arrêt de processus en arrière-plan | Action de nettoyage d'applications | Résultat limité selon les restrictions Android |

GPS, microphone, contacts et SMS ne sont pas demandés par le manifeste actuel.

## Mises à jour de l'application

Une vérification HTTPS des releases publiques a lieu au lancement, au plus une
fois par 24 heures. Le bouton **Réglages → Applications → Rechercher une mise à jour**
permet une recherche immédiate. Une erreur de recherche automatique reste silencieuse ;
une recherche manuelle explique l'absence de release ou l'erreur réseau.

Si une version plus récente est proposée, choisir **Télécharger** ou **Plus tard**.
Avant de proposer l'installation, CANorama vérifie le SHA-256, la taille, l'identité,
la version et la signature du fichier. Une ancienne version, une autre application
ou une signature différente est refusée. La confirmation finale appartient toujours
à l'installateur Android ; aucune installation silencieuse n'est effectuée.

Sous Android 8 et suivants, autoriser ponctuellement CANorama comme source
d'installation si demandé, puis reprendre l'installation au retour dans l'application.
Une première installation de la version 0.1.1 reste nécessaire pour disposer de
l'updater : l'ancien APK 0.1.0 ne possède pas ce mécanisme. Les builds debug utilisent
une autre clé et ne peuvent pas recevoir les APK publics de diffusion par cet updater.

Les publications sont construites et signées par le
[workflow GitHub Actions](../../.github/workflows/release.yml), avec la clé stockée
uniquement en secrets chiffrés. Voir la [procédure de publication](GITHUB_RELEASES.md).

## Construire depuis les sources sous Windows

Prérequis de la configuration vérifiée : PowerShell 5.1 ou ultérieur, Git,
JDK Temurin 17.0.21.1+2, plateforme SDK **android-29 revision 5**, Build Tools
**35.0.0**, et Platform Tools si un déploiement ADB est souhaité. La cible de
publication reste API 28 ; compiler avec API 29 n'est pas une migration Google Play.
Le JAR SnakeYAML 2.7 et les références figées sont déjà dans les sources.

Installer ces outils séparément ; le dossier local `tools/` n'est pas distribué.
Les installations SDK standard peuvent utiliser :

```powershell
sdkmanager 'platforms;android-29' 'build-tools;35.0.0' 'platform-tools'
$env:JAVA_HOME = 'C:/Android/jdk-17'
$env:ANDROID_SDK_ROOT = 'C:/Android/sdk'
powershell -NoProfile -ExecutionPolicy Bypass -File android/app/build.ps1 -BuildOnly
```

Les chemins d'exemple sont à adapter. Pour une disposition différente des outils :

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File android/app/build.ps1 -BuildOnly `
  -JdkPath 'C:/Android/jdk-17' `
  -AndroidJar 'C:/Android/sdk/platforms/android-29/android.jar' `
  -BuildToolsPath 'C:/Android/sdk/build-tools/35.0.0'
```

L'APK de développement est produit sous `android/app/build/c4-vts-simulation.apk`.
Le nom historique est conservé pour les scripts. Sans `-BuildOnly`, le script
installe et lance l'application sur `emulator-5554` par défaut, ou la cible
explicitement désignée par `C4_DEVICE`. Ne l'omettre que pour un déploiement voulu.

Pour vérifier l'indépendance vis-à-vis des fichiers de compilation existants,
le test suivant crée un dépôt Git local jetable des entrées Android, le clone dans
un dossier avec espace et accent, vérifie les empreintes des dépendances figées puis
compile ce clone avec des outils externes. Il ne modifie pas le dépôt GitHub :

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File android/app/tests/run-clean-build-tests.ps1 `
  -JdkPath 'C:/Android/jdk-17' `
  -AndroidJar 'C:/Android/sdk/platforms/android-29/android.jar' `
  -BuildToolsPath 'C:/Android/sdk/build-tools/35.0.0'
```

Ce contrôle valide une compilation depuis un clone propre avec les outils indiqués,
pas une égalité bit à bit des APK : le test génère notamment une nouvelle clé debug.
La construction vérifiée ici ne nécessite ni Gradle ni Android Studio.

## Numéros de version

La version affichée est `versionName`, actuellement `0.1.1`. Le numéro interne
`versionCode`, actuellement `2`, doit augmenter strictement pour chaque nouvelle
version distribuée sous le même paquet et la même clé, y compris un correctif.
Par exemple : `0.1.2` → `3`, `0.2.0` → `4`. Ne pas réutiliser un code déjà diffusé.

## Signature de diffusion

La clé durable est stockée hors du dépôt et de Dropbox, dans
`%LOCALAPPDATA%/CANorama/signing/canorama-release.p12`. Son mot de passe aléatoire
est protégé par Windows DPAPI dans `password.dpapi`, accessible au compte Windows
courant ; le dossier est limité à ce compte et SYSTEM. Les mots de passe passent
aux outils Java par variables d'environnement temporaires, sans valeur en argument.

Pour une première identité sur un nouveau projet uniquement :

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File android/app/initialize-release-signing.ps1
```

Ce script refuse d'écraser une identité existante. Pour reconstruire avec la clé
déjà créée, ne pas relancer l'initialisation :

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File android/app/build.ps1 -Release -BuildOnly
```

Le mode release vérifie l'accès à la clé avant compilation, signe en v1/v2/v3,
vérifie l'APK et produit `build/canorama-0.1.1.apk.sha256`. Il n'installe jamais
l'APK automatiquement, même si `-BuildOnly` est omis. Ne pas installer cette version
par-dessus un debug avec une autre signature en effaçant les données sans préparation.

Pour restaurer une identité gérée ailleurs, fournir `CANORAMA_KEYSTORE`,
`CANORAMA_KEY_ALIAS` et les secrets via `CANORAMA_STORE_PASSWORD` /
`CANORAMA_KEY_PASSWORD`, ou `CANORAMA_PASSWORD_FILE` chiffré pour le compte Windows.
Une clé PKCS12 utilise le même mot de passe pour le stockage et la clé privée.
Ne jamais placer ces valeurs dans le dépôt, un ticket ou une commande enregistrée.

### Sauvegarde de la clé

La sauvegarde hors PC reste à effectuer par le propriétaire. Garder une copie
protégée du fichier PKCS12 et conserver son mot de passe dans un gestionnaire de
mots de passe ou un autre support sécurisé indépendant. Copier seulement
`password.dpapi` sur une autre machine ne constitue pas une sauvegarde portable.
Pour transférer manuellement le mot de passe au gestionnaire sans l'afficher dans
la console, depuis une session Windows privée :

```powershell
. ./android/app/release-signing.ps1
$configuration = Get-CanoramaSigningConfiguration
Invoke-CanoramaSigningEnvironment $configuration {
    Set-Clipboard -Value $env:CANORAMA_SIGN_STORE_PASSWORD
}
# Coller dans le gestionnaire de mots de passe, puis vider le presse-papiers.
Set-Clipboard -Value ''
```

Cette étape n'est pas exécutée automatiquement. Vérifier la restauration de la
copie et du mot de passe avant de compter sur cette sauvegarde. Sans la même clé,
les futures mises à jour directes du paquet existant peuvent devenir impossibles.
