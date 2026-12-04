# CANorama

Tableau de bord Android configurable par DBC et associations de signaux CAN,
avec liaison USB/TCP vers une passerelle ESP32/Windows et synchronisation HTTPS
facultative vers un backend Home Assistant.

La version Android préparée est **0.1.1**, avec signature de diffusion distincte,
envoi automatique configuré et gestion des captures/envois. Elle reste expérimentale :
les essais matériels ont été écartés de cette préparation. Consulter le
[bilan de version](android/app/RELEASE_0.1_REVIEW.md).

- [Application Android](android/app/README.md) et [installation/compilation](android/app/INSTALL.md).
- [Confidentialité et données transmises](android/app/PRIVACY.md).
- [Passerelle CAN ESP32 et Windows](esp/README.md).
- [Backend Home Assistant facultatif](ha_addons/c4_backend/README.md).
- [Licence MIT du code original](LICENSE) et [composants/visuels tiers](android/app/LICENSING.md).

Les références embarquées sont principalement PSA. Une configuration DBC ne
constitue pas une validation universelle ni une preuve de décodage correct sur
un véhicule. Les fonctions matérielles expérimentales doivent être validées sur
le matériel cible ; elles ne remplacent pas les instruments d'origine.

Les outils locaux, données utilisateur, clés de signature et travaux privés sont
exclus de Git. Les APK doivent être distribués comme pièces de version identifiées,
avec leur signature et leur SHA-256, une fois les points bloquants résolus.
