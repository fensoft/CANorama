# CANorama : primitives distantes — POC 0.7

APK séparé `com.fensoft.canoramapoc`, sans modification de CANorama ni accès CAN.
Toutes les valeurs sont **simulées**. Quatre primitives : `rect`, `text`, `line`,
`arc`. L'émetteur de ce POC joue le rôle du futur moteur de présentation CANorama.

## Architecture actuelle : demander une UI, pas étirer une image

1. Le helper mesure la zone utile fournie par Android Auto.
2. Il envoie ses dimensions à l'émetteur, avec un identifiant de demande.
3. **L'émetteur calcule une nouvelle disposition** et renvoie une scène complète
   exactement dans ces dimensions. Le helper ne choisit plus entre deux modèles
   prédéfinis pour les nouvelles scènes.
4. Les valeurs continuent ensuite à arriver sous forme de petits patchs.
5. À chaque changement de taille : nouvelle demande et nouvelle scène, sans
   réinitialiser la simulation ou l'état Pause/Reprise.

Le Canvas peut rester à 1024 × 520 en mode partagé alors que la zone visible
devient `Rect(336,100–1002,508)`, soit **666 × 408**. C'est cette dernière taille
qui est demandée ; son décalage reste local et s'applique aussi aux clics.

Les dimensions sont dédoublonnées ; les changements rapides sont regroupés sur
120 ms. Android Auto a priorité sur l'aperçu du téléphone. Lorsqu'il est masqué,
l'aperçu téléphone peut reprendre la priorité. Une reconnexion TCP réexpédie la
dernière demande. Les réponses aux anciennes demandes et les clics d'anciennes UI
sont ignorés. Les boutons sont temporairement inactifs en attendant la nouvelle UI.

**Aucun étirement indépendant des axes** : une ancienne scène encore visible
pendant la négociation reste proportionnelle, avec des marges si nécessaire.
Une scène reçue aux dimensions exactes remplit la zone et conserve ses cercles.

## Essayer

1. Installer le même APK sur l'émetteur (autoradio ou émulateur) et le téléphone.
2. Sur l'émetteur, choisir **Émettre**. Son IP locale est affichée.
3. Sur le téléphone, saisir cette IP et choisir **Recevoir**. Réseau local de
   confiance joignable entre les appareils, TCP **29731**.
4. Ouvrir **CANorama POC** dans Android Auto. Le titre affiche `0.7` et les
   dimensions de la scène produite, par exemple `666x408`.
5. Basculer plein écran/partagé : les journaux du helper indiquent `Demande UI`,
   ceux de l'émetteur `UI fournie`. Les identifiants doivent correspondre.

Le bouton **Démo locale** teste le même générateur dans le processus local ;
ce mode n'est pas une preuve de transport. **Arrêter** ferme le moteur et les
sockets. Fermer seulement l'activité laisse le service de test actif.

