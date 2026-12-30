# Code 212 Projets — Chantiers 01 et 02

Le [chantier 02](CHANTIER-02.md) ajoute le client HTTP de résultats de build et deux interactions Pact JVM. La commande complète ci-dessous génère `target/pacts/code212-projets-simulated-build-api.json` avec Surefire puis le vérifie avec Failsafe. Le fournisseur démarre sur un port local dynamique. Aucun broker Pact ni serveur de build externe à configurer.

Projet Maven autonome. Le POM et le Jenkinsfile à la racine du dépôt concernent les réservations. Les sources de départ proviennent de Siham El Asli, commit `76b7b3221c7b0eef0c699893393cf6bddb5e8976`. Le ZIP pédagogique original n’a pas été retrouvé. Voir [CHANTIER-01.md](CHANTIER-01.md) pour les écarts, les mesures et le protocole Jenkins.

## Construire et essayer depuis PowerShell

Depuis la racine du dépôt, utiliser le JDK 21, Maven 3.9.9 et un moteur Docker Linux. La cible de compilation est Java 17. Testcontainers utilise postgres:16 et Ryuk. Aucun fichier .env ni serveur PostgreSQL permanent n’est nécessaire pour les tests.

```powershell
Set-Location code212-projets
$mvn = 'C:\Program Files\JetBrains\IntelliJ IDEA Community Edition 2024.3.2.2\plugins\maven\lib\maven3\bin\mvn.cmd'
docker version
& $mvn -B clean verify
if ($LASTEXITCODE) { throw 'Échec Maven' }
java -jar target/code212-projets-1.0.0.jar --demo
java -jar target/code212-projets-1.0.0.jar 8081
```

Le premier lancement montre les trois parcours métier en mémoire avec des SHA et digests fictifs. Le second démarre un serveur local. Dans une autre console, exécuter `curl.exe -fsS http://127.0.0.1:8081/health`. Le résultat attendu est HTTP 200 et `ok`. Arrêter par Ctrl+C. Ce point de contrôle vérifie la disponibilité du processus. Les tests JDBC vérifient la base. Le JAR simple ne contient pas les bibliothèques JDBC et Flyway.

## Base persistante facultative

Le Compose repris de Siham est destiné à une base de développement séparée. Ne jamais appliquer la migration de démonstration défectueuse sur cette base. Depuis le dossier du projet, copier .env.example vers .env s’il n’existe pas, puis renseigner un secret local sans le publier. Le port par défaut 55432 est lié à 127.0.0.1. Utiliser un nom de projet Compose distinct pour isoler le volume postgres_data.

```powershell
docker compose -p code212projets01 up -d --wait
docker compose -p code212projets01 ps
```

Compose lit .env. Java lit les variables du processus. Fournir POSTGRES_USER et POSTGRES_PASSWORD par l’environnement sécurisé du terminal avec les valeurs de cette base. Adapter l’URL aux paramètres choisis. Le lanceur de migration utilise Maven pour charger les dépendances.

```powershell
$env:JDBC_DATABASE_URL = 'jdbc:postgresql://127.0.0.1:55432/code212_projets'
& $mvn compile org.codehaus.mojo:exec-maven-plugin:3.5.0:java '-Dexec.mainClass=ma.uca.code212.projets.persistence.DatabaseMigration'
```

Cette procédure facultative n’a pas été exécutée pour les preuves. La validation du chantier utilise exclusivement des bases éphémères. Aucune livraison réelle n’est effectuée.
