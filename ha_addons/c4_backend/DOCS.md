# Installation sur HAOS

## Adresses favorites HA ↔ autoradio (0.8.1)

Installer `c4_backend-0.8.1.zip`, reconstruire/redémarrer l'add-on, puis redémarrer
Home Assistant pour charger le nouveau relais. La configuration et le stockage
`/data` restent en place. Ne pas supprimer l'add-on ni les comptes appairés.

Choisir dans le panneau C4 le compte de l'autoradio, puis **Adresses favorites**.
Chaque ligne comporte un nom de 1 à 80 caractères, une adresse/lieu de 1 à 500
caractères et une case d'activation. Maximum 200 lignes par compte ; les noms
équivalents à l'oral (casse, accents et ponctuation normalisés) ne sont pas dupliqués.
Saisir une adresse, pas un lien ni des identifiants. Aucun exemple personnel n'est
prérempli. Les champs sont échappés à l'affichage, jamais interprétés comme HTML.

Stockage SQLite indépendant, isolé par propriétaire. Le navigateur authentifié
gère ses lignes ; les tokens d'appareils acceptés peuvent lire leur propre liste
et envoyer des mutations sur le seul endpoint de synchronisation dédié.
Aucun accès aux favoris d'un autre compte ni aux autres lectures
de trajets/captures n'est ajouté. Le token administratif historique conserve son
espace legacy distinct : choisir le bon compte pour remplir la liste de l'autoradio.

Routes internes : GET/POST `/api/v1/favorite-addresses`, PUT/DELETE
`/api/v1/favorite-addresses/{uuid}`. POST crée l'UUID et répond 201 ; PUT répond 200 ;
DELETE répond 204. Chaque mutation augmente une révision durable. Conflit de nom :
409 ; validation : 422 ; ligne absente/étrangère : 404.

Le relais HTTPS public de lecture est :
`/api/c4_vts/favorite-addresses?device_id=<identifiant existant>`, avec Bearer C4.
Réponse `{device_id,revision,items:[{id,name,address,enabled,updated_at}]}` ; JSON
borné à 1 Mio, sans cache HTTP ni redirection. Aucun token n'est placé dans l'URL.

### Synchronisation FIFO bidirectionnelle

POST public `/api/c4_vts/favorite-addresses/sync`, interne
`/api/v1/favorite-addresses/sync`, avec Bearer C4 et corps
`{device_id,operation_id,id,action,value}`. Les deux identifiants sont des UUID
canoniques ; action vaut `add`, `edit` ou `remove`. `value` contient
`{name,address,enabled}`, ou null pour remove. Réponse 200
`{operation_id,snapshot}` avec le schéma GET pour snapshot.

Le reçu est enregistré dans la même transaction que la mutation, par compte et
appareil. Un réessai strictement identique ne réapplique jamais la mutation et
renvoie l'état courant. Réutiliser un operation_id avec un autre contenu donne
409. Modifier une ligne déjà supprimée donne 409 ; supprimer une ligne absente
est sans effet et confirmé. Les noms en doublon restent refusés.

Android conserve la file sur disque, rejoue uniquement sa tête et ne l'enlève
qu'après un accusé validé et un cache enregistré. Les changements en attente sont
visibles localement. Toute erreur bloque les opérations suivantes ; l'utilisateur
peut réessayer ou abandonner explicitement la file après confirmation.
L'ordre FIFO concerne la file Android ; entre plusieurs appareils/navigateur,
l'ordre commun est celui de réception/transaction HA, pas l'heure hors ligne.
La liste HA se recharge toutes les 10 secondes sans effacer le brouillon.

Dans CANorama Android, ouvrir **Adresses favorites · Home Assistant** depuis Vocal :
actualiser, puis toucher la destination. Le serveur/appairage existants sont utilisés.
Une erreur réseau conserve le dernier cache du même compte ; une liste vide confirmée
le vide. Un changement de serveur, d'appareil ou de token rend l'ancien cache inutilisable.
Les noms activés servent aussi à « va à mon favori garage ». Les adresses sont privées :
ne pas les inclure dans les journaux ou fichiers de tests partagés.

