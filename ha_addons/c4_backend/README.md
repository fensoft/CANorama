# CANorama pour HAOS

**Nouveautés 0.11.8 :** accès à plusieurs appareils appairés
avec une même connexion MCP, sélection explicite et modification des connexions
existantes. Les données restent séparées ; l’IA précise l’appareil consulté et
le destinataire de chaque brouillon. Le prompt cible uniquement les modifications
de dashboards justifiées par les données reçues, sans refaire les DBC.
Le prompt est disponible à copier dans **Propositions IA** ; le dépôt de brouillons
est inclus pour toute connexion autorisée. L’acceptation reste exclusivement humaine
dans Home Assistant.

**Version à installer : 0.11.8**. Le compte de session et l'URL externe configurée
dans HA préremplissent les écrans IA. Les identifiants techniques restent inchangés.

## Propositions IA et couverture DBC (0.11.0)

L'onglet **Propositions IA** conserve les brouillons de dashboards/DBC avec leur
explication, preuves, révision de référence et comparaison avant/après. Accepter
crée une **nouvelle sauvegarde** ou une **copie DBC distincte**, sans remplacer
l'existant ; refuser conserve la décision. Le dépôt par IA est inclus dans toute
connexion au compte, sans autorisation supplémentaire à cocher.

Le rapport de couverture DBC détaille les messages/signaux observés ou non,
trames inconnues, DLC incompatibles et pistes candidates, avec pagination et
empreintes des captures. Non observé ne signifie pas absent du véhicule.
Voir [utilisation et droits](DOCS.md#propositions-ia-et-couverture-dbc-0110).

## Assistant IA via MCP (0.10.0)

Serveur MCP **en lecture des données et dépôt de brouillons**, indépendant du fournisseur d'IA : DBC complètes,
dumps, analyses de signaux et courbes, comparaisons autour de marqueurs,
corrélations et hypothèses de compteurs/valeurs figées/anomalies. Lecture des
backups locaux et validation Android renforcée, avec aperçu SVG représentatif.
Aucun modèle n'est exécuté dans Home Assistant.

Le MCP est désactivé par défaut. Dans **Assistant IA** via Ingress : cocher les
appareils à partager, vérifier l'URL HTTPS issue des réglages HA, puis activer.
Connexion OAuth code/PKCE avec approbation HA,
ou clé personnelle révocable. Le jeton Android n'acquiert aucun droit de lecture.
Les exports JSON locaux peuvent être explicitement importés dans le compte courant.
Voir [activation, connexion et limites](DOCS.md#assistant-ia-mcp-0100).

## Adresses favorites (0.8.1)

Dans l'onglet **Adresses favorites**, saisir les noms à prononcer et les adresses
du compte C4 sélectionné. Ajouter, modifier, masquer ou supprimer sans toucher aux
trajets, captures, DBC ni sauvegardes. Une liste vide est proposée au départ.

L'autoradio appairé peut ajouter, modifier ou supprimer ses adresses via le
HTTPS/token C4 existants, puis choisir une destination Waze ou Google Maps.
Les changements Android sont enregistrés dans une file FIFO persistante jusqu'à
confirmation par HA ; une erreur conserve et bloque la file, sans perte silencieuse.
HA sérialise les changements des deux côtés dans leur ordre de réception. Une
modification hors ligne d'une adresse supprimée sur HA est refusée, pas recréée.
L'application conserve un cache privé lié au compte. L'intégration HA **0.8.1**
doit être chargée (redémarrage HA après mise à jour) pour la nouvelle route.

Application HAOS personnelle : réception des trajets Android, captures CAN
annotées, stockage SQLite et capteurs de dernier trajet via Mosquitto local.
Elle remplace l'hébergement OVH décrit dans l'ancienne spécification.

Depuis **0.2.0**, l'intégration HA est incluse et installée au démarrage de l'app.
Après son premier chargement (redémarrage HA au besoin), Android utilise le HTTPS
habituel de HA : par exemple **`https://ha.example.org/api/c4_vts/trips`**.
Aucun port supplémentaire ni réglage Nginx Proxy Manager nécessaire.
Laisser `install_integration` activé ; la configuration apparaît automatiquement
dans **Appareils et services** grâce à la découverte Supervisor.

Voir [installation et API](DOCS.md). Le port hôte est désactivé par défaut.
Le backend refuse de démarrer tant qu'un jeton privé n'est pas configuré.

Depuis **0.7.0** (add-on et intégration), les sauvegardes nommées du tableau de
bord peuvent être conservées dans SQLite puis restaurées via le HTTPS HA existant,
avec le token C4 accepté. Redémarrer Home Assistant après mise à jour.

## État

- API des trajets compatible avec `SimulationService.syncTrips()` existant.
- API des captures statistiques, échantillons sur consentement et annotations.
- Éditeur DBC visuel dans Ingress : messages, signaux Intel/Motorola, multiplexage,
  énumérations, historique, import/export et aperçu de décodage sur les dumps CAN.
- Import CSV Android/candump et ouverture des captures brutes synchronisées,
  comparaison par canal et identifiant, marqueurs, courbes et association à une révision.
- Connexion persistante dans le navigateur, rechargement des données et déconnexion.
- Publication MQTT Discovery du dernier trajet, reconnexion et reprise disque.
- Les données sans champ `source` sont explicitement considérées comme simulées.
- L’éditeur ne valide pas automatiquement les hypothèses de décodage ; la source
  et le niveau de confiance restent attachés aux définitions. Aucun envoi CAN.

## Tests locaux (PowerShell)

Depuis ce dossier, avec Python 3.13 et uv :

```powershell
uv run --python 3.13 --with-requirements requirements-test.txt python -m pytest -q
```

Le test MQTT utilise Paho et un pair MQTT local en TCP, sans connexion au Mosquitto
du domicile. Il vérifie l'envoi réel, les messages retained et l'effacement de
l'état publié après suppression du dernier trajet.
Un second test démarre le serveur dans un processus distinct et vérifie par HTTP
le contrat Android, le rejeu sans doublon et la limite d'envoi en mode chunked.

Pour produire l'archive à copier sur HAOS :

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File ./package.ps1
```

L'archive contient uniquement les sources, dépendances et documentation requises.
Elle ne contient ni jeton, ni base locale, ni données véhicule.
