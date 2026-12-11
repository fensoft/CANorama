# Fixtures des tests ESP

`cdc-plugin.json` est un scénario stable réservé aux tests du moteur générique :
transfert JSON par blocs, stockage, conditions RX, six émissions TX, journal,
mise en sommeil et redémarrage. Il est lu directement en JSON strict, sans outil
Android ni traitement de commentaires.

Ce fichier ne configure pas le produit et n'est pas synchronisé vers les appareils.
Android reste la source de vérité des plugins en production. La fixture est
volontairement indépendante des assets Android et ne doit pas suivre leurs
changements automatiquement.