## Données privées par compte et Appairage (0.7.0)

La session ouverte par sélection d’un compte affiche uniquement ses trajets,
captures et dumps CAN. L’isolation est vérifiée côté serveur : connaître l’ID d’un
dump d’un autre compte ne donne accès ni à ses trames, ni à son fichier source,
ni à sa suppression. Les définitions DBC restent communes.

L’onglet **Appairage** contient les demandes récentes et les comptes acceptés.
Depuis la connexion, le bouton Appairage fonctionne même sans compte accepté.
Le bandeau n’apparaît que lorsqu’une demande reste en attente ; les demandes
acceptées/refusées de l’historique ne le maintiennent pas à l’écran.
Les listes, fenêtres et téléchargements des captures n’affichent plus le nom
ou l’identifiant d’appareil, conservé dans les données brutes comme provenance.

Les anciennes données ne sont pas automatiquement attribuées à un compte :
le jeton administratif historique conserve un espace legacy distinct. Une
migration explicite utilise les routes privées `GET /api/v1/access/ownership`
puis `POST /api/v1/access/migrate` avec `account_id`, `operation_id` hexadécimal
de 32 caractères et `expected_totals` (trips, captures, dumps). Réserver ces
routes à Ingress authentifié ou au jeton administratif ; elles ne sont pas relayées
sur le HTTPS public Android. Effectuer aussi une sauvegarde Supervisor avant.

La migration vérifie les nombres sous transaction et crée une sauvegarde SQLite
dans `/data/ownership_backups/`. Elle change uniquement les propriétaires,
pas les IDs, empreintes, fichiers ou annotations. Une opération rejouée avec le
même identifiant renvoie son reçu, sans déplacer de nouvelles données arrivées
entre-temps. Les prochains trajets et nouveaux Save appartiennent au compte
émetteur ; les derniers blocs d’un Save déjà déplacé terminent ce Save dans
son compte de destination. Les anciens envois identiques restent acquittés.

## Sauvegardes cloud du tableau de bord (0.7.0)

Installer `c4_backend-0.7.0.zip`, reconstruire/redémarrer l’add-on puis redémarrer
Home Assistant pour charger l’intégration **0.7.0**. Aucun nouveau serveur, port,
compte ni token : les sauvegardes utilisent le HTTPS HA et le token C4 déjà accepté.
Les anciens trajets/captures/DBC et leurs limites restent inchangés.

Le relais public fournit POST/GET `/api/c4_vts/dashboard-backups` et
GET `/api/c4_vts/dashboard-backups/{uuid}` ; les routes internes équivalentes
sont `/api/v1/dashboard-backups`. Les deux GET exigent `?device_id=...`.
Chaque requête exige `Authorization: Bearer <token>` et n’est jamais mise en cache.
Un token d’appareil accepté ne lit/écrit que ses propres sauvegardes ; il n’acquiert
aucune lecture générale des trajets, captures, DBC ou exports. Les droits existants
du navigateur sont limités à l’appareil du compte sélectionné ; l’administrateur
conserve son accès explicite aux sauvegardes par identifiant d’appareil.

