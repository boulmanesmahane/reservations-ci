# TP5 — Tester sur deux JDK en parallèle

## Périmètre officiel et historique

La page 4 du PDF officiel Enonces_TP_Jenkins_stylise (1).pdf demande un agent Linux avec Docker, Docker Pipeline et les deux images Maven versionnées autorisées par l’encadrant. Il faut construire la même révision avec les JDK 17 et 21, relever java -version et mvn -version, garder la cible 17, isoler les workspaces, publier JUnit par JDK et comparer les résultats et durées avec une exécution séquentielle. Il faut préciser les caches et diagnostiquer les écarts. La validation exige deux rapports rattachés aux JDK et des temps comparables.

| Élément | Acquis et limites |
|---|---|
| b1703f6 | Deux branches parallel, agent docker, sh, deux ws, checkout scm, versions, verify et junit. Le changement de workspace intervient après le lancement du conteneur. Vérifier le montage du bon chemin et la révision. |
| 9f0c8a1 | Adaptation Windows avec bat, docker run et montage de WORKSPACE. Le parallélisme demeure. La CLI seule ne démontre pas l’usage du plugin Docker Pipeline sur Linux. |
| 7a23386 et tp5-final | Même révision. Le parallèle Windows est conservé et Jenkinsfile.sequentiel est ajouté. Le fichier séquentiel actuel est identique au tag. |
| 94a68ca et Jenkinsfile principal actuel | La promotion a remplacé le multi-JDK. Le fichier local inclut aussi les publications, les contrôles PR et SonarQube. Il reste intact. |

Les deux références historiques maven:3.9-eclipse-temurin-17 et maven:3.9-eclipse-temurin-21 ne prouvent pas l’autorisation du laboratoire. Aucun identifiant d’image officiel ne figure en page 4. Les anciennes versions publient JUnit après Maven uniquement si la commande réussit. Elles ne vérifient ni le SHA commun, ni le runtime Surefire, ni les 23 tests de la version actuelle.

## Deux jobs de mesure

Les deux Jenkinsfiles Scripted utilisent le même [script](ci/tp5.groovy). Ils n’ont aucune étape de livraison. Le pipeline principal reste obligatoire pour la livraison, avec son Quality Gate.

| Job proposé | Script Path | Ordonnancement |
|---|---|---|
| reservations-tp5-sequentiel | [Jenkinsfile.tp5.sequentiel](Jenkinsfile.tp5.sequentiel) | testJdk(17) puis testJdk(21) |
| reservations-tp5-parallele | [Jenkinsfile.tp5.parallele](Jenkinsfile.tp5.parallele) | étape Jenkins parallel avec deux branches nommées |

1. Après autorisation, rendre disponible dans Git une révision contenant les deux entrées, ci/tp5.groovy et les 23 tests. Le HEAD c275200 seul ne contient pas le travail local. Créer deux jobs Pipeline script from SCM avec le même dépôt et la même révision figée. Éviter une branche mouvante. Désactiver les exécutions concurrentes de chaque job et lancer les deux jobs séparément.
2. Vérifier Pipeline (Groovy, Basic Steps, Nodes and Processes, SCM Step), Git, JUnit et Docker Pipeline (docker-workflow et ses dépendances) dans les plugins actifs. Réserver un seul agent Linux portant le label proposé tp5-linux-docker, avec Git, tar, sha256sum, Docker accessible au compte Jenkins et deux conteneurs simultanés possibles. Le daemon doit accéder aux workspaces montés. Vérifier CPU, mémoire et espace disponible. Le script utilise un seul node englobant les deux branches.
3. Déclarer sur cet agent les variables TP5_SHA (SHA complet du commit figé), TP5_IMAGE_17 et TP5_IMAGE_21 (références exactes fournies par le professeur, tag versionné ou digest). Préférer des digests si fournis. Vérifier que les images sont présentes et autorisées avant de lancer les jobs. Le précontrôle docker image inspect échoue si elles manquent. Aucun pull explicite. Les images doivent fournir sh, cat, grep, tar, Java et Maven. Préparer les dépendances Maven sur l’agent avec autorisation.
4. Vérifier la console. Chaque job contrôle HEAD, crée une archive Git de pom.xml et src et la distribue par stash/unstash. Comparer son SHA-256 sur les deux branches et entre jobs. Les deux ws sont distincts et sélectionnés avant docker.image(...).inside. Le sous-dossier de sources de chaque JDK est renouvelé à chaque essai. Les caches .m2/repository, séparés par job et JDK, restent hors de ce sous-dossier. Utiliser des chemins sans espaces.
5. Dans chaque conteneur, relever java -version, mvn -version et mvn -B clean verify. Vérifier les propriétés java.specification.version dans les XML, les trois suites (8, 5, 10 tests) et les résultats JUnit dans les stages nommés. La publication est tentée dans finally. Les XML réussis et versions.txt sont archivés sous jdk-17 et jdk-21. Jenkins peut agréger les résultats dans la vue globale. Utiliser les archives distinctes pour le rapport.

