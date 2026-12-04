# C4 VTS Backend : instructions pour les interventions

Ce dossier contient l’application locale Home Assistant OS (add-on), son interface Ingress et l’intégration personnalisée qui relaie les envois Android. Lire `README.md` et `DOCS.md` avant de modifier les contrats ou le déploiement ; vérifier le code si ces documents décrivent une ancienne version. Les demandes ultérieures de l’utilisateur priment sur ce fichier.

## Organisation

- `app/` : API FastAPI, stockage, interface Ingress, édition et décodage DBC, publication MQTT et installation de l’intégration. Les données persistantes sont dans le stockage de l’add-on ; ne pas les confondre avec les sources.
- `integration/c4_vts/` : intégration Home Assistant et relais HTTPS public vers l’API interne de l’add-on. Android envoie trajets, captures et DBC vers `/api/c4_vts/trips`, `/api/c4_vts/captures` et `/api/c4_vts/dbcs` ; le relais les transmet aux routes `/api/v1/` correspondantes.
- `tests/` : tests de l’API, du relais, de l’installation, du stockage et des fonctions associées. `config.yaml`, `Dockerfile` et `package.ps1` définissent l’add-on et son paquet.
- L’application Android se trouve dans `../../android/app/` depuis ce dossier. Son réglage serveur accepte un préfixe HTTPS et construit les suffixes dans le code ; préserver la compatibilité des contrats des deux côtés.

## Contraintes fonctionnelles

- Le projet est actuellement en simulation pour les échanges véhicule. Ne pas ajouter de communication matérielle ou d’émission CAN sans demande explicite ; les références DBC communautaires sont des hypothèses à valider, pas des données confirmées.
- Conserver les deux bus ciblés : Confort et chargeur CD. Ne pas attribuer une définition DBC à une trame d’un autre bus sans correspondance vérifiée. Garder visibles les trames inconnues et les DLC incompatibles.
- Préserver les données existantes et les files d’attente : un succès de synchronisation doit signifier un enregistrement confirmé et correspondre à l’identifiant envoyé. Les reprises doivent être idempotentes, y compris pour les blocs de captures et les DBC. Ne pas marquer un envoi comme reçu sur une erreur ou une redirection.
- Les captures brutes et les fichiers DBC peuvent contenir des informations privées. Respecter les choix d’envoi de l’utilisateur ; ne pas exposer de jetons, d’identifiants ou de données véhicule dans les journaux, les tests ou les archives. Le jeton `test` est une configuration d’essai demandée par le propriétaire, pas un secret de production.
- L’API Android utilise HTTPS et son jeton C4 ; l’add-on communique sur le réseau interne HA. Ne pas contourner les contrôles d’authentification, les limites de requêtes ou la validation des accusés. MQTT est une fonction interne facultative de l’add-on, distincte du transport Android.

## Vérification

Sous PowerShell, depuis ce dossier, avec Python 3.13 et `uv` :

```powershell
uv run --python 3.13 --with-requirements requirements-test.txt python -m pytest -q
```

Lancer au minimum les tests ciblés sur les parties modifiées ; utiliser toute la suite si la modification touche un contrat partagé ou le stockage. Les tests MQTT utilisent un pair local. En cas d’indisponibilité des dépendances ou de permissions, indiquer précisément les vérifications non effectuées.

## Paquet et installation

`powershell -NoProfile -ExecutionPolicy Bypass -File ./package.ps1` produit dans `dist/` une archive contenant le dossier `c4_backend/`. Lors d’une nouvelle version, garder cohérents `config.yaml`, le nom de l’archive dans `package.ps1`, les notes de version et les instructions de déploiement. Vérifier le contenu de l’archive : ne jamais inclure les secrets, bases locales ou données de l’utilisateur.

Sur HAOS, l’add-on est installé sous `/addons/c4_backend/`, puis reconstruit/redémarré depuis le magasin des applications. L’intégration est installée par l’add-on lorsque `install_integration` est activé ; une modification de ses fichiers peut nécessiter un redémarrage de Home Assistant pour charger les nouvelles routes. Suivre `DOCS.md`, préserver la configuration et les données, puis vérifier les routes et les accusés réellement déployés. Ne pas affirmer qu’un changement local est installé sur HA sans vérification sur l’instance.