POST reçoit `{id,device_id,name,document,sha256}` : UUID canonique, identifiant
appareil habituel, nom de 1 à 80 caractères, document JSON **sous forme de chaîne**
et SHA-256 hexadécimal minuscule de ses octets UTF-8 exacts. Le document doit être
au format `CANorama.dashboard`, version 1, 2 ou 3, grille 8×5, avec tableaux widgets/
overlays et sections valides (`pages`, `overlays`, `favorites`). La version 3 permet
une sauvegarde de favoris seuls : `sections:["favorites"]`, widgets/overlays vides,
et `favoriteSignals` contenant jusqu'à 2048 objets `{dbc,bus,signal,name}`.
`dbc` est une empreinte SHA-256 minuscule ; `bus` vaut `Confort` ou `Chargeur CD` ;
`signal` est une clé DBC non vide de 256 caractères maximum, `name` un nom non vide
de 128 caractères maximum. Les identités DBC/bus/signal en double sont refusées.
Une section absente préserve les favoris locaux à la restauration Android ; une
liste vide explicite peut les remplacer. Fusion et annulation restent côté Android.
Le backend mis à jour est nécessaire pour accepter ces nouveaux exports cloud ;
aucun changement de route ni de configuration n'est nécessaire.
Sa chaîne originale est stockée
sans normalisation, avec les champs inconnus conservés. Ne pas y inclure de token
ni d’identifiants de connexion ; seule la configuration du tableau est nécessaire.

Une création durable répond 201 `{id,sha256,created:true}` ; un rejeu identique
pour le même appareil et UUID répond 200 avec `created:false`. Un nom ou contenu
différent sous la même identité répond 409. Les sauvegardes sont immuables : aucune
API de remplacement/suppression. La liste `{items:[...]}` renvoie les 100 plus
récentes avec `id,device_id,name,created_at,size,sha256,sections`, sans document.
Le téléchargement renvoie `id,device_id,name,created_at,sha256,document` ; le client
vérifie l’identité et le checksum avant de proposer la restauration locale.

Limites propres à ces routes : document UTF-8 32 Mio, enveloppe et téléchargement
64 Mio + 64 Kio, liste 256 Kio, huit requêtes simultanées, réception 10 secondes,
backend 6 secondes. Le document accepte 2560 widgets et 2624 entrées de
métadonnées de pages (64 pages actives et marge de récupération Android) ;
les overlays restent limités à 64. Ces limites ne changent aucune autre API.
Le relais refuse redirections, faux accusés, mauvaise identité
et checksum de téléchargement incorrect. Les sauvegardes persistent dans
`/data/c4.sqlite3` et sont incluses dans les sauvegardes HA de l’add-on.
Aucun changement local ne constitue un déploiement sur l’instance HA.
## Appairage Android et comptes (0.6.0)

Installer le paquet `c4_backend-0.6.0.zip`, reconstruire/redémarrer l’application
HAOS puis **redémarrer Home Assistant** pour charger l’intégration 0.5.0.
Installer également l’APK Android mis à jour.

1. Ouvrir l’interface C4 depuis Home Assistant (Ingress).
2. Android : **Réglages → Synchronisation → Configurer le serveur HTTPS**.
   Saisir l’adresse du serveur, vérifier le nom de l’appareil, puis appuyer sur
   **Générer un token et demander l’accès**. Garder la fenêtre ouverte.
3. La demande apparaît automatiquement dans HA, avec nom, fabricant, modèle,
   identifiant, version Android et version de l’application. Cliquer **Accepter**
   ou **Refuser** ; ces informations sont déclarées par l’appareil.
4. Après acceptation confirmée, Android enregistre le token et active les envois.
   Dans HA, cliquer sur la carte du compte pour ouvrir l’atelier sans clavier.

Les **dix dernières demandes** seulement sont gardées **en RAM**, pour dix minutes
maximum. Le redémarrage du backend les oublie ; une onzième demande évince la plus
ancienne. Les demandes traitées peuvent rester dans cet historique volatil.
Les **comptes acceptés restent sur disque** dans SQLite, avec l’empreinte SHA-256
du token, jamais sa valeur brute. Une nouvelle acceptation du même identifiant
d’appareil remplace son ancien token. Les captures/trajets ne sont pas supprimés.

Android n’enregistre pas un token candidat avant acceptation. Fermer la fenêtre
arrête l’attente locale ; la rouvrir dans le même processus reprend la demande
gardée en RAM. La demande reste visible dans HA jusqu’à expiration ou éviction.
Si Android tue le processus avant l’enregistrement du token accepté, générer
une nouvelle demande ; l’identifiant stable évite de dupliquer le compte.
Un problème réseau (y compris les HTTP 408/429/5xx) réessaie le même token.

