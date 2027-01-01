# Réservation de matériel · Code 212

## Chantier 05 — Bloquer une version dégradée

La [simulation Docker locale](CHANTIER-05.md) compare deux conteneurs sous charge.
Sur 120 requêtes par version, le contrôleur a accepté la candidate saine (p95 de
37,74 ms) et refusé la candidate ralentie (883,52 ms) au seuil de 300 ms.
Recalculer le tableau et le graphique depuis les [mesures originales](preuves/chantier05)
avec `python ci/bilan05.py`. Cette vérification hors ligne ne touche pas à Docker.

Service Java 17 pour un catalogue de matériel et la réservation de créneaux. Le domaine gère les réservations, les conflits horaires et les annulations en mémoire. Le serveur HTTP de démonstration expose trois routes GET et écoute uniquement sur la machine locale. Les opérations métier de création et d’annulation sont couvertes par les tests et restent dans le service Java.

## Démarrage local

Avec un JDK 17+, Maven 3.9+ et accès à Maven Central ou au miroir de l’établissement pour le premier build :

```sh
mvn -B clean verify
java -jar target/reservations-1.0.0.jar 8080
```

Depuis un second terminal :

```sh
curl -fsS http://127.0.0.1:8080/health
curl -fsS http://127.0.0.1:8080/materiels
curl -fsS http://127.0.0.1:8080/reservations
```

La première commande renvoie `ok`. Le catalogue contient trois matériels et une réservation de démonstration apparaît dans la liste. Arrêtez le serveur avec Ctrl+C.

## Image OCI locale

Créez d’abord le JAR autonome avec Maven. Docker copie cet artefact dans une image Eclipse Temurin JRE 17. `mvn clean verify` requiert Docker pour la suite PostgreSQL Testcontainers.

```powershell
mvn -B clean verify
docker build --provenance=false --sbom=false -t code212-projets:local .
docker run -d --name code212-projets-smoke -p 127.0.0.1:18080:8080 code212-projets:local
```

Quand le serveur a démarré, vérifiez les routes depuis l’hôte puis arrêtez le conteneur.

```powershell
curl.exe -fsS -i http://127.0.0.1:18080/health
curl.exe -fsS http://127.0.0.1:18080/materiels
curl.exe -fsS http://127.0.0.1:18080/reservations
docker stop code212-projets-smoke
docker rm code212-projets-smoke
```

`/health` renvoie HTTP 200 avec `ok`. Les deux autres routes affichent le catalogue et la réservation de démonstration. Le conteneur tourne avec l’UID et le GID `10001`. Il écoute sur `0.0.0.0:8080` dans le conteneur, et la commande ci-dessus publie le port uniquement sur la boucle locale de l’hôte. Hors Docker, le lancement `java -jar target/reservations-1.0.0.jar 8080` conserve l’écoute sur `127.0.0.1`. Un deuxième argument permet de choisir une autre adresse d’écoute.

## PostgreSQL et migrations Code 212 Projets

Copiez `.env.example` vers `.env` et renseignez `POSTGRES_PASSWORD` avec un mot de passe local. Git ignore `.env`. Démarrez PostgreSQL 16 et attendez son état sain avec Docker Compose.

```powershell
docker compose up -d --wait
docker compose ps
```

Le port hôte par défaut est `55432`, accessible sur `127.0.0.1`. Si ce port est occupé, changez `POSTGRES_PORT` dans `.env` et utilisez le même port dans l’URL JDBC. Le volume `postgres_data` conserve les données après l’arrêt du conteneur. Les variables d’initialisation PostgreSQL s’appliquent à la création d’un volume vide.

Définissez `POSTGRES_USER` et `POSTGRES_PASSWORD` dans le terminal qui exécute Maven, avec les mêmes valeurs que dans `.env`. Compose lit `.env` et Java lit les variables du terminal. Avec la base et le port par défaut, lancez les migrations ainsi.

```powershell
$env:JDBC_DATABASE_URL = 'jdbc:postgresql://127.0.0.1:55432/code212_projets'
mvn compile org.codehaus.mojo:exec-maven-plugin:3.5.0:java '-Dexec.mainClass=ma.uca.code212.projets.persistence.DatabaseMigration'
```

