# Chantier 03 — Phase A locale

## Provenance et portée

Page 3 de l’énoncé Code 212 Projets. La phase A couvre la construction, le test HTTP et les inventaires. La branche feature/code212-projet02 était propre au départ et synchronisée sur `3412dd69e0e7f2b761f1d21d3c574a8573fce636`. L’image inclut des changements non commités. Le label de révision indique la base Git. Le suffixe -dirty et le label ma.uca.code212.git.dirty=true identifient cet état. Conserver le diff pour reconstruire les sources.

Le Dockerfile du ZIP pédagogique reste introuvable. Sur origin/feat/code212-projets, Siham El Asli a introduit dans `90c78c0b13d9f2aa479485f96e61df0bf7162054` la base Temurin 17 JRE, le filtrage du contexte, l’utilisateur 10001, le paramétrage réseau et les contrôles OCI. Adaptations locales du modèle de construction : JAR Code212 Projets déjà testé, port 8081, contrôle SHA-256 pendant le build et vérification indépendante dans le conteneur. Le correctif `b634b8c936bcc2922dbfdc3ffe869fe836ac1b48` concerne l’authentification GHCR sous PowerShell. Il a été étudié et laissé hors de cette phase sans publication.

## Reproduction PowerShell depuis code212-projets

Prérequis : Maven 3.9.9, JDK 21, Docker Linux et image eclipse-temurin:17-jre disponible. La commande Maven utilise le chemin local documenté dans le README si mvn est absent du PATH. Ne lancer le build Docker qu’après succès de verify.

```powershell
mvn -B -ntp clean verify
if ($LASTEXITCODE) { throw 'Maven' }
$rev = git rev-parse HEAD
$tag = "code212-projets:$rev-dirty"
$hash = (Get-FileHash target/code212-projets-1.0.0.jar -Algorithm SHA256).Hash.ToLowerInvariant()
docker build --pull=false --network=none --progress=plain --build-arg "GIT_REVISION=$rev" --build-arg GIT_DIRTY=true --build-arg "JAR_SHA256=$hash" -t $tag .
if ($LASTEXITCODE) { throw 'Docker build' }
docker image inspect $tag
$id = docker run --pull=never -d --name "code212-a-$PID" -p 127.0.0.1::8081 $tag
if ($LASTEXITCODE) { throw 'Docker run' }
try {
    $endpoint = docker port $id 8081/tcp
    curl.exe --noproxy "*" --retry 8 --retry-connrefused --retry-delay 1 -i "http://$endpoint/health"
    docker exec $id id -u
    docker exec $id java --version
    docker exec $id sha256sum /app/code212-projets.jar
} finally { docker stop $id }
```

Application accepte le port puis l’adresse d’écoute. Sans argument, elle conserve 127.0.0.1 et 8081. Docker lui passe 8081 et 0.0.0.0. Le port hôte dynamique est limité à la boucle locale. Deux tests supplémentaires vérifient ces modes. Le point de contrôle HTTP fonctionne sans charger les dépendances JDBC externes.

## Mesures locales

- Maven clean verify en 1 min 35 s. 44 tests Surefire et 13 tests Failsafe réussis, aucun échec, erreur ou test ignoré. Les 55 tests existants restent présents, dont deux vérifications Pact fournisseur et onze tests JDBC. PostgreSQL 16.16 et migration V1 confirmés.
- Compilation release 17 avec JDK 21.0.8. Exécution réelle dans Temurin 17.0.21.1 sous UID 10001, utilisateur configuré 10001:10001. GET http://127.0.0.1:52004/health depuis Windows a renvoyé 200 et les trois octets ok suivis de LF. Conteneur code212-phase-a-3412dd6 arrêté volontairement après contrôle.
- Contexte transféré de 27,84 ko. Docker affiche 427 Mo sur disque et 110 Mo de contenu, avec des couches partagées. ID local `sha256:3c70c6883714d0f4b4cc351ec36a70d61004b22335da605eba3aa2234b32259a`. Aucun digest de publication obtenu. Le tag Temurin est mutable, son digest téléchargé est consigné dans pull.log.
- Espace libre C avant et après le pull, respectivement 9 021 919 232 et 9 018 605 568 octets. Ces instantanés ne mesurent pas la taille des couches dans le disque virtuel Docker.

## Inventaires et intégrité

| Fichier | SHA-256 |
|---|---|
| code212-projets-1.0.0.jar, hôte et conteneur | `679271a06198cb302c2173b433ac10a3dd5644550c3b15390c0a7308586646e8` |
| target/bom.json | `a9d3f4836947f6673a4519fdaffb26ba4482aa73f22e3a32cf53be782362c1cd` |
| image-api144.json | `6dee17dac61c9c0335ed079ff3a76d720f68136075d58f977de3ca6405834e75` |

**Image locale.** Preuve principale de l’image, Docker SBOM 0.6.0 avec Syft 0.43.0. La première tentative a produit un fichier vide, puis l’appel direct a révélé une API cliente 1.41 inférieure au minimum 1.44. Le réglage temporaire suivant dans un processus PowerShell dédié a réussi sans installation.

```powershell
$env:DOCKER_API_VERSION = '1.44'
$env:SYFT_CHECK_FOR_APP_UPDATE = 'false'
docker sbom --format cyclonedx-json --output target/image-api144.json $tag
```

Le document CycloneDX 1.4 décrit 153 composants détectés dont ma.uca.code212/code212-projets 1.0.0. Syft signale des propriétés Go et relations de fichiers omises. L’inventaire est limité aux détections du scanner. Sa valeur metadata.component.version ne sert pas à identifier un manifeste publié. Utiliser image-inspect.json pour l’ID local et runtime.txt pour la version Java.

**Projet Maven.** Le plugin stable org.cyclonedx:cyclonedx-maven-plugin:2.9.3 exécute makeBom à verify. CycloneDX 1.6 identifie ma.uca.code212:code212-projets:1.0.0 comme composant racine de type library et répertorie huit dépendances de production directes et transitives : Jackson Databind, Annotations et Core, PostgreSQL JDBC, Checker Qual, Flyway Core, modules Flyway PostgreSQL et CockroachDB. Les dépendances de test sont exclues. Le JAR léger de 27 745 octets ne contient aucun JAR imbriqué. Le graphe Maven ne décrit ni le système Linux ni le JRE ni les seules classes embarquées.

Les deux documents ont été contrôlés avec JsonParser de CycloneDX Core Java 9.0.5, chacun selon sa version de schéma. Zéro erreur. Le validateur a signalé deux mots-clés de métadonnées inconnus, meta:enum et deprecated.

## Suite en attente

Preuves hors Git sous Documents/Code212-preuves/Projet02/Chantier03/Phase-A. Restent la production depuis une révision propre, la publication OCI, la relecture du digest distant, la provenance vérifiable liant SHA, build et digest, puis la démonstration d’acceptation et de refus avant promotion. Aucun changement Jenkins dans cette phase.