La liste et les décisions sont privées : uniquement via le véritable proxy
Ingress Supervisor ou le jeton administratif existant. Une session navigateur
ne permet pas d’administrer les appairages hors Ingress. Les tokens Android
appairés autorisent uniquement les envois de cet appareil, pas la lecture,
l’export ou la suppression des données. Les deux nouvelles routes
HTTPS publiques sont POST `/api/c4_vts/pairing/requests` et
POST `/api/c4_vts/pairing/status`, avec le token candidat dans Authorization.
Ne pas activer les forwarded headers sur le backend. Le port direct reste fermé
par défaut. Hors Ingress, le jeton administratif existant reste un secours.
Les comptes C4 sont des appareils, pas les comptes utilisateurs Home Assistant.
Les anciens envois au jeton partagé restent compatibles ; ils ne constituent pas
des comptes appairés et ne sont pas convertis en autorisations individuelles.

Protection de la boîte de réception : huit nouveaux candidats par minute et par
adresse sur le relais, trente par minute au total côté backend. Les réessais
d’un candidat connu et les lectures de statut ne consomment pas ces limites.

La session navigateur issue d’une sélection dure au maximum 24 h et est volatile
côté serveur ; après redémarrage du backend, resélectionner le compte.

## Navigation DBC depuis 0.5.2

La liste des messages dispose de son propre défilement. La recherche accepte
les noms de messages, les identifiants CAN hexadécimaux ou décimaux et les
noms de signaux. Cliquer sur un résultat de signal ouvre son message et ce
signal. Le compteur indique le nombre de messages trouvés. Sur mobile, la
liste compacte se place au-dessus du détail. Un filtre qui masque le message
ouvert conserve son détail ; le bouton de rappel permet de le retrouver.


## DBC générées sur Android depuis 0.5.0

Après mise à jour du backend, redémarrer l'application HAOS puis **redémarrer
Home Assistant** pour charger la nouvelle route de l'intégration 0.4.0.
Le relais reçoit désormais les DBC sur `/api/c4_vts/dbcs` et les transmet à
`/api/v1/dbcs`. Aucun nouveau port ni nouveau jeton n'est nécessaire.

La génération ou la restauration d'un profil véhicule PSA-RE sur Android place
sa DBC dans une file durable. L'envoi utilise l'adresse HTTPS des trajets et le
jeton C4 existants ; le chemin `/trips` devient automatiquement `/dbcs`. Les
échecs restent en attente et sont réessayés avec la synchronisation périodique.
Android n'acquitte l'envoi qu'après réception du bon identifiant et SHA-256.

Dans **Dumps CAN**, recharger les données, ouvrir un dump puis sélectionner la
référence reçue dans **DBC enregistrée active**. S'il n'existe qu'une référence
compatible, le décodage la choisit automatiquement. Les noms de canaux
Confort, Chargeur CD et LS.CONF sont compatibles ; un choix manuel existant
reste conservé. Le dépôt PSA-RE n'est pas envoyé : seul le fichier DBC généré
et sa provenance sont transmis.

Un même fichier renvoyé ne crée pas de doublon, et ne remplace jamais les
révisions éditées dans le viewer. La provenance du projet indique l'appareil
Android et la révision PSA-RE ; les signaux restent au niveau de confiance
« candidate ». L'enregistrement local et les générations restent possibles
sans connexion réseau.

## HTTPS habituel de Home Assistant — installation groupée depuis 0.2.0

L'app contient maintenant l'intégration `C4 VTS Backend`. Laisser
`install_integration: true` dans sa configuration. Au premier démarrage, elle
copie ses fichiers gérés dans le dossier des intégrations personnalisées de HA,
puis annonce sa présence au Supervisor. **Redémarrer Home Assistant une fois**
si l'intégration n'est pas encore chargée. La découverte crée automatiquement
une entrée unique dans **Paramètres → Appareils et services**.

