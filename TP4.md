# TP4 — Analyse SonarQube et blocage de la livraison

Référence : page 3 du document officiel Enonces_TP_Jenkins_stylise (1).pdf. Les essais locaux utilisent la branche fix/finalisation-partie1, base c275200 avec modifications non commitées. Aucun job Jenkins ni verdict SonarQube n’a été exécuté pour ces essais.

## Préparer Jenkins avec l’encadrant

1. Dans Administrer Jenkins → Plugins → Installés, vérifier que Pipeline Declarative, Pipeline Basic Steps, Pipeline Nodes and Processes, Git, JUnit, Coverage, SonarQube Scanner for Jenkins et Pipeline Input Step sont actifs. Garder Pipeline Multibranch et GitHub Branch Source pour les PR. Les fichiers locaux sonar.jpi et coverage.jpi n’ont pas été trouvés sous C:\ProgramData\Jenkins\.jenkins\plugins. Vérifier l’instance qui exécutera le job. Aucune installation effectuée.
2. Dans Pipeline Syntax → Snippet Generator, vérifier la disponibilité de junit, recordCoverage (parseur JACOCO et failOnError), withSonarQubeEnv et waitForQualityGate. Valider le Jenkinsfile avec le validateur déclaratif de cette instance avant activation. Si une étape manque, faire vérifier la version et l’activation du plugin. Ne pas retirer la barrière.
3. Sur l’agent Windows, vérifier Git, PowerShell, java -version et mvn -version sous le compte Jenkins. Vérifier la connectivité et le certificat du serveur, les exigences Java du scanner validé et la prise en charge des branches et PR par l’édition du laboratoire. Conserver la compilation Java 17. Utiliser seulement des sources de confiance avec les identifiants du laboratoire.
4. Faire sélectionner un projet dédié, le profil et le Quality Gate prévus. Relever la définition du nouveau code, sa référence, le seuil de couverture et le minimum de lignes applicable. Confirmer que le compte possède le droit d’analyse. Ne pas attribuer à une PR les résultats du projet principal.
5. Dans Credentials, créer ou réutiliser un Secret text pour le jeton d’analyse à portée minimale, accessible à l’installation Jenkins autorisée. Dans Administrer Jenkins → Système → SonarQube servers, renseigner le nom exact, l’URL fournie et sélectionner cet identifiant. Activer l’injection de l’environnement si nécessaire. Le pipeline utilise l’identifiant de cette installation. Ne jamais placer la valeur dans Git, dans les options Maven ou dans les captures.
6. Dans SonarQube, créer ou vérifier le webhook du projet vers l’URL de base de Jenkins suivie de `/sonarqube-webhook/`, barre finale comprise. Vérifier le trajet serveur vers Jenkins, y compris le proxy éventuel. Si le laboratoire impose un secret de webhook, le configurer des deux côtés avec un identifiant distinct dans les options avancées de l’installation Jenkins. Vérifier la livraison HTTP 2xx et la concordance de l’identifiant de tâche avec le build.

## Variables externes obligatoires

Définir ces valeurs non secrètes dans l’environnement administré de l’agent dédié avant le lancement. Vérifier leur portée pour tous les agents éligibles à agent any. Ne pas les accepter depuis une PR non fiable.

| Variable | Valeur à obtenir |
|---|---|
| SONAR_INSTALLATION | Nom exact du serveur déclaré dans Jenkins |
| SONAR_PROJECT_KEY | Clé du projet de TP sélectionné |
| SONAR_MAVEN_VERSION | Version précise du plugin Maven validée par le laboratoire |

Le scanner est appelé comme plugin Maven. Aucun exécutable SonarScanner CLI séparé n’est requis pour cette commande. Les valeurs restent à confirmer. La première analyse pourra nécessiter le téléchargement du plugin et des analyseurs.

## Exécution et contrôle

Après autorisation de publication, indexer la révision dans Jenkins et vérifier le SHA du checkout. Le stage Maven lance `mvn -B clean verify`, publie JUnit et lit le XML JaCoCo. Le stage suivant réutilise le même agent et le même workspace, contrôle Application.class et le rapport, puis lance dans withSonarQubeEnv la commande Windows suivante via bat.

