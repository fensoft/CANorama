# C4 VTS Backend pour HAOS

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