Si la découverte n'a pas terminé après le redémarrage, utiliser **Ajouter une
intégration → C4 VTS Backend**, puis valider le formulaire sans champs. Ce secours
vise le backend local ; aucune copie de fichier ni clé administrateur HA requise.

Exemple d'URL de réception Android (remplacer le domaine par le vôtre) :

`https://ha.example.org/api/c4_vts/trips`

Elle utilise le HTTPS déjà en service, sans nouveau port ni modification de NPM.
Android conserve son jeton C4, y compris `test` pour les essais explicitement
demandés. Le relais transmet les POST de trajets et, depuis 0.3.0, les captures
vers `/api/c4_vts/captures` : il ne publie pas les
routes de lecture, export ou suppression du backend. L'interface de consultation
reste accessible via Ingress dans HA.

Le relais attend l'enregistrement avant un succès 200/201. Une panne backend,
un faux accusé, une redirection ou une intégration déchargée produit une erreur,
afin qu'Android garde le trajet en attente. Limites : 2 Mio par requête,
64 Kio par réponse, 8 envois simultanés, 10 secondes de réception du corps et
6 secondes d'attente backend après réception.

L'app a accès en écriture au dossier de configuration HA uniquement pour installer
et mettre à jour son intégration. Elle n'édite pas les YAML HA ou son stockage
privé. Un marqueur d'empreintes identifie ses fichiers ; toute modification locale
inattendue bloque leur écrasement. Les versions remplacées sont sauvegardées dans
`/data/integration_backups/`. Une mise à jour des fichiers de l'intégration peut
demander un nouveau redémarrage de HA ; l'app ne le déclenche jamais automatiquement.
La désinstallation de l'app ne supprime pas automatiquement l'intégration : la
retirer dans Appareils et services et supprimer ses fichiers gérés si souhaité.

## Installation locale

1. Copier **le dossier complet `c4_backend`** dans `/addons/` sur HAOS. Les fichiers
   `config.yaml` et `Dockerfile` doivent donc être dans `/addons/c4_backend/`.
   L'archive produite par `package.ps1` contient déjà ce dossier parent.
2. Dans **Paramètres → Applications → Installer une application**, utiliser
   **Rechercher des mises à jour** ou recharger le magasin si l'application locale
   n'apparaît pas. Ouvrir **C4 VTS Backend** et choisir **Installer**.
3. Dans sa configuration, définir `api_token` avec un secret aléatoire privé
   d'au moins 32 caractères. Ne pas utiliser le jeton administrateur HA.
   Pour en générer un sur une machine disposant de Python :
   `python -c "import secrets; print(secrets.token_urlsafe(32))"`.
   Le conserver dans un gestionnaire de mots de passe et le saisir aussi dans Android.
   Pour les essais, la version 0.1.1 accepte aussi exactement `test`, à la demande
   du propriétaire. Ne pas conserver ce jeton prévisible pour une API exposée à Internet.
4. Laisser `mqtt_enabled: true` pour utiliser le Mosquitto HAOS. Ses identifiants
   sont demandés au Supervisor ; aucun mot de passe MQTT à recopier dans le projet.
5. Démarrer l'application, puis ouvrir son interface web. Saisir le jeton pour
   consulter les données. Le jeton est conservé dans ce navigateur jusqu’au bouton
   **Se déconnecter**. **Recharger les données** actualise les listes sans le redemander.

Le backend écoute en HTTP sur son réseau interne, port **8099**. Aucun port de
l'hôte n'est publié par défaut. L'interface Ingress seule ne constitue pas une
URL d'API stable pour Android.

## Save Android et décodage automatique (0.4.0)

