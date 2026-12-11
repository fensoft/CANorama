# Installation sur HAOS

## Connexion MCP multi-appareils (0.11.8)

Une même connexion MCP peut recevoir l’accès à plusieurs appareils appairés,
sélectionnés explicitement dans **Assistant IA → Appareils accessibles**.
La sélection est un réglage de partage, distinct du compte courant de l’atelier.
Elle ne déplace ni ne fusionne aucune capture, sauvegarde ou proposition.

Les nouveaux accès OAuth et clés manuelles reprennent cette sélection lors de leur
autorisation. Les connexions existantes gardent leurs appareils jusqu’à modification
explicite de **Appareils autorisés** sur la connexion concernée. L’édition d’un accès
OAuth concerne aussi sa famille de renouvellement, sans réactiver un accès révoqué.
La clé de configuration historique reste mono-appareil ; utiliser OAuth ou une clé
manuelle pour un nouveau partage multi-appareils. Aucun appareil n’est ajouté
automatiquement lors d’un nouvel appairage, et aucun joker n’est accepté.

Pour l’IA, `list_accounts` retourne uniquement les appareils autorisés à son jeton.
Les outils de données privées acceptent `account_id` : il est obligatoire si la
connexion couvre plusieurs appareils et reste facultatif pour une connexion
mono-appareil. Les DBC communes et le catalogue ne nécessitent pas cette sélection.
Les listes et documents privés identifient leur appareil ; la pagination reste
propre à celui-ci. Une demande pour un appareil non autorisé est refusée.

Un brouillon de dashboard a un seul appareil destinataire, désigné par `account_id`.
Sa sauvegarde de référence appartient à cet appareil. Les preuves peuvent citer
les captures d’un autre appareil également autorisé, en indiquant son `account_id`
dans chaque élément `evidence`. Cette autorisation ne prouve pas qu’il s’agit du
même véhicule : l’IA doit conserver la provenance et justifier toute correspondance.
Les décisions restent exclusivement humaines dans Home Assistant et créent une copie.

Le compte courant affiché dans **Propositions IA** reste celui de la session.
L’ajout de plusieurs appareils à un jeton ne réintroduit pas de sélecteur
« Compte à examiner » dans cette page.

## Prompt pour les propositions IA

La page **Propositions IA** contient un prompt complet à copier dans le client IA
connecté au MCP. **Copier le prompt** utilise le presse-papiers ; si le navigateur
ou l’iframe le bloque, le texte s’affiche pour une copie manuelle. Aucune analyse,
transmission de données ou écriture de proposition n’est lancée par ce bouton.

Le prompt est limité aux changements ciblés des dashboards existants, justifiés
par les données réellement reçues. La DBC sert de dictionnaire, jamais de liste
de signaux supposés présents. Sans capture réelle accessible ou sans dashboard
de référence, aucun nouveau brouillon de dashboard ne doit être déposé. Les
anomalies DBC peuvent être signalées, mais aucun correctif DBC n’est à proposer.

Le dépôt de brouillons est inclus dans toute connexion authentifiée au compte,
y compris les clés et autorisations OAuth existantes. Aucune case ni permission
supplémentaire n’est nécessaire. L’authentification, les comptes autorisés, les
expirations et les révocations restent contrôlés. L’acceptation ou le refus d’un
brouillon reste réservé à l’utilisateur dans Home Assistant.

OAuth conserve son scope de connexion `canorama.read` pour compatibilité. L’ancien
scope additionnel `canorama.proposals` reste accepté par les anciens clients,
mais il est normalisé au scope de connexion et n’est plus une condition du dépôt.
Aucun scope supplémentaire n’est à renseigner dans la configuration Codex.

Une erreur **Insufficient scope** peut provenir d’un serveur exécutant encore
l’ancienne version : les modifications locales non déployées ne changent pas
son comportement. Aucune proposition refusée n’est enregistrée.

## Compte courant uniquement (0.11.6)

**Propositions IA** utilise le compte authentifié, sans sélecteur « Compte à
examiner ». Aucun choix historique ou accès sans compte n'est disponible.
Le jeton global reste limité à la gestion et aux DBC communes ; les données
privées nécessitent une session ou un appareil appairé. Les droits MCP existants
restent attachés au compte autorisé, sans réattribution automatique.

