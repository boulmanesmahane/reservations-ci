# Chantier 01 — Persister et tester avec PostgreSQL

## Objectif et provenance

Pages 1 et 2 de l’énoncé Code 212 Projets, ENSA Marrakech. Conserver les versions, leur commit, leur statut, leur build et leur digest. Prouver sur PostgreSQL éphémère le refus d’un mauvais SHA, le traitement d’un résultat répété et le blocage de la livraison par une erreur Flyway.

Le ZIP initial du professeur n’a pas été retrouvé. La récupération sélective part de Siham El Asli, branche origin/feat/chantier-1-persistence, commit 76b7b3221c7b0eef0c699893393cf6bddb5e8976. Sont repris les packages domain et persistence, les trois classes de tests, la migration V1, le principe du POM, les paramètres PostgreSQL, Compose et le modèle .env. Les cinq tests du kit ne peuvent pas être authentifiés séparément.

La branche personnelle feature/code212-projet02 part de 401cc3753e735757b24f6a853d9e30c08ab08872. Le sous-projet ajoute son POM adapté, un point d’entrée HTTP et une démo en mémoire, une recherche par SHA, deux cas JDBC et une assertion d’idempotence, un test HTTP, une journalisation de test et un pipeline dédié. Il ne nécessite aucune classe de réservation.

## Stockage et règles

La [migration V1](src/main/resources/db/migration/V1__create_projects_and_submissions.sql) crée projects et submissions. Les UUID sont les clés primaires. La clé étrangère project_id relie chaque version à son projet. La révision est un entier positif. La contrainte UNIQUE(project_id, revision) préserve V1 et V2. Plusieurs révisions peuvent référencer le même SHA. La recherche par projet et SHA renvoie donc une liste ordonnée. Le SHA est normalisé en minuscules et validé sur 40 caractères hexadécimaux.

Le modèle Submission commence en VERIFYING sans build ni digest. Un build positif en numéro et correspondant au commit conduit à VERIFIED ou TO_FIX selon son verdict. Un SHA différent est rejeté avant mutation. Le même résultat est sans effet et conserve updated_at. Un résultat contradictoire ou un changement de numéro après acceptation est refusé. Le premier résultat validé en transaction est conservé.

Le digest est obligatoire et non vide pendant DEPLOYING, READY et DEPLOY_FAILED. Il reste lié au build. Seul READY rend éligible au Product Label. Le schéma conserve la création et la dernière transition, sans historique exhaustif. Les états sont restaurés depuis JDBC. Les requêtes sont paramétrées, les mises à jour verrouillent la ligne avec SELECT FOR UPDATE et toute erreur provoque un rollback. Le test concurrent confronte deux écritures contradictoires.

## Dépendances et environnement

| Composant | Choix et vérification |
|---|---|
| Maven 3.9.9 et JDK 21.0.8 | Compiler 3.13.0 avec release 17. Exécution sous Java 21. Aucun essai sur une JVM 17 distincte |
| JDBC PostgreSQL 42.7.14 | Accès direct par PGSimpleDataSource sans ORM |
| Flyway Core et module PostgreSQL 13.15.0 | Même version pour charger et tracer les migrations depuis classpath:db/migration |
| Testcontainers PostgreSQL et JUnit Jupiter 2.0.5 | PostgreSQL 16 temporaire, port dynamique, Ryuk 0.14.0. Un projet UUID distinct par test |
| JUnit Jupiter 5.11.4, Surefire et Failsafe 3.5.2 | Tests unitaires puis classes *IT à integration-test et verify. Absence de tests bloquante |
| JaCoCo 0.8.12 et JAR 3.4.2 | Rapport à verify et JAR exécutable indépendant |
| slf4j-simple 1.7.36 | Portée test uniquement, version alignée sur slf4j-api observée pour rendre visibles les traces Testcontainers |

Les versions de Siham ont été conservées après vérification sur les trois révisions. Les historiques signalent une absence de liaison SLF4J. Leurs journaux contiennent les traces réellement émises, sans reconstitution. Le premier essai a aussi signalé une écriture native de diagnostic jcmd dans la JVM forkée. Les rapports sont lisibles et les neuf tests d’intégration ont réussi.

## Reproduction et preuves

Voir le [README](README.md) pour les commandes locales, l’endpoint et la connexion facultative par JDBC_DATABASE_URL, POSTGRES_USER et POSTGRES_PASSWORD. Depuis la racine, extraire chaque commit dans un nouveau répertoire temporaire avec git archive. Utiliser le même Maven dans les trois répertoires.

```powershell
$t = Join-Path $env:TEMP ("chantier01-" + [guid]::NewGuid())
New-Item -ItemType Directory $t | Out-Null
$mvn = 'C:\Program Files\JetBrains\IntelliJ IDEA Community Edition 2024.3.2.2\plugins\maven\lib\maven3\bin\mvn.cmd'
foreach ($sha in '0c71fb2','3a27296','76b7b32') {
    git archive --format=zip -o "$t\$sha.zip" $sha
    if ($LASTEXITCODE) { throw $sha }
    Expand-Archive "$t\$sha.zip" "$t\$sha"
    Push-Location "$t\$sha"
    try {
        & $mvn -B clean verify 2>&1 | Tee-Object console.log
        $LASTEXITCODE | Set-Content exit.txt
    } finally { Pop-Location }
}
```