Dans le logger Android, **Sauvegarder et envoyer** fige les nouvelles entrées et
lance leur envoi HTTPS immédiatement. La capture peut continuer. Chaque Save
est transmis en blocs de 250 entrées avec une identité stable ; la file locale
conserve les blocs tant que le serveur n’a pas confirmé leur enregistrement.
Un réseau indisponible laisse le Save en attente et la synchronisation le reprend.
L’export CSV reste disponible séparément.

Les Save apparaissent directement dans **Dumps CAN**, avec l’appareil source et
la progression de réception. Aucun import ni bouton de conversion nécessaire.
**Recharger les données** actualise aussi le dump ouvert. Les blocs reçus avant
une interruption sont conservés ; un rejeu ne crée pas un nouveau dump.

Choisir un canal affiche son décodage avec la **DBC enregistrée active** pour
ce canal. Si une seule base correspond exactement au bus, elle est choisie par
défaut ; sinon utiliser le sélecteur. Les sauvegardes suivantes de la base sont
prises en compte au rechargement. La révision utilisée est affichée. Les messages
inconnus et les DLC incorrects restent visibles sans valeurs inventées.
Le brouillon de l’éditeur reste réservé à l’aperçu d’expérimentation.

Supprimer un Save reçu efface également les captures brutes qui le composent.
La suppression reste mémorisée pour qu’un retry après perte d’accusé ne le recrée pas.

## Éditeur DBC (0.3.0)

Dans **DBC**, créer une base pour un bus logique, ou importer un fichier `.dbc`.
Sélectionner un message puis un signal pour éditer son placement dans la grille
de bits, son ordre Intel/Motorola, son signe, facteur, offset, unité, valeurs
énumérées et multiplexage. Les noms suivent la syntaxe DBC. Une sauvegarde crée
une révision immuable ; restaurer une version crée une nouvelle révision.
L’export DBC conserve les attributs importés. L’archive JSON contient aussi les
notes de source/confiance et l’historique.

Dans **Dumps CAN**, importer un CSV exporté par Android ou un fichier candump
classique après consentement au stockage brut. Les captures déjà synchronisées
s’ouvrent aussi depuis **Trajets**. Choisir explicitement le canal ; un même ID
sur deux canaux ou en standard/étendu reste distinct. Associer le dump à une
révision pour retrouver la référence utilisée. L’aperçu applique le brouillon
courant sans le sauvegarder et présente les erreurs de DLC/multiplexage.

Limites : DBC 1 Mio / 1 000 messages, CAN classique 0–8 octets ; dumps 8 Mio /
100 000 enregistrements / 32 canaux. CAN FD et RTR sont refusés explicitement.
Les listes de trames et aperçus sont paginés, avec le total affiché.
Le multiplexage à un niveau est pris en charge ; les sélecteurs imbriqués sont
refusés avant construction des décodeurs.
Les données simulées et les hypothèses de signaux ne constituent pas une
validation sur véhicule. Aucune commande CAN n’est émise.

Projets et révisions sont dans SQLite ; sources et trames normalisées des dumps
dans `/data/editor/dumps/`. Les sauvegardes HA de l’app les incluent. La suppression
d’un dump efface réellement ses fichiers ; si le stockage est verrouillé, elle
reste en attente et reprend au redémarrage. Cette version inclut aussi les
fichiers du relais de captures Android : l’intégration passe aussi en 0.3.0.
Un redémarrage de Home Assistant charge la nouvelle route de réception.

Toutes les routes `api/v1/editor/` restent privées dans Ingress, avec le jeton C4.
Le relais HTTPS public des trajets reste inchangé.

## Autre possibilité : accès HTTPS avec Nginx Proxy Manager

Cette alternative n'est pas nécessaire avec l'intégration groupée décrite ci-dessus.

Vérifier d'abord la configuration de l'instance : la présence de Nginx Proxy Manager
ne prouve pas qu'il termine déjà le HTTPS de `ha.example.org`.

Deux possibilités, à choisir selon le routage existant :

