# Chantier 06 — Mesurer le délai et la fréquence de livraison

L’énoncé de classe du projet 02, page 4, demande de relier Git, Jenkins et la recette, de mesurer le délai et la fréquence, puis de comparer une évolution du pipeline. Les exports et les calculs ci-dessous permettent de vérifier une livraison réelle et deux séries de cinq builds.

## Reproduction hors ligne

Depuis la racine du dépôt, utiliser Python 3.11 ou plus récent et sa bibliothèque standard. La première commande teste les chantiers 05 et 06. La deuxième reconstruit les résultats en dossier temporaire, les compare octet par octet aux sorties publiées et vérifie le manifeste SHA-256.

```powershell
python -B -m unittest discover -s ci -p "test_*py"
python -B ci/reproduire06.py
Invoke-Item .\preuves\chantier06\figure91.html
Invoke-Item .\preuves\chantier06\figure92.html
```

Pour conserver une nouvelle génération sans écraser les preuves, choisir un dossier inexistant.

```powershell
python -B ci/reproduire06.py --sortie target/reproduction-06
```

Ces commandes ne sollicitent aucun service externe. Les scripts de collecte historiques ont d’autres prérequis. `ci/chantier06.py` traite la référence, `ci/export06.py` lit les sources historiques au SHA initial et `ci/figures_recette06.py` requiert les preuves locales complètes. `ci/livraison06.py` contient l’action opérationnelle de déploiement. Ne pas l’exécuter pour reproduire les métriques.

## Exemple pédagogique et périmètre

Le CSV officiel du professeur n’a pas été retrouvé. Cette exigence reste partiellement vérifiée. [La référence pédagogique](data/chantier06/reference-pedagogique.csv) contient uniquement des **données fictives**. V2 passe de 10 h 00 à 10 h 13 (UTC+1), soit 13 minutes. V1 n’atteint jamais la recette et le déploiement de V3 échoue. Aucune des deux ne fournit un délai.

`ci/metrics06.py` accepte une correspondance de colonnes et un délimiteur dans `load` pour importer un futur CSV de même sémantique. `compute` sélectionne un mode unique (pedagogique, simulation ou reel), normalise les dates en UTC et vérifie les associations par révision, SHA, job et numéro de build. Il déduplique les événements identiques et rejette les conflits, les dates sans fuseau et les incohérences temporelles.

L’[inventaire historique](preuves/chantier06/historique.json) compte 35 commits, 6 builds et 3 événements de recette. Les déploiements manuels historiques sans chaîne complète ne fournissent aucun délai vérifiable. La simulation du chantier 05 est également hors périmètre.

## Livraison réelle du 31 décembre 2026

[Événements exportés](preuves/chantier06/evenements.csv) · [Contrôles et fenêtre UTC](preuves/chantier06/livraison.json) · [Résultats calculés](preuves/chantier06/metriques.json)

La révision `e801c7fa1405cdaf0528e8440fa7a4a33dfc610c` relie le commit Git, le checkout et l’image du build Jenkins #1 du job naima-chantier06. Le JAR archivé et celui embarqué ont la même empreinte SHA-256. La recette Docker locale a été lancée manuellement après Jenkins, sans publication GHCR, Kubernetes ni Argo Rollouts. L’export utilise l’alias recette-1 pour le conteneur.

| Événement | Heure UTC | Source |
|---|---|---|
| Commit | 19:59:30 | Git, date du committeur |
| Fin du build #1 réussi | 21:22:50.687 | Métadonnées Jenkins |
| HTTP 200 sur /health | 22:28:09.380295 | Sonde locale |
| HTTP 200 sur /materiels | 22:28:09.520786 | Sonde locale |

Le **Lead Time** va du commit à la première disponibilité vérifiée par les deux sondes. La différence atteint 8 919,520786 s, soit **148,659 minutes**, attente manuelle incluse. Le commit peut précéder le début de la fenêtre de comptage.

