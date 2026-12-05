# CANorama Android

Application Android native de tableau de bord et d'associations de signaux CAN.
Android 6 minimum déclaré ; version expérimentale 0.1. Voir le
[bilan de préparation](RELEASE_0.1_REVIEW.md) pour les données manipulées, les
contrôles exécutés et les essais matériels explicitement écartés.

Version préparée : **0.1.1**, code interne **2**. Consulter le
[guide d'installation et de compilation](INSTALL.md), la
[notice de confidentialité](PRIVACY.md) et les
[licences et provenances](LICENSING.md). Le code original est sous
[licence MIT](../../LICENSE) ; les composants tiers gardent leurs propres licences.

La synchronisation reste inactive tant qu'une adresse HTTPS et un jeton n'ont pas
été renseignés. Les valeurs déjà configurées lors d'une mise à jour sont conservées.
Les sauvegardes Android Auto Backup sont désactivées. Le script de compilation
propose un mode debug et un mode de diffusion signé séparément (`-Release`).
Les captures et leurs lots en attente peuvent être supprimés ou annulés depuis
le logger. L'envoi automatique après configuration du serveur est conservé.

## Recherche et dernières valeurs CAN

Dans **CAN logger**, le champ de recherche filtre les captures du bus sélectionné
par ID hexadécimal/décimal, octets avec ou sans espaces et noms de messages/signaux
DBC, sans distinction de casse ni d’accents. Plusieurs mots affinent la recherche.
Sans DBC, la recherche brute reste disponible.

Le bouton **Log / Dernières valeurs** bascule entre les 100 dernières entrées
et la dernière trame enregistrée par ID et type CAN (standard/étendu), sans
doublons, y compris les ID peu fréquents sortis du log. Les marqueurs restent
dans le log uniquement. Ce filtre ne modifie ni les captures ni leurs exports.
Recherche et changement de mode restent utilisables sur l’instantané en pause.
Les deux vues dépendent des trames enregistrées : démarrer une capture pour
les alimenter. La recherche et le mode sont conservés à la recréation de l’activité.

Vérifications : `tests/run-dbc-signals-tests.ps1` et, après compilation et
installation de l’APK courant sur l’émulateur, `tests/run-can-monitor-tests.ps1`.
Ce dernier utilise une base de données de test isolée.

## Réglages par catégorie (2026-12-04)

Les réglages utilisent une barre de catégories à gauche : Liaison CAN, Véhicule
et DBC, Apparence, Overlay, Synchronisation, Autorisations et Applications. Le contenu
défile indépendamment à droite ; chaque catégorie conserve sa position, y compris
après une action, un chargement DBC ou une recréation de l'activité. Les boutons
partagent le même style sombre, leur retour tactile et leurs libellés accessibles.
Les raccourcis du bas restent modifiables depuis cet écran.

Test sur l'émulateur connecté au CAN Windows :
`powershell -NoProfile -ExecutionPolicy Bypass -File android/app/tests/run-settings-ui-tests.ps1`.
Le test vérifie les catégories, le test KEY flottant sans retour en haut, les positions
par catégorie, l'ajout/suppression de raccourcis et la recréation de l'activité.

## Mesures par associations DBC

La génération automatique de vitesse, régime, température moteur, consommation
et climatisation est supprimée, ainsi que la démo radar. Au démarrage, les mesures
sont indisponibles et les jauges affichent un tiret jusqu'au premier signal associé.
Une déconnexion CAN ou un changement de référence DBC les invalide.

Dans **Association → Rechercher / Apprendre → Fonction cible**, choisir
**SET Vitesse (km/h)**, **SET Régime moteur (tr/min)**,
**SET Température moteur (°C)**, **SET Consommation (L/100 km)**,
**SET Consommation moyenne (L/100 km)** ou **SET Climatisation (°C)**.
Les valeurs physiques décodées sont transmises sans conversion d'unité implicite.
Les cibles **SET Contact**, **SET Marche arrière** et **SET Défaut moteur**
interprètent zéro comme faux et toute valeur non nulle comme vrai.
Les cibles volume, luminosité et les six niveaux radar en barres restent disponibles.

La consommation moyenne associée alimente directement sa jauge. À défaut,
elle est calculée à partir du trajet lorsque vitesse et consommation sont connues.
Un trajet démarre après réception du contact actif et d'un régime supérieur à
500 tr/min. Son intégration attend la vitesse et la consommation ; un contact
inconnu après déconnexion ne vaut pas une coupure de contact reçue.

## Liaison CAN externe (2026-12-03)

Dans Réglages → Liaison CAN ESP / Windows, choisir TCP (adresse IP Windows,
port 29500 par défaut) ou USB ESP32-C5 natif. Le sélecteur USB liste uniquement
les périphériques Espressif Serial/JTAG CDC-ACM (303A:1001), pas les adaptateurs
CH340/CP210x. Brancher en mode hôte USB/OTG et accepter la permission Android,
puis Connecter. La liaison appartient au service de premier plan et continue
quand l’activité se ferme. Déconnecter ferme la session ; une liaison souhaitée
se reconnecte avec délais de 1 à 30 secondes, ping toutes les 5 secondes et
détection de silence après 15 secondes. Le firmware remet les quatre sorties
KEY à zéro quand la liaison se ferme. **Tester les sorties KEY** ouvre un panneau
flottant déplaçable (autorisation de superposition Android requise). Cocher KEY 1
à 4 permet de tester une sortie ou une combinaison : **Tester** lance le compte
à rebours **3–2–1**, puis une impulsion de **0,5 seconde**. La passerelle assure
le relâchement, indépendamment du délai de son accusé Android. Le panneau reste
visible au-dessus des autres applications. Retoucher pendant le compte à rebours
l’annule ; fermer le panneau ou changer de liaison annule un test non envoyé.
**Libérer les KEY** demande explicitement le masque zéro. Les tâches annulées ou
expirées sont vérifiées dans le verrou d’écriture et ne peuvent pas repartir plus
tard ni sur une nouvelle session. Ce panneau temporaire n’est pas sauvegardé.

Le firmware ESP / serveur Windows doit annoncer **`key_pulse: true`**. Une ancienne
version est signalée sans repli vers des sorties maintenues : mettre à jour la
passerelle pour le test temporisé. Les commandes manuelles `keys` restent
disponibles pour les autres usages. Un masque déjà maintenu ou une impulsion en
cours doit être libéré avant un nouveau test.

La génération CAN locale Android est retirée. Avant le handshake seulement,
les bannières ROM USB sont ignorées ;
hello est retenté sans rouvrir le port pendant le démarrage (limite 15 secondes).
Les mesures véhicule proviennent des associations DBC. L'état ESP reflète le transport.
L'interface web Android et son serveur HTTP ont été retirés : aucun port 8888
n'est ouvert par l'application. La composition et l'envoi de trames depuis une
interface web sont gérés côté ESP / Windows. La liaison CAN USB/TCP et la
synchronisation HTTPS Android sont conservées.

Le curseur boot/séquence est persisté après consommation, avant l’accusé
received. Les reconnexions dédupliquent et rattrapent le tampon disponible ;
les lacunes sont signalées. Les dates proviennent de l’ancre source reçue avant
le rattrapage. Les historiques passent dans le logger (si capture active) et
le décodeur avec leur date d’origine estimée ; ils ne modifient pas les valeurs
de direct et ne déclenchent ni association ni apprentissage ni superposition.
Les commandes send/keys non acquittées ne sont jamais renvoyées automatiquement.
Chaque commande (y compris les clics KEY différés) et chaque transaction DBC
garde le jeton de sa session d’origine : une reconnexion les invalide.
Les écritures sont sérialisées par session et bornées à cinq secondes ;
Déconnecter ferme la liaison sans attendre le verrou d’écriture.

À chaque connexion USB/TCP, le handshake compare le SHA-256 du contenu DBC UTF-8
sélectionné sur Android avec celui annoncé par ESP / Windows. **Même empreinte :
aucun transfert. DBC absente ou différente sur la source : envoi automatique de la
DBC Android**, par blocs gzip de 768 octets. Android fait désormais référence à
la connexion : il ne télécharge plus automatiquement une DBC serveur différente.
Le bouton « Publier la DBC » est supprimé des réglages ; l’état de synchronisation
reste visible dans Liaison CAN. Pour envoyer une sélection changée pendant une
liaison déjà ouverte, la reconnecter.

La référence mémorisée est chargée même sans activité ouverte ; l’envoi attend ce
chargement et une sélection locale déjà acceptée. Une référence absente/corrompue
est signalée, jamais remplacée silencieusement par la DBC par défaut. Comparaison
et envoi utilisent le même instantané immuable. Le SHA porte sur les octets
décompressés, pas sur l’en-tête gzip. L’archive est limitée à 1 Mio, le contenu à
2 Mio ; CRC gzip, taille et hash sont vérifiés avant activation atomique côté
source. Une coupure conserve la référence précédente ; la reconnexion revérifie
le hash, y compris si un accusé de commit s’est perdu. Le CAN et les commandes
KEY continuent pendant le transfert, sans rejouer d’ancienne commande sur une
nouvelle session.

Construction sans installation :
`powershell -NoProfile -ExecutionPolicy Bypass -File android/app/build.ps1 -BuildOnly`.
Test JVM indépendant du matériel :
`powershell -NoProfile -ExecutionPolicy Bypass -File android/app/tests/run-can-bridge-tests.ps1`.
Tests TCP isolés et démarrage sans activité, sans publication sur le vrai ESP :
`powershell -NoProfile -ExecutionPolicy Bypass -File android/app/tests/run-can-dbc-sync-tests.ps1`.
La compilation ne valide pas le câblage USB réel ni les GPIO de la carte.
## Arrière-plans et transparence

Dans **Réglages → Arrière-plan → Changer le fond**, toucher une miniature :
Le catalogue comporte **31 fonds** : les six initiaux (Carbone, Bleu nuit,
Lignes turquoise, Topographie, Métal brossé, Horizon), plus Obsidienne, Ardoise,
Nid d’abeille, Carbone rouge, Bleu électrique, Maillage cuivre, Graphite diagonal,
Circuit ambre, Vagues émeraude, Aurore boréale, Forêt brumeuse, Dunes noires,
Horizon pourpre, Océan abyssal et Nébuleuse, ainsi que dix variantes claires :
Perle satinée, Aluminium brossé, Marbre ivoire, Bleu glacier, Lin naturel,
Vagues champagne, Dunes blanches, Brume alpine, Lignes sauge et Porcelaine hexagonale.
La grille défile avec trois colonnes
en paysage et deux en portrait, y compris la dernière rangée incomplète.
Le choix s'applique immédiatement à tous les écrans de l'activité principale et
reste enregistré après fermeture. Bleu nuit est le choix initial.
Les cartes et boutons sont légèrement transparents (82 % d'opacité), les icônes
à 90 %, et la barre de raccourcis à 63 %. Les textes et les mesures restent opaques.
L'entrée vidéo CVBS conserve son affichage vidéo.

Les visuels sont générés individuellement avec ImageGen en HD (au moins 1600 px de large)
dans [les fonds HD](assets/backgrounds/), et ne sont plus agrandis depuis les
vignettes de [l'ancienne planche](assets/backgrounds/backgrounds-atlas.png).
Le rendu recadre au centre sans déformation, puis réduit par étapes filtrées
jusqu'à la taille réelle de la vue. Les miniatures sont décodées avec
sous-échantillonnage et chaque vue conserve uniquement son image redimensionnée.
La voiture du radar conserve sa source HD transparente (1402 × 1122 px) ;
son détourage et sa rotation sont préparés une fois, puis sa réduction est
recalculée seulement lorsque la taille du radar change. Le dessin final se fait
pixel pour pixel, sans nouvelle interpolation à chaque rafraîchissement.

## Associations de signaux DBC par cinq appuis

Dans **Association**, les boutons **＋ Rechercher** et **＋ Apprendre** sont en haut
à droite. Les anciens raccourcis Apprentissage sont migrés automatiquement.
**Rechercher** permet de choisir directement un signal dans la DBC active,
par identifiant, message ou nom, avec sélection du bus. Après le nom du bouton,
l'éditeur permet de choisir filtre et cible, sans cinq appuis préalables.
La liste utilise des **cases à cocher**, conservées entre recherches et changements
de bus. Cocher un signal permet de créer une association simple ; cocher un ou plusieurs signaux
permet de créer une **fonction toutes les entrées à zéro**, sans limite à six.
Dans cette fonction, configurer le nom, **X** si toutes les valeurs physiques valent
zéro, **Y** si au moins une est non nulle, et une cible SET. Les entrées inconnues
ne valent pas zéro : aucune sortie avant réception de tous les signaux.
Les dernières valeurs de chaque entrée sont conservées jusqu'à déconnexion ou
changement de DBC. Tous les signaux d'une trame sont mis à jour ensemble avant
l'évaluation, une fois par fonction et par trame pertinente. SET Volume reste
strictement en affichage uniquement. Les fonctions se déplient, se modifient
(nom, X, Y, cible) et se suppriment depuis Association ; pour changer leurs
signaux, recréer une fonction avec la sélection souhaitée.
Chaque ajout est indépendant : plusieurs associations peuvent utiliser le même
signal avec des filtres différents (par exemple afficher sur 1 et cacher sur 0).
Le bouton **Apprendre** conserve le parcours par observation.
Il ouvre un écran dédié à la DBC, au décodage et à l'observation, sans demander de
nom. L'écran principal garde uniquement les associations enregistrées.
Chaque association occupe une ligne compacte (nom et cible), avec les icônes
crayon et corbeille à droite. La description est masquée par défaut : toucher
la ligne la déplie juste en dessous sur toute la largeur ; toucher à nouveau
la replie. Plusieurs associations peuvent rester ouvertes. La suppression
conserve sa confirmation et les icônes restent indépendantes du dépliage.
Presser cinq fois le bouton à reconnaître : les candidats sont analysés et
actualisés **automatiquement toutes les deux secondes**. Rechercher et cocher
les signaux à garder, toucher **Importer (N)**, puis nommer et choisir la cible
de chaque signal : **VOL +**, **VOL −**, **SET**, etc. Le bouton **DBC et décodage**
ouvre les détails complets. L'ancien **SET · marqueur simulé** reste compatible ;
les nouvelles fonctions **SET Volume** et **SET Luminosité** transmettent la valeur
décodée au réglage choisi.

L'écran Apprendre propose un filtre numérique séparé de la recherche : toutes
les valeurs, =, ≠, <, ≤, >, ≥ ou intervalle inclusif. Il compare la valeur physique
après facteur et décalage DBC, sans arrondi de comparaison, y compris sur 64 bits.
Ce filtre change uniquement l'affichage, sans effacer les coches ni le comptage.

Le crayon d'une association et l'import ouvrent le même éditeur : filtre de
valeur décodée et fonction cible. Passer à **SET Volume** ou **SET Luminosité**
sélectionne par défaut toutes les valeurs ; il reste possible d'ajouter un seuil
ou une plage. Chaque nouvelle valeur du même signal et de la même DBC qui passe
ce filtre est transmise directement en pourcentage, arrondie puis bornée à 0–100.
Il n'y a pas de conversion automatique de l'échelle DBC : un signal allant de
0 à 30 envoie directement 0 à 30 %.
**Le volume audio du poste doit rester à 100 % : il est géré par l'amplificateur
de la voiture. SET Volume mémorise et affiche uniquement la valeur décodée.**
L'application n'appelle aucun réglage audio Android ni commande de volume MCU.
La permission MODIFY_AUDIO_SETTINGS n'est plus demandée. Les commandes VOL +/−
restent elles aussi des mises à jour de la valeur affichée.
SET Luminosité utilise le réglage système avec son autorisation habituelle.

Les cibles **Parking · afficher** et **Parking · cacher** pilotent le radar de
stationnement existant. Cacher est prioritaire sur marche arrière et démo ;
Afficher permet de l'ouvrir sans marche arrière. Le forçage reste en mémoire
pendant la vie du service. L'autorisation de superposition et les états de
connexion restent nécessaires.
Les six cibles **SET Parking avant/arrière gauche/centre/droite** utilisent les
**barres**, pas des centimètres. Les bornes min/max du signal DBC associé déclarent
son échelle : minimum = zéro barre, maximum = toutes les barres. Exemple 0…7 :
valeur 3 = **trois segments sur sept**, valeur 7 = sept segments allumés. Chaque
capteur conserve sa propre capacité ; les segments non allumés restent visibles
en gris. Le radar n'affiche aucun libellé ni compteur : les segments espacés
suivent les coins arrondis des pare-chocs, avec des rangées alignées entre les
secteurs gauche, centre et droit. Les couleurs passent du vert au
jaune puis au rouge selon le remplissage, sans seuil de distance fixe.
Les valeurs hors plage/non entières et les bornes invalides restent indisponibles
(tiret). Une échelle doit comporter 1 à 64 barres entières pour être exploitable
sur la superposition. Un changement de DBC ou une déconnexion invalide les
anciennes valeurs et leurs échelles. Les identifiants des associations existantes
ne changent pas. Une fonction multi-entrées destinée au radar déduit sa plage de
ses deux sorties configurées, plutôt que d'une entrée choisie arbitrairement.

Le radar se déplace au doigt. Au relâchement, il s'aligne sur les axes du centre
s'il en est proche (jusqu'à environ 24 dp, réduit sur les petits écrans).
Sa position relative est conservée après fermeture/réapparition du popup et
redémarrage du service, et réadaptée à un changement de taille/orientation.
Le déplacement reste dans les limites de l'écran ; les touches hors du radar
continuent d'atteindre l'application sous-jacente. Une annulation du geste ne
remplace pas la position enregistrée. Le masquage automatique des six valeurs à
zéro attend la fin de l'interaction avant de reprendre son délai.

Les candidats sont les couples signal / valeur brute reçus exactement cinq fois
pendant l'observation, avec la DBC de début de session. Les autres octets peuvent
changer sans empêcher la reconnaissance. Quatre ou six réceptions sont exclues.
Ce comptage porte sur les réceptions, pas sur les changements d'état ni sur des
appuis détectés : des valeurs périodiques ou constantes peuvent aussi être candidates.
Le comptage reste cumulatif pendant la session ; l'analyse périodique ne le remet
pas à zéro. Les coches et la recherche restent stables. Un signal coché conserve
son instantané même si une sixième réception le retire des candidats courants.
Importer arrête l'observation. Chaque association est enregistrée seulement après
validation de sa cible ; une annulation conserve les autres sélections non importées.
L'association mémorise le bus, la référence DBC, le signal, le filtre et sa cible.
Une ancienne association garde son déclenchement par valeur brute exacte tant
qu'elle n'est pas reconfigurée ; les nouvelles règles suivent les valeurs décodées
autorisées par leur filtre, indépendamment de l'échantillon utilisé pour apprendre.
Une autre référence DBC ne déclenche pas cette association. Les anciennes associations
sur trames brutes sont conservées.

Les actions sont suspendues pendant l'apprentissage. Annuler, changer d'écran ou
quitter l'activité annule l'observation. Plus de 16 384 couples distincts invalident
la session plutôt que de proposer des résultats partiels.

Le décodage DBC, l'apprentissage et les associations utilisent les trames reçues
par la liaison CAN ESP / Windows. L'apprentissage fonctionne sans capture du logger.

Vérification :
`powershell -NoProfile -ExecutionPolicy Bypass -File android/app/tests/run-dbc-signals-tests.ps1`.
Les filtres et fonctions SET sont aussi vérifiés par
`powershell -NoProfile -ExecutionPolicy Bypass -File android/app/tests/run-association-rules-tests.ps1`.
Les fonctions à nombre variable (1, 2, 5, 6, 9) et sorties booléennes sont vérifiées par
`powershell -NoProfile -ExecutionPolicy Bypass -File android/app/tests/run-six-input-tests.ps1`.

## Choix du véhicule et génération DBC hors ligne

Dans **Réglages → Véhicule et DBC → Choisir mon véhicule**, rechercher le modèle
et sélectionner sa version. Pour la C4 I 2004–2011, choisir **citroen C4 I · c4**
(fiche PSA-RE B5). La DBC du bus `LS.CONF` est générée en Java dans l'application,
mise en cache et conservée après redémarrage. Le bouton **Utiliser la DBC confort
embarquée** revient à la référence confort préparée précédemment. **Exporter la
DBC sélectionnée** enregistre le fichier avec le sélecteur de documents Android.

Le [dépôt PSA-RE complet](assets/psa-re.zip) est embarqué comme archive source ZIP,
sans historique Git, à la révision `67f7581e7622410efdbb29c7eda3b86982b9b450`.
Le [manifeste](assets/psa-re-provenance.json) conserve les empreintes des assets
et de SnakeYAML 2.7 (licence Apache 2.0 dans [libs](libs/)). Aucune connexion
réseau n'est nécessaire pour lister les véhicules ou générer leur DBC.

Le catalogue propose les 77 versions disposant de `LS.CONF` dans cette révision.

Chaque DBC de véhicule générée (ou reprise du cache) est aussi mise dans une
file SQLite persistante puis envoyée automatiquement au backend, avec reprise
après coupure réseau ou redémarrage. L'adresse HTTPS et le jeton des trajets
sont réutilisés ; le chemin de réception est `/api/c4_vts/dbcs`. L'état d'envoi
figure sous le véhicule dans les réglages, avec un bouton de nouvelle tentative.
Le backend 0.5.0 et l'intégration HA 0.4.0 sont nécessaires ; voir les
[instructions de mise à jour](../../ha_addons/c4_backend/DOCS.md).
Le viewer propose les DBC reçues pour les dumps du même bus, sans doublons ni
écrasement des modifications faites dans l'éditeur web.

Le [convertisseur](src/com/fensoft/c4/PsaDbcConverter.java) résout l'architecture,
son héritage et les fichiers de trames du bus. Il conserve les positions
Motorola/Intel, le signe, les facteurs, les valeurs énumérées et les périodes.
Les identifiants ambigus sont exclus avec un avertissement visible dans
**Détails de la référence**. B5/c4 produit 298 trames et 2 745 signaux.
Les trames ISO-TP restent des transports bruts ; les variantes YAML non
représentables en DBC restent dans l'archive.

Le logger décode les valeurs, unités et libellés de signaux de la référence
sélectionnée sur les deux points de capture. Les trames inconnues restent brutes.
Les libellés historiques Confort et Chargeur CD désignent
deux points d'accès au même réseau logique CAN confort ; ils ne correspondent pas
à deux réseaux indépendants.
Une source ESP / Windows peut encore fournir des trames synthétiques : une
correspondance d'ID ne valide pas leur sens sur un véhicule réel.
La DBC n'active aucune émission CAN.

Vérification locale :

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File android/app/tests/run-dbc-tests.ps1 -AllVehicles
powershell -NoProfile -ExecutionPolicy Bypass -File android/app/build.ps1 -BuildOnly
```

Après la génération de tous les véhicules, `python android/app/tests/verify-dbc-exports.py`
vérifie indépendamment les sorties avec cantools 45.3.0 et compare chaque signal
B5 à la référence Python figée.

`-BuildOnly` compile et signe l'APK sans déploiement. Sans ce paramètre, le script
installe et lance l'application dans l'émulateur `emulator-5554` par défaut.
La variable `C4_DEVICE` permet de choisir explicitement une autre cible.

## Backend HAOS — mise à jour du 2 décembre 2026

Le service Android dispose désormais d'une file SQLite de trajets terminés et
d'un envoi HTTPS avec jeton Bearer et clé d'idempotence. Le backend correspondant
est dans [ha_addons/c4_backend](../../ha_addons/c4_backend/README.md) ; consulter
[sa configuration Android](../../ha_addons/c4_backend/DOCS.md#réglage-android).
Le bouton disquette du logger sauvegarde maintenant les nouvelles entrées et
déclenche leur envoi HTTPS vers `/api/c4_vts/captures`. La capture peut continuer ;
la file SQLite reprend les lots en attente et ne les acquitte qu'après confirmation
du serveur. Le backend les liste directement dans Dumps CAN et applique la DBC
enregistrée active pour leur bus. L'export CSV reste facultatif et séparé.
Les mesures Android suivent les associations DBC ; leur origine réelle ou
simulée dépend de la source CAN ESP / Windows connectée.

L'interface de l'autoradio utilise des composants Android natifs. L'application
n'héberge plus de page web ni de serveur HTTP local. Les fichiers de l'ancien
simulateur web et l'image de référence sont conservés dans les sources, mais
exclus de l'APK. Les trajets et captures sont persistés dans SQLite ; la liaison
CAN et les superpositions appartiennent au service de premier plan.

La cible **SET Parking affichage** est booléenne : sorties **Faux · masquer** et **Vrai · afficher**. Les signaux DBC booléens sont proposés avec les autres signaux. Six capteurs radar à zéro barre pendant deux secondes masquent automatiquement le popup.

## Vingt thèmes visuels (2026-12-05)

Dans **Réglages → Apparence → Choisir un thème**, les vingt vignettes présentent
les palettes sur un widget identique : OEM Ambre, Carbone Sport, Bleu Nuit,
OLED Minimal, GT Rouge, Rallye, Endurance, Cockpit Aviation, Électrique Cyan,
Émeraude, Métal Brossé, Titane Premium, Ivoire Classique, LCD Rétro,
Synthwave, Cyberpunk, Topographie, Horizon, Plein Jour et Nuit Rouge.

Le choix applique immédiatement le fond, les cartes, les textes, les commandes,
les raccourcis et les couleurs des jauges, puis reste enregistré après fermeture.
Le type et la présentation se choisissent désormais **pour chaque widget**
depuis l’accueil. Les anciens réglages globaux sont conservés pour compatibilité,
mais ne remplacent pas la configuration individuelle. Choisir un autre thème
conserve la disposition et les widgets.
Les mesures inconnues restent indisponibles, sans aiguille ni progression fictive.
Les alertes et la vidéo CVBS gardent leur fonctionnement.

**Style d’origine** restaure la présentation antérieure. Les installations existantes
conservent cette présentation tant qu’aucun thème n’est choisi. **Changer le fond**
permet toujours de choisir l’un des six fonds HD indépendamment de la palette ;
choisir ensuite un thème rétablit son propre fond. Les fenêtres système Android
et les boîtes de dialogue standard conservent leur style Android.

Validation du catalogue et du contraste :
`powershell -NoProfile -ExecutionPolicy Bypass -File android/app/tests/run-theme-tests.ps1`.
Parcours des vingt vignettes et persistance sur l’émulateur :
`powershell -NoProfile -ExecutionPolicy Bypass -File android/app/tests/run-theme-ui-tests.ps1`.
Ce dernier nécessite l’APK courant déjà installé avec la clé debug du projet et
un émulateur réservé au test ; il restaure les préférences de thème initiales.

Validation des échelles et formats des widgets :
`powershell -NoProfile -ExecutionPolicy Bypass -File android/app/tests/run-widget-tests.ps1`.
L’ancien parcours de choix global est remplacé par le test du tableau de bord
modulaire ci-dessous.

## Accueil 8 × 5 et overlays individuels (2026-12-05)

L’accueil utilise exactement **8 colonnes et 5 lignes** dans l’espace disponible
au-dessus des raccourcis, sans bandeau de titre. Activer **Réglages → Apparence →
Mode Disposition**, ou maintenir la barre de menu (un appui long sur une de ses
icônes active aussi ce mode). Le bouton **＋** apparaît alors dans la barre du bas
et propose **Ajouter une icône** ou **Ajouter un widget**. Ce dernier ouvre un
catalogue de **36 modèles**. Hors mode Disposition, le bouton ＋ reste masqué.
En mode Disposition uniquement, toucher un widget ouvre sa configuration ; glisser directement le widget au doigt le déplace dans
la grille lorsque le mode Disposition est actif. Ce mode révèle les cases ; largeur, hauteur, colonne et ligne
se règlent aussi dans l’éditeur. Les chevauchements et sorties de grille sont
refusés sans perdre la configuration précédente. Aucun appui long préalable
n’est nécessaire : le widget suit le doigt, surligne les cases visées selon leur disponibilité,
puis s’aligne sur la grille au relâchement. Un emplacement occupé ou un geste
annulé restaure la position initiale. Le mode reste actif lors de la
navigation et d’une recréation de l’activité. Pour le quitter, utiliser les
paramètres, maintenir le fond de la barre de menu ou maintenir le bouton ＋.
Hors de ce mode, les mesures restent en lecture seule : ni configuration,
ajout, suppression ni déplacement. Les widgets raccourcis continuent à ouvrir
leur écran normalement.

Les modèles comprennent chiffres, cadran, arc, segments, barres horizontale et
verticale, historique cinq minutes, voyant, texte conditionnel, min/max, vitesse,
régime, température, consommations, climatisation, contact, marche arrière,
défaut moteur, radar, volume, luminosité, horloge, date, informations de trajet,
liaison et bus CAN, alertes et raccourcis logger/réglages/caméra/historique.
Chaque instance possède son titre, son unité, son style, sa couleur, son échelle,
ses décimales et son seuil. Min/max et historique sont propres à la vue courante.

L’éditeur de widget dispose d’un **aperçu en direct** et de trois onglets :
**Données** (titre, source, unité), **Apparence** (présentation, palette de couleurs,
échelle et textes selon le type), **Disposition** (taille et grille interactive).
En paysage, l’aperçu reste à gauche ; en portrait, il est placé au-dessus des
réglages et s’efface lorsque le clavier prend de la place. **Position précise**
affiche les coordonnées numériques si nécessaire. **Annuler**, **Enregistrer**
et la suppression restent accessibles dans le pied de fenêtre ; aucune
modification du brouillon n’est persistée avant Enregistrer. Les erreurs sont
affichées dans la fenêtre sans la fermer. Les couleurs explicites s’appliquent
aussi aux grands chiffres et à l’horloge, indépendamment du thème.

**Source de la valeur** permet de choisir directement un signal dans la DBC,
son bus, son facteur et son décalage, ou de réutiliser une mesure interne / une
association existante. Une source DBC appartient à sa référence : elle devient
indisponible après changement de DBC ou déconnexion. Les widgets véhicule
spécialisés (vitesse, régime, contact, consommation…) alimentent également les
mesures internes et les trajets. Si plusieurs instances visent une même mesure
interne, la première instance activée avec une source DBC en est propriétaire ;
leurs affichages individuels restent indépendants. Les changements de titre,
couleur ou disposition n’invalident pas les mesures du trajet.

**Réglages → Overlay → Ajouter un overlay** propose **32 modèles**, dans l’ordre
radar de recul, volume, luminosité, puis instruments, alertes et informations.
Chaque overlay se configure, s’active et se supprime indépendamment : signal,
style, neuf positions d’ancrage, taille 50–200 %, déclenchement permanent, sur
changement, non nul, supérieur/inférieur au seuil, ou marche arrière. Sur
changement, la durée est réglable entre 1 et 120 secondes. Une source de
déclenchement séparée est facultative. Les fenêtres sont déplaçables et leur
position est mémorisée ; **Aperçu 5 s** utilise les valeurs disponibles, sans démo
de signaux. Android doit autoriser les superpositions.

L’ajout utilise un **catalogue de cartes avec miniatures** et une recherche sans
distinction d’accents. Radar, volume et luminosité restent présentés en tête.
Le catalogue des widgets utilise la même présentation. L’éditeur d’overlay reprend
l’aperçu en direct et le pied de fenêtre fixe des widgets, avec les onglets
**Données**, **Apparence**, **Affichage**. Ce dernier regroupe le déclencheur, la
durée si nécessaire, le seuil, les neuf ancrages sélectionnables et un curseur de
taille 50–200 %. La source avancée du déclencheur est repliée par défaut. Les champs
inutiles au déclencheur choisi sont masqués sans effacer leur configuration.
Aucune fenêtre flottante n’est créée par le catalogue ou par l’aperçu de l’éditeur,
et **Annuler** ne modifie pas les overlays enregistrés.
Les overlays sont présentés **un par ligne**, quelle que soit l’orientation,
dans le catalogue et dans la liste des overlays configurés. Cette dernière utilise
des lignes compactes : interrupteur d’activation, nom/déclencheur et bouton
d’aperçu ; toucher la ligne ouvre la configuration. Le catalogue des widgets garde
sa grille de cartes.

Le radar conserve les six capteurs, leurs échelles DBC et le masquage après
deux secondes lorsque les six capteurs connus sont à zéro ; un glissement en
cours suspend ce délai. Ses capteurs, la marche arrière et le signal d’affichage
se configurent dans son éditeur. Volume reste strictement en affichage ; une
source luminosité peut piloter Android avec l’autorisation correspondante.

À la première ouverture avec une DBC chargée, les associations d’affichage
simples **sans filtre** de cette référence sont transférées dans les widgets ou
overlays correspondants, si la place le permet et sans écraser une source déjà
personnalisée. Elles disparaissent de la liste des commandes et ne s’exécutent
plus comme règles globales ; leurs originaux restent archivés dans les
préférences pour préserver les données. Les fonctions multi-entrées, filtres et
commandes restent dans **Association**. Une nouvelle installation commence vide ;
une installation existante conserve un tableau de bord initial et les trois
overlays historiques.

Vérifications :

- `tests/run-dashboard-tests.ps1` : placement/collisions, transformations,
  références DBC, priorité des sources et déclencheurs temporisés.
- `tests/run-dashboard-ui-tests.ps1` : émulateur réservé au test avec autorisation
  de superposition et APK courant installé ; choix réel d’un signal DBC,
  ajout/modification/annulation/suppression, persistance après recréation,
  migration isolée, attachement/retrait de vraies fenêtres Android et rendu des
  36 modèles. Restaure les préférences initiales du tableau de bord. Captures
  dans le dossier externe de l’application `dashboard-previews/`.

## Sauvegardes, restauration et profils C4 I

Dans **Réglages → Sauvegarde / restauration**, **Sauvegarder** demande les éléments
à inclure (pages et widgets, overlays, ou les deux), puis crée un fichier JSON via le
sélecteur de fichiers Android. Le contenu est figé avant l’ouverture du sélecteur,
y compris si Android recrée l’activité pendant le choix du fichier.

Selon la sélection, le fichier contient les pages avec leurs widgets et leur grille 8 × 5,
sources DBC, conversions, apparences et seuils ; overlays avec leurs sources,
déclencheurs, durées, activation, taille, ancrages et positions déplacées. Les
positions flottantes sont normalisées pour rester utilisables sur un autre écran.
Il ne contient ni jetons/serveurs de synchronisation, ni commandes/associations
globales, ni historique de trajet, ni applications de la barre de menu, ni la DBC
elle-même. Le thème et le fond globaux ne sont pas modifiés par une restauration.

**Restaurer un fichier**, **Profils C4 I** et **Annuler la dernière restauration**
nécessitent le **mode Disposition**. Si celui-ci est désactivé, le bouton
**Activer le mode Disposition** dans cette même fenêtre déverrouille les trois
actions sans devoir retourner aux paramètres. Activer le mode ne restaure rien. Le fichier est d’abord
lu et intégralement validé, puis une confirmation indique le nombre de widgets et
d’overlays et permet de choisir les sections, puis le remplacement ou l’ajout. Annuler ne change
rien. **Annuler la dernière restauration** permet de restaurer leur état précédent.
Les commandes et la sélection DBC restent indépendantes de cette opération.

Le format `CANorama.dashboard`, version 2 (import version 1 compatible), impose
8 colonnes et 5 lignes par page, des ID uniques, des éléments reconnus, aucune
collision sur une même page et des nombres/plages valides. Limites : 16 pages,
40 widgets par page, 64 overlays, fichier UTF-8 de 2 Mio. Les fichiers invalides
sont refusés avant toute écriture ; widgets, overlays et positions sont enregistrés
dans une seule transaction de préférences. Un changement de position seul est
aussi appliqué aux fenêtres déjà affichées. Les sources d’une autre DBC restent
indisponibles : elles ne sont jamais réassociées par une simple ressemblance de nom.

### Profils prêts à restaurer

**Profils C4 I** propose les quatre fichiers également disponibles dans
[assets/dashboard-presets/](assets/dashboard-presets/) :

| Profil | Widgets | Overlays | Contenu principal |
| --- | ---: | ---: | --- |
| [Conduite](assets/dashboard-presets/c4-i-conduite.json) | 13 | 3 | Grands cadrans vitesse/régime, températures, carburant, consommations |
| [Économie](assets/dashboard-presets/c4-i-economie.json) | 14 | 3 | Courbe de consommation, autonomie, moyennes des trajets 1 et 2 |
| [Diagnostic](assets/dashboard-presets/c4-i-diagnostic.json) | 14 | 4 | Historiques moteur/huile, tension du calculateur frein, voyants et alerte thermique |
| [Confort et stationnement](assets/dashboard-presets/c4-i-confort.json) | 10 | 3 | Grand radar, températures extérieure/habitacle, volume et luminosité |

Chaque profil inclut les overlays radar, volume et luminosité. La référence est
**Citroën C4 I, B5/c4, AEE2004.full, bus LS.CONF**, issue de PSA-RE embarqué à la
révision `67f7581e7622410efdbb29c7eda3b86982b9b450`. Ce n’est pas B5/picasso.
Empreinte de la DBC générée :
`8373def19c1855eb7d0b5f1c49a6d06083f41c60ce832508232c34b196e0d1cf`.

Si cette référence n’est pas active, la fenêtre propose d’abord **Sélectionner DBC
C4 I**. Cette étape distincte sélectionne la référence locale, sans envoi au backend
et sans restaurer le profil. Une nouvelle confirmation permet ensuite de restaurer
widgets et overlays ; son annulation conserve leur disposition précédente.

Correspondances contrôlées dans la DBC, avec facteurs/décalages DBC déjà appliqués :

| Donnée | Clé exacte | Traitement dans le profil |
| --- | --- | --- |
| Vitesse / régime | `182:SPEED`, `182:RPM` | km/h / tr/min, sans double mise à l’échelle |
| Température moteur / extérieure filtrée | `246:COOLANT_TEMPERATURE`, `246:EXTERNAL_FILTERED_TEMPERATURE` | °C |
| Température huile / réservoir | `353:ENGINE_OIL_TEMPERATURE`, `353:FILTERED_FUEL_LEVEL` | °C / % |
| Consommation instantanée | `545:TRIP_INSTANT_FUEL_CONSUMPTION` | L/100 km, uniquement si `545:CHECK_CONSUMPTION = 0` |
| Autonomie | `545:AUTONOMY` | km, uniquement si `545:CHECK_AUTONOMY = 0` |
| Consommations moyennes | `673:MEAN_CONSUMPTION`, `609:MEAN_CONSUMPTION` | Trajets 1 et 2 en L/100 km |
| Contact | `246:MAIN_STATUS` | 0 = arrêt, 1/2 = contact/démarreur ; 3 inconnu masqué |
| Marche arrière | `246:REVERSE_STATUS` | Booléen exact, pas une interprétation non nulle du rapport de boîte |
| Volume / luminosité | `421:VOLUME`, `54:BRIGHTNESS` | Respectivement ×100/30 et ×100/15 pour les pourcentages |
| Radar | `225:*_STATUS`, six capteurs | 0 = très proche, 7 = très loin ; conversion −valeur + 7 en barres de proximité |
| Affichage radar | `225:AAS_DISPLAY_REQUEST` | Demande d’affichage booléenne |
| Température habitacle | `400:CABIN_AIR_TEMPERATURE` | Température réellement mesurée, pas une consigne relative |
| Tension calculateur frein | `230:BATTERY_VOLTAGE_UC_BRAKE` | V, libellé spécifique au calculateur |

Les sources des profils masquent les valeurs hors des plages physiques et attendent
leurs indicateurs de validité. `182:FUEL_CONSUMPTION` (mm³ injectés) n’est pas utilisé
comme L/100 km. Les consignes de climatisation gauche/droite à codage relatif non
linéaire ne sont pas faussement présentées en °C. Les définitions disponibles ne
garantissent pas que tous les équipements émettent ces signaux sur un véhicule.

Vérifications reproductibles :

- `tests/run-dashboard-backup-tests.ps1` : aller-retour widgets/overlays/positions,
  validation stricte, échec d’écriture et rollback, export/import de fichiers via
  les mêmes chemins SAF que l’interface (sélecteur système intercepté), annulation,
  undo, profils embarqués et position réelle d’un overlay après restauration.
- `tests/run-c4-dashboard-presets-tests.ps1` : génération fraîche de la DBC B5/c4
  depuis l’archive embarquée, présence des signaux, placements, décodage de trames
  connues, conversions/validité et reproductibilité des quatre JSON. Ce test exécute
  `tests/generate-dashboard-presets.ps1 -Check` ; le générateur peut régénérer les
  fichiers avec la DBC B5/c4 exacte passée via `-DbcPath`.

Ces contrôles sont logiciels et sur émulateur ; aucun essai sur véhicule n’est inclus.
# Appairage HA sans copie de token

Dans **Réglages → Synchronisation → Configurer le serveur HTTPS**, renseigner
le serveur et le nom de l’appareil, puis **Générer un token et demander l’accès**.
Garder la fenêtre ouverte et accepter la demande dans l’application C4 de HA.
Le token est généré avec SecureRandom et n’est enregistré sur Android qu’après
confirmation de l’acceptation. Le compte HA accepté reste sur disque ; seules
les dix dernières demandes sont en RAM (expiration après dix minutes).
La configuration manuelle par token existant reste disponible. Cette fonction
nécessite le backend 0.6.0 et un redémarrage HA après installation de son relais.

### Pages du dashboard

L’accueil peut contenir jusqu’à **16 pages**, chacune avec sa grille indépendante
**8 × 5**. Les onglets en bas permettent de choisir une page ; hors mode
Disposition, un balayage horizontal dans la grille passe à la page voisine.
La dernière page ouverte est conservée au redémarrage. Aucun header n’est ajouté.

En **mode Disposition** :

- **+ → Ajouter une page** crée une page vide et la sélectionne.
- **•••** près des onglets permet d’ajouter, renommer, réordonner ou supprimer
  la page courante. Une suppression demande confirmation et retire ses widgets ;
  la dernière page ne peut pas être supprimée.
- **Configurer le widget → Disposition → Page du widget** déplace le widget vers
  une autre page. Les collisions sont vérifiées uniquement sur la destination.
- **Réglages → Apparence → Gérer les pages du dashboard** active ce mode et ouvre
  la gestion. Les gestes de déplacement des widgets restent prioritaires en édition.

Les courbes et min/max continuent d’être suivis sur les pages masquées tant que
l’accueil est affiché. Les overlays restent globaux, indépendants de la page.
La sauvegarde JSON **version 2** inclut toutes les pages, leur ordre, leurs noms,
la page ouverte, tous les widgets et les overlays avec leurs positions. La restauration
et son annulation conservent cet ensemble atomiquement. Les fichiers version 1
et profils C4 I existants restent importables sous la forme d’une page « Accueil ».
### Récupération des pages manquantes

Si un ancien état local référence une page absente de la liste des pages,
l’application récupère cette page au chargement, en conservant son identifiant et
les widgets à leur position d’origine. Sources DBC, conversions et overlays ne
sont pas réécrits. Une sélection de page devenue invalide revient à la première page.
Cette récupération permet aussi de sauvegarder l’état précédent avant une
restauration et de l’annuler ensuite, même lorsque cet état était incohérent.
La création reste limitée à 16 pages ; des pages récupérées supplémentaires sont
conservées plutôt que supprimées. Les imports restent validés : aucune référence
de page inconnue n’est ignorée et aucun widget n’est supprimé silencieusement.
### Animation des pages

Les changements par balayage et par onglet utilisent une transition horizontale
de 240 ms, dans le sens de navigation. Le fond et les menus restent fixes.
Les instruments et leurs historiques sont conservés ; la capture temporaire est
libérée en fin de transition, lors d’un nouveau geste, d’un changement de taille
ou de la fermeture de l’écran. La désactivation des animations Android est respectée.
### Unités automatiques et lisibilité

Les nouveaux widgets et overlays utilisent **auto** dans le champ Unité. Avec une
source DBC, l’unité vient du signal exact de la DBC sélectionnée ; une référence
DBC différente ou un signal sans unité n’affiche aucune unité. Les mesures internes
reprennent leur unité native. Une unité saisie manuellement reste prioritaire ;
un champ vide masque l’unité. Les anciennes configurations conservent leurs unités
explicites, notamment les profils avec conversion personnalisée.

Titres, valeurs et unités sont agrandis, avec répartition adaptée pour les cadrans,
courbes, barres et petits widgets. Les textes longs restent ajustés à la largeur.
### Section unique et restauration sélective

**Réglages → Sauvegarde / restauration** regroupe désormais sauvegarde JSON,
restauration de fichier, profils C4 I et annulation. Les liens doublons dans
Apparence et Overlay ont été retirés. Les exports DBC et CSV CAN sont également
rangés dans cette catégorie, sous **Exports de données**, au lieu du véhicule/logger.

À l’export et à la restauration, choisissez **Pages et widgets**, **Overlays**, ou
les deux. Un fichier partiel indique ses sections ; une section absente ne peut
pas être cochée à l’import et ne supprime jamais les données actuelles.
Lorsqu’on restaure les pages, un choix explicite est requis :

- **Tout remplacer** remplace les pages et widgets actuels. Les overlays ne sont
  remplacés que s’ils sont cochés.
- **Ajouter aux pages existantes** ajoute les pages après les pages actuelles,
  sans changer la page ouverte. Si les overlays sont cochés, ils sont eux aussi
  ajoutés, sans retirer les actuels.

L’ajout attribue de nouveaux identifiants aux pages/widgets/overlays importés et
réassocie leurs positions : le même fichier peut être ajouté plusieurs fois.
Les sources DBC et leurs conversions restent inchangées. Les limites sont validées
avant écriture ; aucun ajout partiel en cas de dépassement. L’annulation conserve
un état complet précédent et le commit reste atomique. Les overlays existants ne
sont pas réinitialisés lors d’un ajout ou d’une restauration des seules pages.
Les fichiers version 1/2 sans sélection explicite restent compatibles (deux sections).
Le marqueur optionnel `sections` dans les nouveaux exports version 2 identifie
`pages` et/ou `overlays`. La DBC elle-même et les captures CSV restent des exports
séparés, pas des données modifiées par la restauration JSON du dashboard.