- Hôte dédié, par exemple `canorama.example.org` **si son DNS et son certificat sont
  configurés** : router vers l'adresse interne du backend et le port 8099.
  Le nom Supervisor attendu pour une installation locale est
  `local-c4-vts-backend` ; vérifier qu'il est résolu depuis Nginx Proxy Manager.
- Route dédiée sur le domaine existant, par exemple `/c4/` : retirer ce préfixe
  avant transmission au backend. Préserver les routes existantes de HA.

Configurer TLS avec certificat valide et une limite de corps au moins égale à
`2m`. Transmettre l'en-tête `Authorization` et ne pas activer de cache pour l'API.
Le backend limite lui-même le corps à **2 Mio**, même sans Content-Length.
Ne pas exposer directement le port HTTP sur Internet.

Si le proxy ne peut pas résoudre le conteneur, un port hôte peut être configuré
dans la section Réseau de l'application et ciblé depuis le réseau local. Cette
option élargit l'accès réseau : ne l'activer qu'après vérification du routage et
du pare-feu. Le jeton reste requis même en HTTP interne et via Ingress.

## Réglage Android

Dans **Réglages → Configurer la synchronisation HTTPS**, saisir :

- le préfixe HTTPS de Home Assistant, par exemple `https://ha.example.org`, ou
  `https://ha.example.org/c4` si le routage de l'intégration utilise ce préfixe ;
- le jeton privé de cette application HAOS.

Android construit les suffixes `/api/c4_vts/trips`, `/api/c4_vts/captures` et
`/api/c4_vts/dbcs`. Ne pas saisir une route interne `/api/v1/` : elle appartient
au backend, derrière le relais de l'intégration. L'ancienne adresse complète
finissant par `/api/c4_vts/trips` reste acceptée.

L'application Android envoie les trajets terminés en attente toutes les 30 secondes
environ. Sans réseau ou en cas d'erreur, ils restent dans SQLite sur Android.
Le backend déduplique par `(device_id, id)` même après redémarrage. Un rejeu identique
répond 200 ; une création 201 ; un contenu différent pour le même identifiant 409.
Android n'efface l'état « en attente » qu'après un code 2xx.

**Les trajets actuels viennent du simulateur**, et sont publiés comme tels.
Le champ `source: vehicle`, lorsqu'il sera envoyé par une future acquisition réelle,
reste une déclaration de l'émetteur, pas une validation du décodage CAN.

## API v1

Toutes les routes `/api/` exigent `Authorization: Bearer <jeton>`. Il n'existe
aucun contournement par les en-têtes Ingress. `/health` ne révèle que version/état,
et `/` sert l'interface vide. Les réponses ne sont pas mises en cache.

| Méthode | Route | Fonction |
|---|---|---|
| POST | `/api/v1/trips` | Recevoir un trajet Android |
| GET | `/api/v1/trips?limit=100&offset=0` | Trajets, plus récents d'abord |
| POST | `/api/v1/captures` | Statistiques CAN, échantillons facultatifs |
| GET | `/api/v1/captures?limit=20&offset=0` | Captures paginées |
| POST | `/api/v1/captures/{device_id}/{id}/annotations` | Annoter une capture |
| GET | `/api/v1/export` | Toutes les données et annotations en JSON |
| DELETE | `/api/v1/trips/{device_id}/{id}` | Supprimer un trajet |
| DELETE | `/api/v1/captures/{device_id}/{id}` | Supprimer capture, fichier et annotations |

Si un fichier est verrouillé ou inaccessible pendant une suppression, l'API
répond **503** et conserve une intention de suppression durable. Réessayer la même
requête après avoir rétabli l'accès au stockage ; le redémarrage tente aussi de
terminer les suppressions interrompues. Les captures en cours de suppression ne
sont plus proposées à la lecture/export, mais leurs fichiers peuvent encore être
présents jusqu'à réussite. Un **204** confirme la suppression effective du fichier.

Format Android accepté (timestamps Unix en **millisecondes**) :