Flyway affiche le nombre de migrations appliquées. Une deuxième exécution contre le même schéma doit afficher `0`. Le lancement de l’application de réservation reste indépendant de PostgreSQL.

### Tests d’intégration

Exécutez `mvn clean verify` avec un moteur Docker capable de démarrer des conteneurs Linux. Testcontainers démarre une instance PostgreSQL 16 sur un port hôte dynamique, puis Flyway applique les migrations du projet. Le conteneur est arrêté à la fin de la suite. Les tests utilisent les paramètres fournis par le conteneur. Ils sont indépendants du Docker Compose local et de `.env`.

Docker doit être accessible pour que `verify` réussisse. Les rapports unitaires Surefire se trouvent dans `target/surefire-reports/` et les rapports d’intégration Failsafe dans `target/failsafe-reports/`.

## Contrat consommateur de l’API de build simulée

`BuildResultHttpClient` appelle `GET /builds/{buildNumber}` sur l’URL de base fournie au client. Ce chemin appartient à l’API simulée du projet. Il ne fait pas partie de l’API native de Jenkins.

Une réponse HTTP 200 contient un objet JSON. `commit` contient un SHA Git complet de 40 caractères hexadécimaux, `buildNumber` est un entier JSON positif représentable par un `long` et doit correspondre au numéro demandé, et `passed` est un booléen JSON.

`mvn -Dtest=BuildResultPactTest test` lance les deux interactions consommateur contre le serveur HTTP mock de Pact. `mvn clean verify` les exécute aussi. Le contrat généré est `target/pacts/code212-projets-simulated-build-api.json`. Les vérifications de réponses invalides utilisent un serveur HTTP de test distinct et ne génèrent pas d’interactions dans Pact.

### Vérification du fournisseur simulé

`mvn clean verify` génère d’abord le contrat avec Surefire. Failsafe exécute ensuite `BuildResultProviderIT` à partir du contrat généré. Pact rejoue les interactions sur un fournisseur `HttpServer` indépendant, sur un port local dynamique. Le serveur s’arrête après chaque interaction. Un contrat absent ou illisible, ou une interaction en échec, bloque le build.

Pour lancer uniquement la génération du contrat et sa vérification HTTP, utilisez `mvn clean verify '-Dtest=BuildResultPactTest' '-Dit.test=BuildResultProviderIT'`. Le rapport fournisseur se trouve dans `target/failsafe-reports/TEST-ma.uca.code212.projets.build.BuildResultProviderIT.xml`.

Le pipeline Jenkins existant lance le build complet et publie les rapports XML Surefire et Failsafe. En cas d’échec de la vérification Pact, le stage de build échoue avant l’archivage et la promotion.

## Jenkins

Configurez un **Multibranch Pipeline** avec `Jenkinsfile` comme chemin du script. L’agent doit porter le label `windows`, disposer de Git et de PowerShell, et avoir accès aux installations Jenkins nommées `JDK21` et `Maven`.

Le compte Windows `jenkins-service` doit trouver `docker.exe` dans son `PATH` et pouvoir joindre un moteur Docker Linux depuis le processus de l’agent. Vérifiez `docker version --format '{{.Server.Os}}'` depuis cet agent. Le résultat attendu est `linux`. Un test dans la session Windows interactive ne vérifie pas les droits du service. L’administrateur doit vérifier le contexte ou l’endpoint Docker vu par le service et les droits correspondants. Selon le mode d’installation de Docker Desktop et le backend choisi, cela peut impliquer de vérifier l’appartenance à `docker-users`. Le moteur doit rester disponible pendant le job, y compris sans session interactive si Jenkins fonctionne dans ces conditions.

Testcontainers doit pouvoir récupérer les images PostgreSQL et Ryuk si elles sont absentes du cache, démarrer les conteneurs et joindre leurs ports dynamiques. Le job n’a besoin ni du fichier `.env` ni du PostgreSQL de Docker Compose.

Jenkins publie les rapports Surefire et Failsafe disponibles, même si Maven échoue. Une livraison exige deux suites non vides, sans échec ni test ignoré. L’approbation et le contrôle `/health` sur le port `9090` restent réservés à `main`.