La **fréquence** compte les livraisons réussies du 31 décembre sur [21:07:41.736240, 22:28:09.668884[ UTC. La borne finale est exclue. Une livraison × 86 400 / 4 827,932644 s donne **17,90 livraisons/jour** après normalisation. L’échantillon ne contient qu’une livraison et aucun rollback. Cette valeur ne décrit pas le rythme habituel du projet. Les builds seuls, les échecs, les refus et les publications sans recette sont exclus. Les rollbacks disposent d’un compteur séparé.

## Expérience Jenkins

[Mesures par build](preuves/chantier06/builds.json) · [Comparaison complète](preuves/chantier06/comparaison.csv) · [Figure 91](preuves/chantier06/figure91.html) · [Figure 92](preuves/chantier06/figure92.html)

Même branche, agent Windows, JDK21, Maven, Docker Linux et paramètres Jenkins. Les exécutions sont séquentielles, sans purge des caches. Le build historique #1 (131,776 s dont 83 s Maven, 20 téléchargements) reste séparé. Le #2 a échoué au niveau SCM. Après l’incident #7 et la suppression des #7 et #8, le résultat du #8 reste inconnu.

| Série | SHA | Préchauffage exclu | Mesures retenues |
|---|---|---|---|
| Avant | e801c7f | #3 | #4, #5, #6, #9, #10 |
| Après | c531285 | #11 | #12 à #16 |

Le commit `c531285275ebcfc4826b1e0ea980f3f055e75753` modifie uniquement le Jenkinsfile. Une session PowerShell regroupe la lecture du SHA Git, de l’endpoint et du moteur Docker, puis le calcul SHA-256 du JAR. La session de construction et de contrôle de l’image reste séparée. Chaque mesure conserve 58 tests unitaires, 11 tests d’intégration, Pact et les contrôles du JAR. Les étapes de publication et de déploiement ont été ignorées sur cette branche.

Les durées Jenkins viennent de build.xml, celles de Maven de la ligne Total time du journal. Le graphe Jenkins fournit les durées des étapes et des nœuds PowerShell. La préparation additionne les quatre premiers appels avant, puis le premier après, dans Construction OCI. Les durées sont en millisecondes dans l’export sauf Maven en secondes. Les étapes ignorées valent null. Ces durées imbriquées ne s’additionnent pas.

| Médiane (s) | Avant | Après | Baisse (s) | Baisse relative |
|---|---:|---:|---:|---:|
| Jenkins | 89,647 | 76,282 | 13,365 | 14,91 % |
| Maven | 56,528 | 47,667 | 8,861 | 15,68 % |
| Construction OCI | 14,155 | 9,848 | 4,307 | 30,43 % |
| Préparation OCI | 5,034 | 2,030 | 3,004 | 59,67 % |

Le CSV contient moyenne, médiane, minimum, maximum et écart-type d’échantillon (n − 1). Pour chaque statistique, écart = avant − après et réduction = 100 × écart / avant. Aucune mesure officielle n’a été retirée, y compris les 66 secondes Maven du #15.

**Limites.** Les dix builds montrent zéro téléchargement Maven et une étape Docker CACHED (WORKDIR /app) chacun. Ces indicateurs ne décrivent pas tout le cache. La charge système n’a pas été relevée avant chaque exécution après optimisation. Les séries sont courtes et successives, le SHA change et Maven varie indépendamment. La réduction observée de 59,67 % concerne la préparation ciblée. Les données ne permettent pas d’attribuer toute la baisse Jenkins de 14,91 % au regroupement.

Pour les #12 à #15, les images intermédiaires n’étaient plus directement accessibles. Le contrôle rétrospectif a rapproché manifeste, label de révision et révision VCS de BuildKit avec Jenkins. L’image #16 a aussi été inspectée directement. Les originaux locaux conservent les journaux, rapports JUnit, graphes, contrats et JAR. Le dépôt contient des extraits et empreintes pour reproduire les calculs. Le manifeste vérifie l’intégrité des exports publiés, sans authentifier à lui seul les sources Jenkins.

## Correspondance des figures du rapport

| Figure | Contenu et source |
|---|---|
| 83 | Événements fictifs V1 à V3 du CSV pédagogique |
| 84 | V2 en 13 minutes et exclusions vérifiées par les tests |
| 85 | Inventaire Git, Jenkins et recette historique |
| 86 | Corrélation par SHA et limites des déploiements historiques |
| 87 | Délai de la recette Docker locale après le build #1 |
| 88 | Fenêtre UTC, livraison unique et fréquence normalisée |
| 89 | Diagnostic du #1, quatre appels de préparation et état des caches |
| 90 | Cinq builds de référence avant optimisation |
| 91 | Comparaison des deux séries, statistiques et graphiques |
| 92 | Synthèse de la livraison, de l’optimisation et des limites |