```json
{"device_id":"radio-123","id":7,"started":1796166000000,"ended":1796169600000,"distance_km":50.0,"fuel_litres":3.5,"complete":true}
```

L'en-tête facultatif `Idempotency-Key` doit être exactement `device_id-id`, comme
dans le client Android existant. Les identifiants d'appareil acceptent seulement
lettres ASCII, chiffres, tirets et underscores, sur 1 à 64 caractères.
Les champs inconnus, nombres négatifs/non finis et temps inversés sont rejetés.
Distance, carburant et période estimée sont bornés à un milliard dans leur unité.
Un résultat dérivé non représentable est signalé comme indisponible.

Exemple de capture statistique :

```json
{"device_id":"radio-123","id":3,"started":1796166000000,"ended":1796169600000,"frames":[{"bus":"Confort","can_id":416,"extended":false,"dlc":4,"count":100,"period_ms":100.0}]}
```

CAN classique, au plus 10 000 statistiques par capture, DLC 0–8 ; identifiants
11 bits ou 29 bits si `extended: true`. Pour ajouter `samples: ["01020304"]`,
inclure explicitement `raw_consent: true` à la racine. Chaque échantillon doit
contenir exactement DLC octets hexadécimaux ; 16 échantillons maximum par signature.
Le consentement n'est jamais déduit de la présence des données.

Annotation : `{"text":"Bouton volume observé","confidence":"candidate"}`.
Les niveaux sont `observation`, `candidate`, `confirmed` ; ce sont des libellés
manuels. Le backend ne déclare pas de correspondance CAN automatiquement.

## Capteurs Home Assistant

Activer l'intégration MQTT et sa découverte. Les capteurs du premier appareil
apparaissent après son premier trajet reçu : distance, carburant, durée, vitesse
moyenne, consommation, date de fin et **source** du dernier trajet.
Ils décrivent le dernier trajet chronologique, pas la dernière requête reçue.
Une consommation/vitesse moyenne incomplète ou sans distance/durée est indisponible.
Les capteurs ne sont pas des compteurs kilométriques cumulés.

Topics retained : `homeassistant/sensor/c4_vts_<appareil>/.../config`,
`c4_vts/<appareil>/last_trip`, `c4_vts/backend/availability`.
La disponibilité concerne le backend, **pas la présence du véhicule**.
Republication toutes les 30 secondes et après reconnexion ; les trajets reçus
restent stockés même si MQTT est en panne. Après suppression, l'état retained
est recalculé au prochain cycle, et devient inconnu si aucun trajet ne reste.
L'identifiant de l'appareil est conservé dans une petite table technique pour
permettre cette remise à zéro. Les sauvegardes HA et l'historique déjà enregistré
par Recorder ne sont pas effacés par l'API du backend.
Si les identifiants ou l'adresse du broker changent, redémarrer le backend pour
redemander sa configuration au Supervisor.

## Sauvegarde et jeton

Les données sont dans `/data/c4.sqlite3` et `/data/captures/*.json`, inclus dans
les sauvegardes de l'application. `backup: cold` demande au Supervisor d'arrêter
l'application pendant la sauvegarde pour assurer la cohérence fichiers/base.

Changer `api_token`, enregistrer et redémarrer l'application révoque immédiatement
l'ancien jeton après le redémarrage ; mettre aussi à jour Android. Ce backend
personnel n'offre pas de comptes ou permissions par appareil. Aucune valeur de
jeton ni d'identifiant MQTT n'est écrite dans les journaux applicatifs.

## Périmètre de cette livraison

Ni éditeur DBC, ni apprentissage statistique, ni transfert automatique CAN depuis
Android. Les routes de captures permettent déjà une ingestion volontaire via API.
Aucune commande CAN, aucun VIN/GPS/audio requis. La validation sur la voiture,
la construction du conteneur sur HAOS et le test HTTPS distant restent nécessaires
avant de considérer l'installation comme opérationnelle.
