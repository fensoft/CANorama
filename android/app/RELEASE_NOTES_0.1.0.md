# CANorama 0.1.0

Première version expérimentale Android préparée le 4 décembre 2026.
Version interne : `1`. Paquet : `com.fensoft.c4`. Code original sous licence MIT.

## Fonctionnalités

- Tableau de bord natif, jauges et associations de signaux DBC personnalisables.
- Références communautaires PSA-RE embarquées, recherche et apprentissage de signaux.
- Liaison CAN externe TCP ou USB natif ESP32-C5 ; mesures indisponibles sans signal.
- Captures et marqueurs persistants, exports CSV/DBC et synchronisation HTTPS facultative.
- Envoi automatique des trajets, captures arrêtées/enregistrées et DBC après
  configuration du serveur et du jeton, avec reprise des lots en attente.
- Radar de recul avec voiture grise trois portes et toit panoramique ; interface
  CANorama, arrière-plans et raccourcis personnalisables.

## Corrections de préparation

- Suppression complète des captures locales et de leurs copies dans la file d'envoi.
- Annulation des lots CAN en attente sans effacer les trames locales.
- Coordination avec le transfert actif et état d'opération conservé après recréation.
- Protection des événements caméra internes par permission de signature.
- Aucun serveur personnel préconfiguré, sauvegardes Android désactivées,
  anciens assets inutilisés exclus et licences/provenances documentées.
- Signature de diffusion distincte de la clé debug et somme SHA-256 fournie.

## Installation et vérification

Utiliser `canorama-0.1.0.apk` et son fichier `canorama-0.1.0.apk.sha256`.
La clé de diffusion est différente de celle des anciens APK debug ; une mise à
jour directe depuis ceux-ci peut être refusée. Ne pas effacer les données sans
avoir préparé leur conservation. Voir le [guide](INSTALL.md) et la
[notice de confidentialité](PRIVACY.md).

SHA-256 de l'APK préparé :

```text
e2dc74b1863217119cff154ebdec02d72a7f04a3a05a4dcb7984ad3fb77b39fe
```

Certificat de diffusion CN=CANorama, RSA3072 ; empreinte SHA-256 :

```text
18f9e8ccebcabc014d2e78d5359c7f736021afd3e85863f8296c4424054c6438
```

## Limites connues

Les essais sur autoradio/ESP physiques ont été écartés pour cette préparation.
Les tests JVM/émulateur et backend local ne constituent pas une validation sur
véhicule. La vidéo dépend d'interfaces QF 7862 ; le multimarque reste une capacité
de configuration, avec références principalement PSA. TCP CAN nécessite un réseau
de confiance. Les captures sont encore étiquetées `source=simulation` côté backend.
Cette livraison APK ne correspond pas à une soumission Google Play.

La clé privée doit être sauvegardée hors PC avec son mot de passe avant de compter
sur de futures mises à jour. Aucun APK ni code n'a été publié automatiquement.