Pour la seconde série, construire code212-projets, puis copier seulement son pom.xml et src dans un répertoire temporaire. Ajouter dans cette copie uniquement le V2__demo_invalid_migration.sql du dossier 3a27296, à côté de V1. Relancer exactement la même commande puis revenir au sous-projet intact pour le dernier essai. Sauvegarder console, code retour, durée et target/surefire-reports et target/failsafe-reports avant tout nouveau clean. Ne jamais introduire la faute sur une base persistante.

Les anciens builds comprennent 17 tests de réservation, 24 tests du domaine et 9 tests JDBC. Le projet autonome conserve les 24 tests du domaine, ajoute le contrôle HTTP et porte la suite JDBC à 11 tests. L’échec attendu se produit dans JdbcSubmissionRepositoryIT.migrateDatabase avant les méthodes d’intégration. Failsafe compte une erreur de classe. Les autres méthodes d’intégration n’ont pas été exécutées pendant ces builds rouges et ne sont pas déclarées ignorées.

## Jenkins

Le build 1 de reservations-multibranch, branche feat/chantier-1-persistence, a extrait 3a27296bad2324741c5a427b75f8b46da9f150bd. Le journal confirme le moteur Linux accessible depuis Jenkins, 41 tests unitaires réussis et l’erreur PostgreSQL 42601 sur CRETAE. Le rapport junitResult.xml contient V2 et l’erreur. Archivage, approbation et démarrage ont été ignorés. Il s’agit du pipeline historique. Il ne valide pas le nouveau Jenkinsfile.

1. Après accord de publication, créer code212-projets-multibranch dans Jenkins. Garder reservations-multibranch et son Script Path inchangés.
2. Choisir GitHub Branch Source, dépôt boulmanesmahane/reservations-ci et limiter la découverte à feature/code212-projet02. Indiquer le Script Path code212-projets/Jenkinsfile. Vérifier Pipeline, Git, JUnit, le label windows, JDK21 et Maven.
3. Scanner la branche. Vérifier le SHA réellement extrait, whoami, docker version et docker info. La session de l’agent doit permettre les conteneurs Linux. Aucun changement de permission requis sur la base du diagnostic historique.
4. Le job exécute Maven dans code212-projets. Le post/always tente les deux publications même en cas d’échec. Les rapports viennent de target/surefire-reports et target/failsafe-reports sous ce dossier. Le contrôle vérifie la présence du test Flyway, les minimums 25 et 11, les échecs et les tests ignorés. Une erreur ou un résultat instable empêche le message de livraison. Aucun déploiement réel.
5. Après autorisation séparée, utiliser une branche pédagogique isolée découverte par le nouveau job pour les états valide, V2 défectueuse et V2 retirée. Conserver les mêmes tests et le même pipeline. Ne jamais modifier la branche de Siham. Contrôler la cause du rouge puis le retour au vert.

### Captures à intégrer au rapport

- Configuration du second Multibranch, dépôt, filtre, Script Path et outils sans secret.
- Console de checkout avec nom du job, numéro du build et SHA, puis diagnostic Docker de l’agent.
- Premier vert, tests Surefire et Failsafe, version PostgreSQL et historique Flyway V1.
- Rouge, détail du rapport JUnit JdbcSubmissionRepositoryIT, V2, SQLSTATE 42601 et ligne CRETAE.
- Vue des stages du même rouge montrant la livraison ignorée.
- Vert restauré avec même suite, 25 + 11 tests, zéro ignoré et message de démonstration.
- Tests nommés de conservation V1/V2, rejet du SHA, idempotence, concurrence et V3. Légender chaque capture avec modification, résultat attendu, observation et interprétation.
## Mesures locales avec mvn -B clean verify

| Etat | Surefire réussis | Failsafe réussis | Erreurs | Code retour | Durée Maven |
|---|---:|---:|---:|---:|---:|
| 0c71fb2 | 41 | 9 | 0 | 0 | 2 min 32 s |
| 3a27296 | 41 | 0 | 1 | 1 | 1 min 09 s |
| 76b7b32 | 41 | 9 | 0 | 0 | 42,580 s |
| Autonome | 25 | 11 | 0 | 0 | 1 min 45 s |
| Copie avec V2 | 25 | 0 | 1 | 1 | 1 min 14 s |
| Autonome rétabli | 25 | 11 | 0 | 0 | 2 min 10 s |

Aucun échec d’assertion ni test ignoré. Les deux erreurs sont dues à CRETAE en ligne 2 de V2 (SQLSTATE 42601). PostgreSQL 16.16 a appliqué V1 via Flyway dans le conteneur de la dernière exécution. La démo en mémoire produit TO_FIX, READY puis DEPLOY_FAILED. Les preuves locales sont dans Documents/Code212-preuves/Projet02/Chantier01/validation-76b7b32.zip. Les durées murales figurent dans result.txt pour chaque état.