Trois boutons dessinés : **Pause/Reprise**, **Reset** (redémarrer l'animation),
**+ Reset / − Reset** (ajouter/retirer Reset dans la barre native). La barre native
reste pilotable par le protocole. Les clics hors bouton n'ont aucun effet.

En liaison perdue, l'affichage est marqué périmé et les interactions sont ignorées.
Un seul récepteur réseau à la fois. Pas d'authentification/chiffrement dans ce POC.
Pas de flux d'images entre l'émetteur et le téléphone.

## Protocole

TCP bidirectionnel, JSON UTF-8 terminé par une nouvelle ligne, `v:1`.
Maximum 64 primitives, 16 384 caractères par paquet. Dimensions : 64 à 4096 pixels
par axe. Les objets sont dessinés dans leur ordre d'arrivée dans la scène.

Demande du helper :

```json
{"v":1,"op":"viewport","id":12,"width":666,"height":408}
```

Réponse de l'émetteur : nouvelle scène complète, `seq` réinitialisé à zéro :

```json
{"v":1,"op":"scene","seq":0,"viewportId":12,"width":666,"height":408,"actions":[{"id":"pause","title":"Pause"}],"items":[{"id":"label","type":"text","x":20,"y":30,"size":22,"text":"Bonjour","color":"#FFFFFF"}]}
```

Puis les propriétés modifiées seulement :

```json
{"v":1,"op":"patch","seq":1,"viewportId":12,"items":[{"id":"label","text":"82 °C"}]}
```

`seq` progresse de 1 à l'intérieur d'une scène. `viewportId` accompagne chaque
réponse et chaque action. Un lot est entièrement validé avant d'être publié.
Une séquence interrompue, un ID absent ou un paquet invalide ferme la réception
puis provoque une reconnexion. Pas de création/suppression d'objet par patch.
Les deux appareils doivent être mis à jour ensemble pour tester la version 0.7.

### Primitives

- `rect` : `x,y,w,h,color`. Ajouter `action` pour une zone cliquable.
- `text` : `x,y,size,text,color` ; y est la ligne de base, police monospace.
- `line` : `x,y,x2,y2,stroke,color`.
- `arc` : `x,y,w,h,start,sweep,stroke,color` ; angles selon Android Canvas.

Le dernier rectangle cliquable dessiné gagne en cas de superposition. Un glissement
dans l'aperçu du téléphone n'est pas traité comme un clic.

Retour d'action :

```json
{"v":1,"op":"action","id":"pause","source":"surface","viewportId":12}
```

Origines : `surface`, `toolbar`, `phonebar`, `widget`. L'émetteur décide de l'effet
et renvoie le nouvel état. La démo reconnaît `pause`, `reset`, `more`.

### Barre native

`actions` dans une scène ou un patch remplace la liste des boutons distants. Un
tableau vide retire ces boutons ; son absence dans un patch conserve la liste.
Un paquet dédié est aussi accepté, dans la même séquence :

```json
{"v":1,"op":"actions","seq":2,"viewportId":12,"items":[{"id":"pause","title":"Reprendre"}]}
```

Maximum 3 boutons distants plus l'icône fixe : 4 actions Android Auto. ID unique
`[A-Za-z0-9_.-]{1,48}`, titre non vide de 32 caractères maximum. L'hôte contrôle
position et présentation des boutons natifs ; ils ne sont pas déplaçables librement
au milieu de la scène. Les boutons dessinés restent libres.

## Android Auto et Waze

Le helper utilise expérimentalement un modèle de navigation pour accéder à sa
surface, mais ne fournit pas de navigation. Son admission sans Play dépend de
l'hôte ; ce POC n'inclut ni root ni contournement de validation.
[Test officiel](https://developer.android.com/training/cars/testing#allow-unknown-sources),
[surfaces](https://developer.android.com/training/cars/apps/library/draw-maps).

Une UI adaptative ne permet **pas** de réserver un tiers à côté de Waze :
l'attribution des panneaux reste une décision d'Android Auto. Le même APK fournit
aussi le widget mobile expérimental **CANorama compact (POC)**, à essayer dans
le sélecteur de widgets Android Auto s'il est disponible. La coexistence avec
Waze et la taille de ce widget ne sont pas garanties.
[Annonce officielle des widgets](https://developer.android.com/blog/posts/whats-new-in-android-for-cars-unifying-platforms-and-unlocking-premium-experiences).

Le widget est rafraîchi une fois par seconde quand le service tourne. Pour le
tester sur l'accueil du téléphone, lancer d'abord Démo ou Recevoir, puis ajouter
le widget avec le sélecteur système. Il ne constitue pas une seconde application.

Après remplacement d'un APK, l'hôte peut retenir une ancienne surface. Vérifier
le titre `0.7` ; si nécessaire reconnecter la projection Android Auto. Les essais
matériels sont distincts des vérifications automatiques ci-dessous.

## Construire / déployer / vérifier

JDK 17, Gradle 8.9, SDK plateforme 35. Les chemins locaux par défaut sont dans
`tools/` à la racine du dépôt. Le cache Gradle reste hors Dropbox, dans le dossier
temporaire. Le paquet et la clé debug sont distincts de CANorama ; cible Android
28 pour ce prototype privé, minimum Android 6. Aucun déploiement automatique.

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File android/remote-primitives-poc/build.ps1
# Ou préciser -SdkPath, -JdkPath, -GradlePath.
tools/platform-tools/adb.exe devices -l
powershell -NoProfile -ExecutionPolicy Bypass -File android/remote-primitives-poc/install.ps1 -Device SERIAL_EXPLICITE
tools/platform-tools/adb.exe -s emulator-5554 shell am instrument -w com.fensoft.canoramapoc/.PocInstrumentation
```

APK : [helper-debug.apk](helper/build/outputs/apk/debug/helper-debug.apk).
Le contrôle teste la négociation plein écran/2⁄3/1⁄3/plein écran en vrai TCP,
les dimensions et cercles, les boutons, les réponses/actions obsolètes, le maintien
de la pause, le regroupement des redimensionnements et la priorité Android Auto.
Il teste aussi le widget, mais pas son admission dans le sélecteur Android Auto.

### Liaison de test via le PC

```powershell
tools/platform-tools/adb.exe -s emulator-5554 shell am start -n com.fensoft.canoramapoc/.MainActivity --es mode server
tools/platform-tools/adb.exe -s emulator-5554 forward tcp:29731 tcp:29731
tools/platform-tools/adb.exe -s SERIAL_TELEPHONE reverse tcp:29731 tcp:29731
tools/platform-tools/adb.exe -s SERIAL_TELEPHONE shell am start -n com.fensoft.canoramapoc/.MainActivity --es mode client --es host 127.0.0.1
```

Nettoyage des seuls tunnels du test :

```powershell
tools/platform-tools/adb.exe -s SERIAL_TELEPHONE reverse --remove tcp:29731
tools/platform-tools/adb.exe -s emulator-5554 forward --remove tcp:29731
```
