# Chantier 02 — Vérifier le contrat du résultat de build

La page 2 de l’énoncé de Walid Bouarifi demande de générer un contrat GET côté consommateur, de le vérifier côté fournisseur dans Jenkins, puis de démontrer qu’une réponse privée de `commit` bloque la promotion. Il faut rétablir le champ et conserver le test métier qui refuse un autre SHA. La voie de production reste simulée.

## Provenance et fichiers

Base locale `feature/code212-projet02` au commit `6b627b20df8179d1e9dcdd1f5ba972af4e2218d2`. Les cinq classes du package `ma.uca.code212.projets.build` proviennent de Siham El Asli sur `origin/feat/code212-projets`, révision inspectée `b634b8c936bcc2922dbfdc3ffe869fe836ac1b48`. Historique de cette contribution : ajout `3f4e1dd`, démonstration `c94df8c`, correction `bd7fc49`. Seuls les fichiers utiles au contrat ont été repris.

| Fichier | Rôle |
|---|---|
| src/main/java/ma/uca/code212/projets/build/BuildResultHttpClient.java | Client Java HttpClient, délai de 5 s, validation de la réponse et conversion en BuildResult |
| src/test/java/ma/uca/code212/projets/build/BuildResultHttpClientTest.java | 15 cas négatifs HTTP, JSON, champs, types et numéro incohérent |
| src/test/java/ma/uca/code212/projets/build/BuildResultPactTest.java | Deux interactions contre le mock Pact. Adaptation locale des matchers entier et booléen |
| src/test/java/ma/uca/code212/projets/build/SimulatedBuildApi.java | HttpServer sur 127.0.0.1 et port dynamique, fermé après chaque interaction |
| src/test/java/ma/uca/code212/projets/build/BuildResultProviderIT.java | Chargement du fichier obligatoire et vérification HTTP des deux états par Pact |
| pom.xml | Jackson Databind 2.21.4, modules junit5 consommateur et fournisseur Pact JVM 4.6.21 en test, configuration Maven |
| Jenkinsfile | Deux stages, contrôles des rapports, archivage et blocage de la livraison |
| README.md et CHANTIER-02.md | Utilisation et preuves |

## Contrat

`code212-projets` demande à `simulated-build-api` un `GET /builds/{buildNumber}` avec `Accept: application/json`. Réponse 200, `Content-Type: application/json`. Exemple du scénario réussi dans le contrat Pact V3 :

```json
{"commit":"aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa","buildNumber":3000000001,"passed":true}
```

L’autre état utilise 3000000002, quarante caractères b et false. Ces valeurs sont des exemples de test. Pact exige les trois champs avec une expression régulière SHA hexadécimale sur 40 caractères, un entier et le type booléen. Le client exige aussi un entier positif représentable en long égal au numéro demandé. Il remonte une IOException pour les erreurs HTTP et les réponses JSON invalides.

Un SHA valide au format peut appartenir à une autre soumission. C’est `Submission.applyBuildResult` qui compare sa valeur. `SubmissionTest.rejectsBuildForAnotherCommitWithoutChangingSubmission` contrôle le refus sans mutation. La suite JDBC le vérifie aussi après relecture. Les tests d’idempotence, de migration V1 et de santé restent inchangés.

## Exécution dans code212-projets

Utiliser le JDK 21, Maven 3.9.9 et Docker Linux pour PostgreSQL. Aucun broker Pact requis. Lancer `mvn -B clean verify` ou utiliser le chemin Maven indiqué dans le README. Surefire exécute les classes *Test à la phase test et écrit `target/pacts/code212-projets-simulated-build-api.json`. Failsafe exécute les *IT à integration-test et rend le verdict à verify. L’ordre entre classes JUnit d’une même phase est indifférent.

Le pipeline utilise le même workspace pour ces deux commandes successives :

```powershell
mvn -B clean test
if ($LASTEXITCODE) { throw 'Échec consommateur' }
mvn -B verify '-DconsumerAlreadyTested=true'
if ($LASTEXITCODE) { throw 'Échec intégration' }
```