## Protocole de mesure

Conserver le même agent, nombre de cœurs, limites mémoire, stockage, versions Maven, options et charge externe. Noter les deux ID Docker et la taille initiale des dépôts Maven. Une taille non nulle ne garantit pas un cache complet. Chercher les téléchargements dans les logs. Faire une chauffe par job, l’exclure, puis au moins trois paires alternées (séquentiel puis parallèle, ordre inversé, puis ordre initial). Ne pas vider de cache. Écarter les essais échoués ou affectés par une activité concurrente en conservant leur diagnostic.

Les logs TP5 indiquent duree_ms par JDK et total_ms autour du bloc de tests, hors checkout et préparation commune. Le bloc inclut workspace, extraction, conteneur, tests et publications. Relever séparément la durée totale du build Jenkins, hors attente en file. Vérifier le chevauchement réel dans la chronologie. Ne pas additionner les durées des branches parallèles. Utiliser les médianes des durées totales Jenkins des essais valides pour le résultat principal et comparer aussi les blocs de tests à périmètre identique.

| Paire | Mode | Job / build / SHA | JDK 17 ms | JDK 21 ms | Bloc ms | Build total ms | Images et caches |
|---|---|---|---:|---:|---:|---:|---|
| 1 | Séquentiel | à relever | — | — | — | — | — |
| 1 | Parallèle | à relever | — | — | — | — | — |
| 2 | Parallèle | à relever | — | — | — | — | — |
| 2 | Séquentiel | à relever | — | — | — | — | — |
| 3 | Séquentiel | à relever | — | — | — | — | — |
| 3 | Parallèle | à relever | — | — | — | — | — |

Pour deux durées positives S (séquentiel) et P (parallèle), exprimées dans la même unité, calculer le gain en pourcentage avec (S − P) / S × 100 et l’accélération avec S / P. Un gain négatif indique un ralentissement. Comparer les logs Surefire, les versions réelles, les téléchargements, l’attente Docker, les limites CPU et mémoire et les entrées-sorties avant de conclure.

## Constats locaux et preuves à joindre

Windows, Docker Desktop 4.52.0.210994, CLI 29.0.1, contexte desktop-linux, service arrêté et moteur inaccessible. Inventaire des images inconnu. Environ 13,35 Gio disponibles sur C au relevé. Aucun agent Linux confirmé dans la configuration locale inspectée. Les fichiers .jpi de Git, JUnit et des composants Pipeline inspectés sont présents. Docker Pipeline et Docker Commons n’ont pas été trouvés. Vérifier l’instance de TP et les plugins actifs.

Le build principal local mvn -B clean verify a réussi en 25,883 s sur JDK 21.0.8 avec release 17. Les 23 tests passent. JaCoCo mesure 320/340 instructions, 63/67 lignes et 24/26 branches. Ce temps local est exclu du tableau. La compilation Groovy séparée et les contrôles de syntaxe shell ne valident pas l’exécution Jenkins. Aucun essai Docker ni JDK 17 effectué.

Pour chaque preuve, indiquer le SHA, le nom du job et le numéro du build. Conserver les deux rapports JUnit par JDK, les vues des stages et leurs durées, les versions et les caches dans la console, les SHA des sources et le tableau calculé. Ajouter le diagnostic de tout écart. Les verdicts et les durées Jenkins restent à recueillir.