À la mise à niveau, les anciens enregistrements sans propriétaire, leurs captures,
dumps, annotations, favoris et propositions sont supprimés. Les anciennes copies
SQLite de migration sont aussi nettoyées sans effacer leurs lignes attribuées.
Les archives de dashboard sans appareil appairé et les anciens droits sans compte
sont retirés. Les DBC partagées et toutes les données attribuées sont conservées.
Les routes de réattribution globale ont été supprimées ; les seules correspondances
conservées permettent aux appareils déjà autorisés de terminer leurs lots attribués
et de recevoir les accusés de réception idempotents.

## Connexion OAuth et onglet Avancé (0.11.5)

Assistant IA ouvre par défaut **Connexion OAuth** : activation, configuration
OAuth et demandes d’autorisation. Le sous-onglet **Avancé** regroupe réseau, test
public, clés personnelles et leur guide Windows, applications enregistrées et
outils de tableau de bord. Aucun accès existant ni réglage n’est modifié par
un changement d’onglet. Revenir à OAuth efface la nouvelle clé affichée.

## Dernière DBC et connexion guidée (0.11.4)

L'éditeur mémorise uniquement l'identifiant de la dernière base effectivement
ouverte, dans ce navigateur et pour le compte authentifié. Après reconnexion ou
actualisation, il charge sa dernière révision serveur. Aucun brouillon ou contenu
DBC n'est mis en cache et une restauration ne remplace jamais un brouillon ouvert.
Une base supprimée est oubliée ; une erreur réseau temporaire conserve le choix.
Changer de compte n'ouvre pas le choix d'un autre compte et la liste n'est jamais
utilisée pour deviner une première sélection. Le stockage navigateur bloqué ne
doit pas empêcher l'utilisation manuelle de l'éditeur.

La première section de **Assistant IA** regroupe l'activation et le compte
courant. L'adresse HA reste reprise automatiquement mais son champ est masqué
dans l’onglet **Avancé**, fermé par défaut ; le repli manuel reste
disponible hors HA ou si l'URL externe n'est pas configurée.

### Après création d'une clé personnelle

La clé authentifie Codex auprès de CANorama ; ce n'est pas une clé API OpenAI.
Sur le **PC Windows où Codex s'exécute**, ouvrir PowerShell :

```powershell
$env:CANORAMA_MCP_TOKEN = Read-Host 'Collez la clé CANorama'
[Environment]::SetEnvironmentVariable('CANORAMA_MCP_TOKEN', $env:CANORAMA_MCP_TOKEN, 'User')
```