La propriété évite uniquement de rejouer Surefire lors de la seconde commande. Ne pas utiliser cette commande seule ni nettoyer target entre les deux. Le premier stage nettoie les résultats précédents. Chaque stage publie ses XML JUnit en post/always et tente leur archivage en finally. Le premier archive aussi le JSON avec empreinte. Les contrôles exigent les deux interactions, les XML Pact des deux côtés, au moins 42 résultats Surefire et 13 Failsafe, dont les 11 tests JDBC et le test Flyway. Les erreurs, rapports obligatoires absents, tests ignorés ou résultats instables bloquent la livraison de démonstration.

## Résultats locaux

| Essai | Durée Maven | Résultat | Code |
|---|---:|---|---:|
| A, clean verify | 1 min 22 s | 42 Surefire et 13 Failsafe réussis | 0 |
| B1, clean test en copie isolée | 25,712 s | 42 réussites et contrat généré | 0 |
| B2, verify dans la même copie avec consumerAlreadyTested | 44,134 s | 11 réussites JDBC, 2 échecs Pact | 1 |
| C, clean verify dans le projet intact | 55,420 s | 55 réussites, aucun échec, erreur ou test ignoré | 0 |
| missing, vérification isolée sans JSON | 11,858 s | Refus dans requireConsumerContract avant les interactions | 1 |

Après A, slf4j-simple de test est passé de 1.7.36 à 2.0.17 pour retrouver les traces Testcontainers avec l’API chargée par Pact. La comparaison rouge/vert B et C utilise le même POM. Le seul changement de source dans la copie B est le retrait de la paire commit dans la réponse du serveur. Les deux interactions ont échoué avec `Actual map is missing the following keys: commit`. Le contrat consommateur est identique dans A, B et C, SHA-256 `6b3c81dd4cd20ff2366fcc8897d8ab424a21c9db6752ee9a1ebf0833eb92e632`. Le retour au fournisseur complet rétablit les deux vérifications.

Pour le contrôle supplémentaire, copier target/classes et target/test-classes avec le POM dans un dossier sans target/pacts, puis exécuter `mvn -B -Dit.test=BuildResultProviderIT failsafe:integration-test failsafe:verify`. Les rapports B2 incluent aussi les XML Surefire de B1, à compter une seule fois.

Les preuves se trouvent sous `Documents/Code212-preuves/Projet02/Chantier02/validation-6b627b2` dans les dossiers du tableau. Les durées murales et les codes de sortie figurent dans result.txt. Les huit JAR Pact inspectés ont un niveau de classe maximal 61 hors entrées multi-versions. Compilation release 17 et exécution JDK 21.0.8 uniquement. Le Jenkinsfile a été compilé comme script Groovy et ses contrôles PowerShell ont été essayés sur les rapports locaux. L’exécution Jenkins reste à prouver.

## Validation Jenkins à effectuer après autorisation

1. Publier la version correcte sur la branche personnelle après accord. Dans `code212-projets-multibranch`, vérifier le Script Path `code212-projets/Jenkinsfile`, le label windows, les outils JDK21 et Maven. Indexer la branche et relever le SHA. Conserver la vue des stages, le rapport JUnit et le contrat archivé.
2. Après autorisation distincte, retirer uniquement la ligne `"commit", result.commitSha(),` du Map.of dans SimulatedBuildApi. Publier la démonstration et attendre son résultat. Capturer le contrat inchangé, les deux échecs de BuildResultProviderIT, le message identifiant commit, le verdict Maven et le stage de livraison ignoré.
3. Après collecte et accord, rétablir exactement la ligne et comparer l’arbre Git au premier vert. Capturer les deux vérifications Pact réussies, les 55 tests, la livraison et le verdict final. Associer chaque capture au numéro Jenkins et au SHA. Les builds du chantier 01 ne prouvent pas cette séquence Pact.
