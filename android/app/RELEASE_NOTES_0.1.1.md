# CANorama 0.1.1

Version interne 2, paquet `com.fensoft.c4`. Première version publiée avec
construction GitHub Actions et recherche de mises à jour dans l'application.

- Vérification des mises à jour publiques au lancement, au plus une fois par jour,
  et bouton manuel dans Réglages → Applications.
- Téléchargement HTTPS depuis le dépôt CANorama avec vérifications d'origine,
  taille, SHA-256, paquet, version Android, version applicative et signature.
- Installation via un fichier privé partagé uniquement en lecture et confirmation
  de l'installateur Android ; autorisation de source d'installation si nécessaire.
- Possibilité de différer la version proposée sans rappel automatique répété.
- Construction et signature dans GitHub Actions, clé privée limitée aux secrets
  chiffrés et release publiée après vérification des assets complets.
- Gestion des captures, annulation des envois et protection caméra de la 0.1.0 conservées.

La version 0.1.0 locale doit être remplacée une première fois manuellement pour
disposer de l'updater. Les mises à jour de diffusion utilisent la même clé durable ;
les installations debug d'une autre signature ne peuvent pas les recevoir.

Le SHA-256 propre au build publié se trouve dans l'asset `.apk.sha256` et dans
`update.json`. Certificat de diffusion CN=CANorama, RSA3072, empreinte SHA-256 :

```text
18f9e8ccebcabc014d2e78d5359c7f736021afd3e85863f8296c4424054c6438
```

Les essais matériels sur autoradio/ESP physiques restent écartés. Version
expérimentale, références principalement PSA, vidéo spécifique QF 7862, TCP CAN
réservé à un réseau de confiance. Voir [installation](https://github.com/fensoft/CANorama/blob/v0.1.1/android/app/INSTALL.md) et
[confidentialité](https://github.com/fensoft/CANorama/blob/v0.1.1/android/app/PRIVACY.md), notamment les requêtes GitHub indépendantes de la
synchronisation des données véhicule.