Coller la clé dans l'invite locale, pas dans la commande, une URL ou une conversation.
Ajouter ensuite la configuration affichée par CANorama dans la configuration MCP
de Codex ; elle contient l'adresse MCP et `bearer_token_env_var = "CANORAMA_MCP_TOKEN"`,
jamais la clé elle-même. Fermer complètement puis relancer Codex/VS Code pour
reprendre l'environnement, puis demander « Liste les DBC disponibles via CANorama ».
Si Codex s'exécute sur un autre hôte, c'est l'environnement de cet hôte qu'il faut
configurer. Les [options officielles Codex](https://learn.chatgpt.com/docs/extend/mcp?surface=cli)
décrivent la configuration HTTP et la variable Bearer.

OAuth reste le parcours recommandé sans clé manuelle : ajouter l'adresse une
fois, s'authentifier depuis Codex puis approuver la demande dans HA.

## Rafraîchissement silencieux Assistant IA (0.11.3)

Le rafraîchissement périodique met à jour les listes en arrière-plan sans griser
les boutons ni les champs. Les vraies actions utilisateur gardent leur verrou
jusqu'à leur réponse et leur mise à jour finale. Les requêtes automatiques ne se
chevauchent pas et leurs réponses obsolètes ne remplacent pas le résultat d'une action.
Le correctif s'installe avec `c4_backend-0.11.3.zip`, sans changement de données ou
de droits et sans redémarrage global HA nécessaire pour ces ajustements d'interface.

## CANorama et valeurs de session (0.11.2)

L'app et son panneau s'appellent **CANorama**. Utiliser `c4_backend-0.11.2.zip` :
le slug `c4_vts_backend`, le domaine `c4_vts`, les routes et les données restent
inchangés ; ne pas désinstaller ni créer un second add-on pour ce renommage.

Après connexion, **Assistant IA** et **Propositions IA** prennent le compte
effectivement authentifié dans cette session. Il est résolu côté serveur, pas
deviné depuis la première ligne des comptes. Une session restaurée refait cette
résolution ; déconnexion ou changement de compte annule les anciens résultats.

L'adresse publique est issue du réglage réseau **URL externe** de Home Assistant
(`external_url`) lorsque l'atelier est ouvert dans HA. Aucun fallback automatique
ne prend le Host, l'URL d'Ingress ou une origine arbitraire. Si ce réglage est
absent ou que l'atelier est ouvert hors de HA, la saisie manuelle reste disponible.

Ce sont des valeurs de formulaire : elles n'activent pas le MCP et ne modifient
pas rétroactivement les comptes des clés/autorisations existantes. Enregistrer
explicitement les réglages pour modifier la configuration de partage.

## Correctif de chargement HA (0.11.1)

Utiliser `c4_backend-0.11.1.zip` à la place de 0.11.0. Ce correctif supprime le
doublon OPTIONS des vues OAuth : Home Assistant installe lui-même les routes de
preflight/CORS. Reconstruire l'add-on puis redémarrer HA. Aucun changement de
stockage, de compte ou de droits ; les fonctions 0.11.0 ci-dessous sont conservées.

## Propositions IA et couverture DBC (0.11.0)

Installer `c4_backend-0.11.0.zip`, reconstruire/redémarrer l'add-on puis redémarrer
Home Assistant pour charger le relais MCP **0.11.0**, notamment le challenge de
permissions sur HTTP 403. Les bases, captures, backups et autorisations existants
sont conservés ; le dépôt de brouillons est maintenant inclus dans toute connexion
autorisée, sans modifier les règles d’acceptation humaine.

### Déposer et examiner une proposition

Les outils `list_proposals`, `read_proposal` et `submit_proposal` complètent le MCP.
Seul le dernier écrit, et uniquement un **brouillon en attente**. Il ne crée ni
backup définitif, ni révision DBC active, ni émission CAN. Le brouillon contient
un titre, une explication, la DBC et sa révision figée, les preuves éventuelles,
la validation, un aperçu représentatif pour les dashboards et un résumé des écarts.
Les preuves référencent uniquement les captures du compte, avec index vérifiés et
empreinte des données au moment du dépôt ; une capture ultérieurement complétée
ne devient pas rétroactivement la preuve initiale.

Toute connexion MCP authentifiée peut déposer un brouillon pour son compte.
Cela inclut les clés existantes, la clé configurée et les autorisations OAuth
déjà émises. Aucun droit distinct n’est demandé ; les anciens noms de scopes
restent compatibles. Le dépôt ne donne jamais accès à l’acceptation ou aux
données d’un autre compte. Les décisions restent réservées à Home Assistant.

Dans **Propositions IA**, ouvrir le brouillon du compte courant, examiner
l'explication, les preuves, la comparaison et le contenu complet, puis :

- **Accepter un dashboard** crée une nouvelle sauvegarde nommée dans le compte.
  L'application Android garde son tableau courant ; restaurer explicitement la
  copie via son écran habituel, avec prévisualisation et possibilité d'annulation.
- **Accepter une DBC** crée un nouveau projet distinct, révision 1, dans l'éditeur
  DBC commun. La base/révision d'origine n'est pas modifiée ; les signaux nouveaux
  ou modifiés restent candidats, sans auto-validation de leur signification.
- **Refuser** garde la proposition et sa décision sans créer de copie.

La décision et sa copie sont enregistrées atomiquement. Rejouer la même décision
renvoie le même reçu sans créer de doublon ; une décision contraire sur une
proposition déjà traitée renvoie un conflit. Aucun outil MCP d'acceptation/refus
n'est exposé. Ces routes HA restent réservées à Ingress/administrateur, même
lorsque le client IA possède le droit de dépôt.

Un `request_id` UUID canonique identifie le dépôt : même compte et même requête
renvoient la même proposition ; réutiliser l'identifiant avec un contenu différent
est refusé. Pour une DBC, `messages` contient les messages complets à ajouter ou
remplacer par identité standard/étendue, tout le reste étant conservé depuis la
révision de référence. Pour un dashboard, `document` contient la proposition JSON
et `base_backup_id` peut désigner une sauvegarde du compte pour la comparaison.

Limites : contenu 128 Kio, requête normalisée 192 Kio, revue stockée 256 Kio,
32 messages DBC modifiés, 16 références de preuve et huit index par référence.
L'analyse des preuves est limitée à 200000 enregistrements et refuse le dépassement.
Le résumé des différences affiche au plus 100 changements en indiquant le total
et l'abrègement ; le contenu complet de la proposition reste consultable. Ces
limites ne permettent pas de déposer silencieusement une proposition partielle.

### Rapport de couverture

L'outil **`dbc_coverage`** et la rubrique **Couverture de la base DBC** comparent une
DBC/révision explicites avec 1 à 16 captures du compte sélectionné. Choisir la base,
les captures et une rubrique : **Messages DBC**, **Signaux DBC**, **Trames inconnues**,
**Longueurs incompatibles**, **Pistes à examiner**. Les captures plus anciennes sont
accessibles avec **Charger d'autres captures**. Le bus doit correspondre exactement ;
aucune supposition ne fusionne Confort, Chargeur CD, LS.CONF ou un canal arbitraire.

Le résumé porte sur toutes les trames filtrées, pas seulement la page affichée.
Les rubriques distinguent :

- Messages et signaux observés ou sans échantillon décodé.
- Signatures CAN inconnues, identités standard/étendues séparées.
- DLC incorrects, erreurs de décodage, valeurs indisponibles/non finies et signaux
  multiplexés inactifs, qui ne sont pas assimilés à une définition absente.
- Confiance candidate/inconnue déjà stockée dans les signaux ; le rapport n'invente
  pas une signification et ne promeut pas le niveau de confiance.

Chaque page répète les totaux, la DBC figée, les filtres et les empreintes des
snapshots, ainsi que les avertissements et l'état d'envoi complet/partiel des captures.
Les empreintes incluent aussi ces métadonnées : une finalisation sans nouvelle
trame est donc détectée. L'interface refuse de poursuivre la pagination si les captures ont
changé et invite à recalculer. En MCP, comparer `snapshots[].sha256` entre les
pages et recommencer en cas de changement. Les preuves sont limitées à huit avec
compteur total et indicateur d'abrègement, sans échantillonnage des statistiques.

Bornes : 100000 enregistrements par dump, 200000 au total, deux millions
d'évaluations de signaux, pages de 100 résultats maximum. Un dépassement refuse
le rapport sans résultats partiels. **Non observé signifie seulement non observé
dans les captures/filtres choisis**, pas absent du véhicule ni mal défini.

## Assistant IA MCP (0.10.0)

Installer `c4_backend-0.10.0.zip`, reconstruire/redémarrer l'add-on puis redémarrer
Home Assistant pour charger les nouveaux relais de l'intégration **0.10.0**.
Conserver les données et la configuration. Aucune installation sur HA n'est
effectuée par les vérifications locales du dépôt.

### Configuration depuis Home Assistant

1. Ouvrir l'atelier depuis **Ingress Home Assistant**, sélectionner un compte,
   puis l'onglet **Assistant IA**.
2. Cocher les **appareils accessibles** et vérifier l'origine HTTPS publique issue
   des réglages HA, puis activer et enregistrer. Le repli manuel se trouve dans
   **Avancé** (par exemple `https://ma-maison.example`, sans chemin).
3. Le panneau affiche l'adresse MCP et une configuration Codex à copier. Le bouton
   **Tester la connexion publique** effectue réellement un ping HTTPS authentifié
   depuis l'add-on, avec une clé temporaire expirant en 60 secondes puis révoquée.
   Ce test ne prouve pas l'accessibilité depuis le cloud d'une autre application.
4. Connecter l'application IA, puis vérifier son nom et son **adresse de retour**
   dans les demandes d'autorisation avant d'approuver les appareils cochés.

Le panneau de gestion n'est pas accessible avec un jeton d'appareil, une simple
session navigateur hors Ingress, ou un jeton MCP. Les modifications exigent un
en-tête dédié en plus des droits Ingress/administrateur. Ne pas exposer les routes
`/api/v1/mcp-admin` dans un proxy public.

Les réglages et autorisations sont stockés localement dans SQLite. Après le premier
enregistrement dans le panneau, **ces réglages prennent la priorité** sur les options
MCP V1 au redémarrage. Le jeton configuré V1 continue de fonctionner jusqu'à sa
révocation explicite ; révoqué dans le panneau, il reste désactivé. Préférer une
nouvelle clé générée dans le panneau pour son remplacement. Désactiver le MCP dans
ce panneau bloque toutes les clés et autorisations OAuth, sans supprimer les données.

Une clé personnelle est affichée **une seule fois**, en mémoire de la page, et expire
après 90 jours. Copier sa valeur dans l'environnement du client, pas dans le dépôt.
Les clés/token OAuth sont conservés sous forme d'empreintes uniquement. Chaque
autorisation garde sa liste d'appareils ; changer la sélection par défaut prépare
les **prochains** accès, sans modifier ceux déjà accordés. Utiliser **Connexions
existantes → Appareils autorisés** pour modifier un accès précis, ou le révoquer.
Changer l'origine HTTPS invalide les autorisations OAuth
existantes pour ne jamais changer silencieusement leur audience.

### OAuth et applications compatibles

Le serveur propose OAuth code d'autorisation + **PKCE S256** pour clients publics,
sans secret client, avec scope unique `canorama.read`. La page ouverte par le client
attend une approbation dans **Assistant IA** ; elle ne permet pas de choisir elle-même
un propriétaire ni de se connecter avec le token Android/HA. La demande expire en
10 minutes et le code est à usage unique pendant 2 minutes. Les access tokens
expirent après 1 heure ; les refresh tokens après 30 jours et sont remplacés à chaque
utilisation. Le rejeu d'un refresh token révoque sa famille d'autorisation.

Découverte publique (routes dédiées sur le même HTTPS HA) :

- `/.well-known/oauth-protected-resource/api/c4_vts/mcp`
- `/.well-known/oauth-authorization-server/api/c4_vts/oauth`
- `/api/c4_vts/oauth/register`, `/authorize`, `/wait`, `/token`, `/revoke`

Les réponses 401 du MCP annoncent la découverte dans `WWW-Authenticate`. Les clients
s'enregistrent avec **DCR**, puis envoient la même URI `resource` et la même adresse
de retour pendant tout l'échange. Pas de callback générique, wildcard, token dans
l'URL, redirection implicite ou passage de cookies HA. Les inscriptions jamais
autorisées expirent/peuvent être évincées ; elles ne bloquent pas définitivement
les 128 places du registre. Les clients ayant reçu un consentement ne sont pas évincés.

Le flux complet est testé avec le SDK MCP Python officiel (découverte, DCR,
consentement, échange PKCE puis appel d'outil). Codex peut utiliser ce flux ou
le Bearer manuel V1. **Pas de promesse universelle pour toutes les interfaces IA** :
le client doit accepter Streamable HTTP et OAuth public avec DCR (ou une clé
personnelle). Le chargement distant de documents CIMD, les clients confidentiels
et les identifiants spécifiques à un fournisseur ne sont pas implémentés. Un
client cloud doit pouvoir joindre l'URL HTTPS et les deux routes de découverte ;
vérifier le proxy externe s'il filtre `/.well-known/`.

La configuration OAuth Codex est simplement :

```toml
[mcp_servers.canorama]
url = "https://<adresse-HA>/api/c4_vts/mcp"
tool_timeout_sec = 45
```

Le mode clé personnelle reste disponible avec `bearer_token_env_var = "CANORAMA_MCP_TOKEN"`.
Ne pas configurer un Bearer révoqué en même temps qu'OAuth. Voir les [options MCP
officielles](https://learn.chatgpt.com/docs/extend/mcp?surface=cli).

### Analyses avancées et preuves

Les nouveaux outils sont `signal_statistics`, `signal_timeseries`, `compare_marker`,
`correlate_channels` et `detect_signal_patterns`. Fournir des sélecteurs explicites
de signal DBC (`kind:signal`, bus, identité CAN standard/étendue, nom), ou d'octet/bit
brut (`kind:byte|bit`, `byte_index`, `bit_index` LSB=0). Les signaux décodés exigent
un `project_id` et une **révision figée**, avec bus exactement identique.

- Statistiques complètes sur les échantillons sélectionnés, couverture/rejets,
  min/max/moyenne/quantiles, transitions, périodes et index de preuves.
- Série temporelle paginée, maximum 2000 points par réponse. Réduire `limit` si la
  réponse MCP dépasse 1 Mio ; aucune donnée n'est supprimée silencieusement.
- Avant/après un marqueur identifié par index, session et bus, dans une fenêtre
  temporelle explicite ; aucune comparaison entre sessions par simple proximité.
- Corrélations sur au plus 16 sélecteurs/120 paires, appariement temporel unique
  dans la même session et tolérance explicite, sans interpolation. Trois paires
  minimum ; les limites de couverture et l'agrégation des sessions sont signalées.
- Compteurs +1 (bouclage seulement avec modulus explicite), séquences figées et
  valeurs atypiques médiane/MAD : **hypothèses**, pas diagnostic ni sens d'un signal.

Limites générales : 32 sélecteurs, 100000 enregistrements et 200000 observations
sélectionnées par appel. Un dépassement refuse l'analyse plutôt que retourner des
statistiques partielles. Les preuves sont bornées et signalées comme telles. Les
grands entiers restent exacts dans les séries/comparaisons ; leurs agrégats float64
sont explicitement marqués approximatifs. Les manques de timestamp, valeurs non
finies, DLC incompatibles et branches multiplexées inactives sont comptabilisés.

### Backups locaux et propositions de dashboards

Le code Android confirme que **Fichier local** exporte déjà un document
`CANorama.dashboard`, identique au format des backups conservés localement dans
SQLite par l'add-on. Aucun fichier utilisateur local n'a été trouvé dans le dépôt
lors de la recherche bornée ; les données privées de l'autoradio ne sont pas
accessibles depuis ce projet et ne sont pas devinées.

`list_dashboard_backups` et `read_dashboard_backup` lisent les snapshots du compte
appairé, y compris au-delà des 100 premiers. Le téléchargement est paginé sur le
texte exact : concaténer les blocs, conserver BOM/espaces/sauts de ligne et vérifier
SHA-256 sur UTF-8. Ce sont des **sauvegardes**, pas la preuve du dashboard actuellement
affiché sur Android. Seules les sauvegardes attribuables à un appareil appairé
sont conservées et exposées.

Dans **Assistant IA → Avancé → Tableau de bord local**, choisir un export JSON du PC,
puis cliquer sur **Importer une copie dans le compte courant**. Rien n'est importé à la
simple sélection du fichier ; le texte exact est validé, une copie immuable reçoit
un UUID lié au compte, au contenu et au nom, puis le MCP peut la consulter. Réessayer
le même import ne crée pas de doublon et ne remplace jamais un document. Aucun chemin
arbitraire n'est accepté par l'API ou le MCP.

La validation contrôle maintenant les champs Android, rendus, tailles, types,
déclencheurs, sources runtime connues, entrées des panneaux, recettes de conversion
et leurs dépendances, conditions et gardes, ainsi que l'empreinte DBC/bus explicites.
La syntaxe des recettes est vérifiée **sans les exécuter**. Les types obsolètes sont
refusés par prudence et les sources/champs manquants ne reçoivent pas de fausses valeurs.

`preview_dashboard` (également disponible dans le panneau) produit un **schéma SVG
représentatif** d'une page : grille et dimensions, cadrans/jauges/barres/voyants,
sans inventer de mesures. Les fenêtres flottantes sont résumées, pas déclenchées.
Les textes sont échappés et le SVG affiché comme image inerte. Ce n'est pas le
moteur de rendu Android : vérifier le rendu final et les significations véhicule
sur l'appareil avant tout remplacement. Le MCP reste sans écriture sur les DBC,
dashboards Android, captures ou bus CAN.

### Vérifications locales

```powershell
uv run --python 3.13 --with-requirements requirements-test.txt --with mcp==1.30.0 python -m pytest -q
```

Les tests UI ciblés sont `tests/editor_mcp.cjs` (Node), avec les régressions de
navigation et d'adresses favorites existantes. Régénérer le catalogue à partir
des sources Android après leur évolution : `uv run --python 3.13 python tests/export_dashboard_catalogue.py`.

## Assistant IA MCP (0.9.0)

### Installation et activation

Installer `c4_backend-0.9.0.zip`, reconstruire/redémarrer l'add-on puis redémarrer
Home Assistant pour charger l'intégration **0.9.0**. Conserver la configuration et
le stockage existants. Aucun port hôte supplémentaire à ouvrir.

Le serveur MCP est **désactivé tant que `mcp_token` est vide**. Ajouter dans la
configuration de l'add-on, en conservant les autres options :

```yaml
mcp_token: "<jeton aléatoire dédié de 32 à 256 caractères ASCII sans espace>"
mcp_account_id: "<id du compte C4 autorisé, 32 caractères hexadécimaux>"
```

Générer le jeton localement, par exemple `uv run --python 3.13 python -c "import
secrets; print(secrets.token_urlsafe(32))"` (sur une seule ligne). Ne pas réutiliser
`api_token`, un token Android, un token HA ou une session navigateur ; ne pas
commettre le jeton dans le dépôt ni le mettre dans une URL.

Pour trouver l'identifiant du compte, ouvrir l'onglet **Appairage** via Ingress :
la réponse réseau de `GET api/v1/access`, visible dans les outils développeur du
navigateur, contient `accounts[].id`. Choisir le compte propriétaire des dumps.
Ce n'est **pas** `device_id`, ni l'identifiant d'un utilisateur Home Assistant.
Aucun mode sans compte ou tous-comptes n'existe. Un compte supprimé rend son
accès MCP invalide.
Les DBC restent communes comme dans l'éditeur existant.

Le jeton MCP ne fonctionne pas sur les APIs d'écriture. Pour révoquer l'accès,
vider `mcp_token` puis redémarrer l'add-on ; pour le renouveler, remplacer sa valeur
dans l'add-on et dans le client. Aucune nouvelle donnée n'est envoyée à une IA tant
qu'un client ne se connecte et n'appelle les outils. Les résultats qu'il lit peuvent
être transmis à son fournisseur de modèle : le traitement local des statistiques
n'équivaut pas à une IA entièrement locale.

### Connexion depuis Codex

Dans la configuration MCP de Codex, déclarer :

```toml
[mcp_servers.canorama]
url = "https://<adresse-HA>/api/c4_vts/mcp"
bearer_token_env_var = "CANORAMA_MCP_TOKEN"
tool_timeout_sec = 45
```

Fournir `CANORAMA_MCP_TOKEN` dans l'environnement du processus qui lance le client
(VS Code/Codex), avec la même valeur que `mcp_token`, puis relancer ce processus
si nécessaire. Ce guide n'installe pas automatiquement le serveur dans le client.
Voir la [configuration officielle Codex](https://learn.chatgpt.com/docs/extend/mcp?surface=cli).

Exemple de demande : « Lis la DBC et les dumps de mon compte. Compare les captures,
sépare observations et hypothèses, puis propose un dashboard CANorama et trois
évolutions utiles. Cite les dumps, index de trames et révisions DBC utilisés. »

### Outils et pagination

| Outil | Fonction |
| --- | --- |
| `list_dbcs` | Inventaire des DBC communes et dernière révision |
| `read_dbc` | Messages et signaux, commentaires, unités, énumérations, confiance |
| `read_signals` | Pagination indépendante des signaux, filtre par identité CAN |
| `export_dbc` | Texte DBC exact par blocs de caractères et son SHA-256 |
| `list_dumps` | Inventaire des dumps du seul compte configuré |
| `read_dump` | Métadonnées, trames, marqueurs, annotations et décodage facultatif |
| `analyze_dump` | Comptages, DLC, période médiane, masque de bits variables, couverture DBC |
| `compare_dumps` | Signatures ajoutées/absentes/communes, différences de payloads/statistiques |
| `dashboard_catalogue` | Types Android, dimensions par défaut et format des sources |
| `validate_dashboard` | Grille, types, sources DBC, empreintes, gardes, conditions et favoris, sans sauvegarde |

Les listes utilisent `offset`, `limit` et `next_offset` (null à la fin). Dans
`read_dump`, les trames, marqueurs et annotations ont des totaux et curseurs
indépendants : `next_offset`, `marker_next_offset`, `annotation_next_offset`.
Les marqueurs suivent le bus/la fenêtre temporelle, mais ne sont pas filtrés par
identité CAN ; les annotations décrivent la capture entière. Épingler la `revision`
retournée lors de la lecture de pages DBC/export, sinon la dernière peut changer.
En cas de réponse trop volumineuse, réduire `limit`. Pour un message DBC très
documenté, utiliser `read_dbc(include_signals=false)` puis `read_signals(limit=1)`.

L'analyse porte sur **toutes les trames filtrées**, pas seulement la page affichée.
Les index de preuves retournés (huit premiers au maximum par signature) sont un
échantillon explicite pour retrouver les trames avec `read_dump`, pas une capture
tronquée. Les périodes réutilisent les règles du parseur : pas de calcul entre
sessions distinctes, ni d'invention d'horodatages manquants. Le masque mesure les
bits ayant varié par rapport au premier octet observé ; ce n'est pas une preuve
de la signification d'un signal.

Pour décoder, fournir `project_id`, la `revision` et un `channel` correspondant
**exactement** au bus déclaré de la DBC. Si un dump a un autre nom de canal, créer
explicitement une référence DBC avec le bon bus dans l'éditeur ; le MCP ne fusionne
pas Confort/Chargeur CD/LS.CONF ni can0/can1 par supposition. Les identifiants standard
et étendus restent distincts et les DLC incompatibles sont signalés sans décodage.

### Dashboards et limites de la V1

Les sources Android utilisent `<identifiant BO_ décimal>:<nom du signal>`, et non
un identifiant hexadécimal. Pour une trame étendue, le BO_ inclut le drapeau DBC
`0x80000000`. Le champ `dbc` d'une source est le SHA-256 du **texte exact chargé
sur Android**. L'export canonique du backend peut différer octet pour octet de la
DBC initialement importée : charger l'export correspondant sur Android avant
d'utiliser son empreinte, sans remplacer silencieusement une DBC existante.
Les valeurs décodées incluent déjà facteur et offset DBC : ne pas les réappliquer.

La validation n'écrit rien, n'importe pas le dashboard et ne garantit ni le rendu,
ni les recettes de conversion, ni les entrées complètes des panneaux, ni les sources runtime Android, ni les
significations supposées sur véhicule. Ces limites sont aussi renvoyées dans les
avertissements de l'outil. Privilégier les instruments génériques à sources DBC
explicites pour une première proposition portable, puis prévisualiser sur Android.
Le catalogue est généré depuis les sources Android ; le régénérer après modification
via `uv run --python 3.13 python tests/export_dashboard_catalogue.py`.

Transport V1 : Streamable HTTP stateless à réponses JSON, protocole `2025-11-25`
(également `2025-06-18` et `2025-03-26`), sans SSE, session, OAuth ou outils d'écriture.
Les clients natifs capables d'envoyer un Bearer sont visés. Les requêtes portant un
`Origin` navigateur sont refusées. La compatibilité avec tous les connecteurs cloud
Claude/ChatGPT n'est **pas** annoncée ; certains nécessitent OAuth ou un accès depuis
leur cloud, à ajouter séparément si besoin.

Endpoint interne : `/api/v1/mcp` ; public : `/api/c4_vts/mcp`. POST JSON-RPC exige
`Accept: application/json, text/event-stream` ; GET/DELETE renvoient 405. Limites :
256 Kio en entrée, 1 Mio par réponse, réception en 10 s, huit relais simultanés et
quatre appels d'analyse simultanés, timeout réseau backend 30 s. Aucun jeton,
cookie ou identifiant Supervisor n'est inclus dans les résultats. Le relais ne
transmet que les en-têtes Bearer et de protocole nécessaires, jamais les cookies,
et refuse les redirections. Les limites d'import existantes restent inchangées.

Vérification optionnelle avec le client Python MCP officiel :

```powershell
uv run --python 3.13 --with-requirements requirements-test.txt --with mcp==1.30.0 python -m pytest -q tests/test_mcp_sdk.py
```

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
de trajets/captures n'est ajouté. Le jeton administratif ne permet pas de lire
ou d'écrire ces données sans session de compte.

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

Les données privées appartiennent à leur compte appairé. Les anciens accès sans
compte et les routes de réattribution globale ne sont plus disponibles depuis
0.11.6. Les correspondances de lots déjà attribués sont conservées uniquement
pour terminer les envois en cours et acquitter leurs rejeux sans duplication.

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
du navigateur sont limités à l’appareil du compte sélectionné. Le jeton administratif
ne remplace pas une session appairée pour lire ou écrire ces sauvegardes privées.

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
