# Réservation de matériel · Code 212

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

Après `mvn clean verify`, Jenkins archive le contrat Pact puis construit l’image `ghcr.io/boulmanesmahane/code212-projets:<SHA Git complet>`. Le Dockerfile copie le JAR validé sans relancer Maven. Le pipeline compare le SHA-256 du JAR embarqué avec celui du workspace. Les labels `org.opencontainers.image.revision` et `org.opencontainers.image.source` indiquent le commit et le dépôt source. Le build désactive pour cette étape la génération du SBOM et de la provenance.

Le job doit avoir accès à l’identifiant Jenkins `ghcr-credentials` de type **Username with password**. Renseignez le nom du compte GitHub et, comme mot de passe, un jeton personnel classique avec `write:packages` et un compte habilité à publier dans l’espace `boulmanesmahane`. L’agent Windows doit disposer de Docker Buildx, accéder au moteur Linux et joindre `ghcr.io`. Jenkins transmet le jeton via `--password-stdin`, se déconnecte dans un bloc de nettoyage et supprime la configuration Docker temporaire de cette publication.

Après `docker push`, `docker buildx imagetools inspect` interroge GHCR et confirme le digest du manifeste distant. La console indique le commit, le numéro du build Jenkins et la référence `ghcr.io/boulmanesmahane/code212-projets@sha256:…`. Ce digest identifie l’image dans le registre. Le SHA-256 du JAR sert au contrôle d’intégrité de l’artefact, et l’ID de l’image identifie sa version locale. Un échec de construction, de publication ou de vérification du digest bloque l’archivage de livraison et la promotion.