### Construction et publication OCI

Après `mvn clean verify`, Jenkins archive le contrat Pact, construit `ghcr.io/sihamelasli/code212-projets:<SHA Git complet>` et compare le SHA-256 du JAR embarqué avec celui du workspace. Les labels OCI indiquent le commit et le dépôt source. Seules les branches exactes `feat/code212-projets` et `main` publient. Les builds de PR sont exclus. Dans Jenkins, réservez l’accès au credential de publication aux jobs et révisions de confiance du Multibranch Pipeline.

Configurez le credential **Username with password** `ghcr-credentials-v2`, avec le PAT classique existant autorisé à écrire dans `sihamelasli`. L’agent Windows doit avoir Docker Buildx, l’accès au pipe du moteur Linux et à `ghcr.io`, ainsi que l’accès à l’image `anchore/syft:v1.38.0`. Le pipeline utilise un `config.json` temporaire à ACL privée, supprimé en `finally`. Il effectue jusqu’à trois tentatives par commande de registre en cas d’erreur réseau transitoire reconnue. Les erreurs d’authentification ou d’autorisation arrêtent immédiatement la publication.

Après `docker push`, Buildx interroge GHCR et compare le digest distant à celui annoncé par le push. Jenkins archive avec empreinte le contrat Pact, le JAR et les preuves dans `target/delivery/` :

- `oci-digest.txt` contient le digest du manifeste dans GHCR.
- `image.cdx.json` est le SBOM CycloneDX généré par Syft sur le système de fichiers final de l’image (`squashed`). Le pipeline le complète avec les coordonnées Maven présentes dans les fichiers `pom.properties` du JAR, après avoir confirmé par SHA-256 qu’il s’agit du JAR embarqué. Le scan ne garantit pas d’identifier les bibliothèques fusionnées par Shade qui ont perdu leurs métadonnées. Les dépendances de test absentes de l’image sont hors périmètre.
- `provenance.json` contient le commit, le numéro et l’URL du build Jenkins, le SHA-256 du JAR, le tag et la référence OCI par digest, ainsi que le SHA-256 du SBOM. C’est un manifeste de build Jenkins non signé.

Sur `main`, après l’approbation manuelle, Jenkins relit le digest du tag dans GHCR. Un digest différent ou indisponible bloque le démarrage de promotion sur `/health`.

Pour reproduire les contrôles localement sans publier, utilisez PowerShell et Docker Linux.

```powershell
mvn -B clean verify
powershell.exe -NoProfile -ExecutionPolicy Bypass -File ci/Test-ReleaseChecks.ps1
docker build --provenance=false --sbom=false -t code212-projets:local .
$imageId = docker image inspect --format '{{.Id}}' code212-projets:local
powershell.exe -NoProfile -ExecutionPolicy Bypass -File ci/New-ImageSbom.ps1 -ImageId $imageId
```

Le script de test accepte un digest identique et exige le rejet d’un digest valide mais différent. Il vérifie aussi qu’un timeout peut être retenté et qu’un refus ne l’est jamais.

## Chantier 06 — Mesurer les livraisons et le pipeline Jenkins

La recette Docker locale après le build #1 donne un délai commit–recette de **148,659 minutes**. Une livraison observée sur 4 827,933 secondes correspond à **17,90 livraisons/jour** après normalisation. Cet échantillon unique ne permet pas de généraliser.

Sur cinq builds par série, le passage de quatre sessions PowerShell de préparation OCI à une seule s’accompagne d’une baisse médiane de **59,67 %** pour cette préparation et de **14,91 %** pour Jenkins. La charge et les durées Maven varient aussi.

[Protocole et limites](CHANTIER-06.md) · [Événements réels](preuves/chantier06/evenements.csv) · [Statistiques](preuves/chantier06/comparaison.csv) · [Graphiques HTML à ouvrir localement](preuves/chantier06/figure91.html)

Depuis la racine, exécuter `python -B ci/reproduire06.py` avec Python 3.11 ou plus récent pour contrôler les calculs et les graphiques hors ligne. Le CSV pédagogique fictif est séparé des mesures réelles.
