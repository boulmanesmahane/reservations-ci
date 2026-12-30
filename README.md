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

## Jenkins

Configurez un **Multibranch Pipeline** avec `Jenkinsfile` comme chemin du script. L’agent doit porter le label `windows`, disposer de Git et de PowerShell, et avoir accès aux installations Jenkins nommées `JDK21` et `Maven`.

Le compte Windows `jenkins-service` doit trouver `docker.exe` dans son `PATH` et pouvoir joindre un moteur Docker Linux depuis le processus de l’agent. Vérifiez `docker version --format '{{.Server.Os}}'` depuis cet agent. Le résultat attendu est `linux`. Un test dans la session Windows interactive ne vérifie pas les droits du service. L’administrateur doit vérifier le contexte ou l’endpoint Docker vu par le service et les droits correspondants. Selon le mode d’installation de Docker Desktop et le backend choisi, cela peut impliquer de vérifier l’appartenance à `docker-users`. Le moteur doit rester disponible pendant le job, y compris sans session interactive si Jenkins fonctionne dans ces conditions.

Testcontainers doit pouvoir récupérer les images PostgreSQL et Ryuk si elles sont absentes du cache, démarrer les conteneurs et joindre leurs ports dynamiques. Le job n’a besoin ni du fichier `.env` ni du PostgreSQL de Docker Compose.

Jenkins publie les rapports Surefire et Failsafe disponibles, même si Maven échoue. Une livraison exige deux suites non vides, sans échec ni test ignoré. L’approbation et le contrôle `/health` sur le port `9090` restent réservés à `main`.