```bat
mvn -B org.sonarsource.scanner.maven:sonar-maven-plugin:%SONAR_MAVEN_VERSION%:sonar -Dsonar.projectKey=%SONAR_PROJECT_KEY% -Dsonar.java.binaries=target/classes -Dsonar.coverage.jacoco.xmlReportPaths=target/site/jacoco/jacoco.xml
```

Contrôler dans les logs l’import du rapport JaCoCo et l’identifiant de tâche. Le stage Quality Gate attend avec `waitForQualityGate abortPipeline: true` pendant dix minutes maximum, délai technique retenu localement. Une configuration manquante, un échec du scanner, un refus ou une expiration interrompent la suite. Une erreur technique ne prouve pas un refus pour couverture. Le redémarrage à partir d’un stage est désactivé pour empêcher la reprise directe en livraison.

Après acceptation, un message simule la livraison, sans déploiement. Viennent ensuite l’archivage puis, uniquement sur main hors PR, l’approbation et le démarrage. Le message et l’archivage permettent de constater l’effet du verdict même sur une branche de démonstration. Les politiques de confiance et les droits de modification du pipeline restent à contrôler dans Jenkins.

## Expérience locale isolée

L’archive TP2-TP4-local.zip contient deux projets Maven complets, nonCouvert et couvert. Occupation.dureeDuJour additionne les durées réservées pour un matériel et une date, en limitant chaque créneau aux bornes de la journée. Le service garantit des créneaux disjoints par matériel. Seul le second état ajoute OccupationTest avec trois cas portant sur le cumul et le filtrage, les créneaux adjacents et la journée entière.

| État | Tests réussis | Instructions globales | Lignes globales | Branches globales |
|---|---:|---:|---:|---:|
| nonCouvert | 23/23 | 320/413 (77,48 %) | 63/88 (71,59 %) | 24/38 (63,16 %) |
| couvert | 26/26 | 393/413 (95,16 %) | 84/88 (95,45 %) | 36/38 (94,74 %) |
| final, sans démonstration | 23/23 | 320/340 (94,12 %) | 63/67 (94,03 %) | 24/26 (92,31 %) |

Les trois builds ont réussi. Sur Occupation seule, JaCoCo mesure respectivement 0/73 puis 73/73 instructions, 0/21 puis 21/21 lignes et 0/12 puis 12/12 branches. Cette mesure par classe ne détermine pas le périmètre du nouveau code calculé par SonarQube.

Pour reproduire, extraire l’archive dans un dossier de travail et lancer depuis sa racine dans PowerShell avec Maven dans le PATH.

```powershell
foreach ($etat in 'nonCouvert','couvert') {
    Push-Location $etat
    try {
        mvn -B clean verify
        if ($LASTEXITCODE) { throw $etat }
    } finally { Pop-Location }
}
```

## Démonstration future et captures

1. Après autorisation, analyser une référence propre contenant le pipeline et les 23 tests actuels. Choisir une branche de démonstration compatible avec l’édition du laboratoire, conserver la même référence de nouveau code et le même projet pour les deux essais. Ne pas analyser directement les ZIP sans historique Git.
2. Reporter uniquement src/main/java/ma/uca/code212/Occupation.java depuis nonCouvert. Vérifier les 23 succès, le nombre de lignes nouvelles retenu par SonarQube et l’application effective de la règle. Si le profil ignore ce volume, étendre la fonctionnalité utile avant de conclure. Capturer le refus, le seuil, la valeur et les étapes ignorées. Un succès ou un refus pour une autre condition ne valide pas ce cas.
3. Sur la même branche, ajouter uniquement src/test/java/ma/uca/code212/OccupationTest.java depuis couvert. Vérifier les 26 succès, l’import XML, le verdict favorable, le message de livraison et l’archivage. Vérifier que la promotion réelle reste réservée à main.
4. Pour chaque build, conserver le SHA, le nom du job, le numéro, Stage View, les tests JUnit, Coverage, le tableau SonarQube du nouveau code, le webhook et la console sans secret. Les deux verdicts et le blocage effectif restent à obtenir.

Documentation : [étapes Jenkins SonarQube](https://www.jenkins.io/doc/pipeline/steps/sonar/), [scanner Maven](https://docs.sonarsource.com/sonarqube-server/analyzing-source-code/scanners/sonarscanner-for-maven), [Coverage](https://www.jenkins.io/doc/pipeline/steps/coverage/).
