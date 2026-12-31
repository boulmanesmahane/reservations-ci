# Chantier 05 — Bloquer automatiquement une version dégradée

Cette simulation locale du déploiement progressif avec des mesures réelles vérifie
qu'une réponse HTTP réussie peut être trop lente. Aucun déploiement Argo Rollouts
n'a été effectué. Python envoie la même charge aux deux versions, sans routage
pondéré Kubernetes ni promotion effective dans un registre.

## Architecture et prérequis

Depuis la racine du dépôt, utiliser PowerShell, un JDK 21 (cible Java 17),
Maven 3.9 avec `mvn.cmd` dans le PATH, Python 3.10+ sans dépendances externes
et Docker Desktop en mode Linux. Maven utilise Testcontainers. Prévoir l'accès
aux dépendances Maven et aux images Docker nécessaires.

| Conteneur | Accès local vers 8080 | CODE212_DEMO05 |
|---|---|---|
| naima05-stable | 127.0.0.1:8081 | normal |
| naima05-saine (A) | 127.0.0.1:8082 | normal |
| naima05-degradee (B) | 127.0.0.1:8082 | slow |

La même image sert aux trois rôles, avec deux conteneurs actifs simultanément
et 192 Mio par conteneur. Les deux modes utilisent quatre threads HTTP.
Seul le mode slow ajoute 800 ms à GET /materiels. Sans variable, le serveur
conserve le fonctionnement hérité.

## Vérifier les résultats sans démarrer de conteneur

```powershell
python -B ci/test_chantier05.py -v
python -B ci/bilan05.py
```

Les tests rejouent les séries archivées avec les appels Docker simulés.
Le bilan calcule les statistiques à partir des CSV, vérifie les décisions,
affiche le graphique et écrit un JSON comparatif sous
`~/Documents/Code212-preuves/Projet02/Chantier05`. Les originaux restent intacts.

## Reproduire sous Docker

Utiliser un environnement Docker où les trois noms et les ports 8081 et 8082
sont libres. Les conteneurs arrêtés réservent aussi leur nom. Pour préserver
une expérience existante, utiliser le rejeu hors ligne ou un moteur distinct.
Contrôler les sorties à chaque étape et poursuivre seulement si A est acceptée.

```powershell
docker info
docker ps -a --filter name=naima05-
mvn.cmd -B -ntp clean verify
docker build -t naima05:c2b8e67-local .
python -B ci/chantier05.py start saine
python -B ci/chantier05.py measure saine
```

La première ligne de chaque commande Python indique le dossier de sortie.
Le passage explicite à B libère le port 8082 en arrêtant la saine et conserve
la stable. La commande de mesure décide ensuite de la promotion.

```powershell
python -B ci/chantier05.py start degradee
python -B ci/chantier05.py measure degradee
$LASTEXITCODE
docker inspect -f '{{.Name}} {{.State.Status}} {{.State.StartedAt}}' naima05-stable naima05-degradee
curl.exe -i http://127.0.0.1:8081/health
curl.exe -i http://127.0.0.1:8081/materiels
```

Un refus renvoie 1. Vérifier la décision et les contrôles après arrêt dans les
JSON, car une erreur d'exécution peut aussi renvoyer 1. Pour analyser la nouvelle
paire, saisir les chemins affichés par les deux commandes measure.

```powershell
$a = Read-Host 'Dossier measure saine'
$b = Read-Host 'Dossier measure degradee'
python -B ci/bilan05.py $a $b
```

## Protocole et décision

Après 10 s de préchauffage exclues, Python lance 2 GET /materiels par seconde
et par version pendant 60 s (120 requêtes chacune, timeout réseau de 3 s).
La latence inclut la lecture de la réponse. Le p50 est la médiane et le p95
la valeur de rang supérieur ou égal à 0,95 × n, soit le rang 114 sur 120.
Le seuil inclusif est de 300 ms. Le minimum de 100 mesures valides est
nécessaire. La cadence impose aussi une série complète de 120 départs avec
moins de 500 ms de retard chacun. Toute erreur HTTP, timeout ou échec de
préchauffage ou de santé bloque la promotion.

Une référence non conforme ou un changement d'identité rend le résultat
non concluant. Avec une stable conforme, le contrôleur accepte ou refuse la
candidate selon ses mesures. Il écrit les données et les journaux avant
l'arrêt automatique, réservé à la dégradée refusée après vérification de
son identité. Il vérifie ensuite Docker et les deux routes de la stable.

## Résultats et preuves du rapport

Base de la figure 73, `c2b8e67f410436c52f6d2e1c145afe43102c71a5`, avec
modifications locales pour les expériences. Les [preuves](preuves/chantier05)
conservent les identifiants UTC des campagnes. Les fichiers de disponibilité
et de versions documentent les contrôles des figures 74 et 77. Les mesures
ponctuelles de démarrage ne participent pas aux percentiles.

| Campagne | Version | Succès | Erreurs / timeouts | Moyenne ms | p50 ms | p95 ms | Max ms | Décision |
|---|---|---:|---:|---:|---:|---:|---:|---|
| A | Stable | 120/120 | 0 / 0 | 21,82 | 20,91 | 39,21 | 55,44 | Référence |
| A | Saine | 120/120 | 0 / 0 | 20,65 | 21,49 | 37,74 | 46,05 | Acceptée |
| B | Stable | 120/120 | 0 / 0 | 29,89 | 24,39 | 46,16 | 445,05 | Référence |
| B | Dégradée | 120/120 | 0 / 0 | 834,74 | 822,05 | 883,52 | 1 256,32 | Refusée |

- A, figures 75 et 76, dossier `20261231T192444604538Z-saine`.
- B, figures 78 à 81, dossier `20261231T193655599257Z-degradee`.
  Le p95 dépasse le seuil de 583,52 ms. Les fichiers avant-arret.json et
  apres-refus.json tracent le passage de 0ffd141d76b4 de running à exited.
  La stable 2feb0059e4a2 a conservé son démarrage du 2026-12-31 à
  19:18:25.34803667 UTC. Après arrêt, /health et /materiels renvoient
  HTTP 200 en 4,64 et 14,38 ms respectivement.
- Figure 82, le bilan de B rassemble les quatre séries. Les journaux Docker
  archivés concernent B. Les captures et rapports Maven restent hors dépôt.

## Limites

Une seule campagne par scénario sur un hôte partagé ne permet pas de
généraliser à la production. Les valeurs dépendent de la charge de la machine.
Le p95 tolère quelques pointes, dont le maximum de 445,05 ms de la stable B.
Les contrôles établissent la disponibilité aux instants observés.
Le retard est synthétique et la charge ne couvre qu'une route métier.
