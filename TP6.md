# TP6 — Promouvoir le JAR d’un build validé

## Référence et périmètre

Page 4 du PDF officiel Enonces_TP_Jenkins_stylise (1).pdf. Utiliser un job Multibranch, Pipeline Input Step, un agent Linux avec curl, le port du binôme et, uniquement pour une cible authentifiée, Credentials Binding. La cible locale suffit. Le Jenkinsfile principal gère les deux systèmes avec isUnix(). Il n’existe aucun job TP6 de livraison indépendant qui puisse omettre le Quality Gate.

Le commit 94a68ca de Smahane apportait déjà l’archivage avec fingerprint, stash et unstash, la demande d’approbation limitée à cinq minutes sur main, un autre workspace, java -jar sans recompilation, dix tentatives HTTP et un arrêt forcé dans finally. Le script Windows affichait les deux empreintes sans les comparer. Le port 9090 et le workspace étaient fixes. Une réponse d’un autre processus pouvait être prise pour celle du nouveau serveur.

## Chaîne de contrôle

1. Le checkout consigne la branche, la PR, la cible et le SHA Git. Le build journalise aussi JOB_NAME et BUILD_NUMBER. Le SHA Git désigne la révision des sources. Le SHA-256 du JAR porte sur les octets effectivement construits. Deux builds du même commit peuvent produire des fichiers différents.
2. Maven exécute une seule fois clean verify. Les tests précèdent le packaging. Après succès, le pipeline calcule l’empreinte et conserve TP6_SHA256 dans les données d’environnement du build, indépendamment du fichier transféré. La publication JUnit reste dans post/always et Coverage lit le XML JaCoCo.
3. Le scanner et le Quality Gate du TP4 restent obligatoires. Le stage de démonstration affiche seulement un message. En cas d’échec ou d’expiration, la livraison s’interrompt. Une instabilité empêche aussi les stages suivants. Le redémarrage depuis un stage est désactivé.
4. Après la barrière, une nouvelle lecture contrôle que le JAR est resté identique. archiveArtifacts conserve target/reservations-1.0.0.jar et target/provenance.txt avec fingerprint. Le manifeste réunit job, numéro, SHA Git et SHA-256. Le fingerprint Jenkins sert à la traçabilité. La comparaison SHA-256 assure le contrôle d’intégrité indépendant. Le stash jar contient uniquement le JAR de cette exécution.
5. La condition main exacte et hors changeRequest est évaluée avant input. La demande précise le build et ses empreintes. Une personne autorisée approuve dans les cinq minutes. Annuler ou laisser expirer doit interrompre le pipeline sans démarrage. Vérifier les droits d’approbation sur l’instance. La promotion reprend les mêmes conditions de branche.
6. Le workspace de promotion est dérivé du workspace Jenkins et du numéro de build. Un JAR préexistant provoque un échec. unstash récupère le fichier du build courant. Aucune recherche du dernier build réussi ni reconstruction Maven. Le SHA-256 reçu est comparé à la référence initiale. Une différence interrompt immédiatement le stage. Le script de démarrage refait le contrôle avant java -jar.
7. Le processus doit annoncer son écoute sur la boucle locale avant le GET /health. Le contrôle exige HTTP 200 et le texte ok. Le port attribué doit être disponible. Un autre service à cette adresse ne doit pas valider le test. Les journaux indiquent le PID, le résultat HTTP et l’arrêt.

## Configuration et différences de plateforme

Conserver le job Multibranch et les réglages [TP4](TP4.md). Définir TP6_PORT dans l’environnement administré avec le port attribué, de 1 à 65535. Pour la preuve officielle, diriger le job vers un agent Linux dédié ou restreindre agent any au label réel de cet agent. Le compte doit pouvoir exécuter Git, Java, Maven, sha256sum, grep et curl. Ne pas définir TP6_SHA256 ni TP6_COMMIT dans la configuration externe. Isoler les jobs non fiables et protéger les droits de modification du pipeline et de Replay.

| Linux officiel | Adaptation Windows |
|---|---|
| sh, sha256sum et curl local sans proxy | bat, Get-FileHash et Invoke-WebRequest |
| 10 tentatives, requête limitée à 2 s | 15 tentatives, requête limitée à 2 s |
| trap, TERM, délai puis KILL si nécessaire et wait | JAVA_HOME/bin/java.exe, arrêt forcé ciblé dans finally, attente et vérification du port |

Sous Windows, le premier essai avec le lanceur java du PATH a laissé une JVM enfant active. Elle a été arrêtée. Le script corrigé cible directement le binaire du JDK. Il vérifie l’arrêt du processus et la fermeture du port. L’arrêt forcé Windows ne garantit pas l’exécution des hooks de fermeture Java. Une interruption brutale de l’agent doit faire l’objet d’un contrôle opérationnel des processus.

Une cible distante éventuelle nécessitera un identifiant de TP dans Jenkins Credentials, limité au stage via withCredentials, sans affichage ni secret dans Git. Aucune cible distante utilisée ici.

## Démonstrations Windows reproductibles

Depuis la racine, avec JAVA_HOME configuré, exécuter dans PowerShell.

```powershell
$m = 'C:\Program Files\JetBrains\IntelliJ IDEA Community Edition 2024.3.2.2\plugins\maven\lib\maven3\bin\mvn.cmd'
& $m -B clean verify
if ($LASTEXITCODE) { throw 'Build invalide' }
& .\ci\demo-tp6.ps1
```

Le script crée deux répertoires temporaires uniques. Il lance le même contrôle PowerShell que Jenkins, avec le port 0 pour demander un port libre au système uniquement en local. La seconde copie reçoit des octets supplémentaires. Le script exige le refus précis, sans trace START ni journal serveur, et contrôle à nouveau l’original.

Dernier essai sur fix/finalisation-partie1, base c275200 avec modifications locales. Aucun numéro de job Jenkins. Les six TP ne sont pas encore publiés.

| Preuve locale | Observation |
|---|---|
| Maven | 23/23, BUILD SUCCESS en 11,912 s, JDK 21.0.8, cible 17 |
| Original et copie validée | `B51C0C865503C355B5B1DD0C01657B67133A0033D299A4A3347BBC8714649350` |
| Copie altérée | `BAEC4EA3EC85080FA3A100B2FCB0A8AED18186BC6F746C7DE8113F6331551865` |
| Positif | PID 17448, GET http://127.0.0.1:54808/health, HTTP 200 ok, processus arrêté et port fermé |
| Négatif | TP6_INTEGRITE_REFUSEE avant START. Original intact |

Sur le build précédent, un essai avec port occupé a échoué avant la validation HTTP. La syntaxe shell et le refus de la copie altérée ont également été contrôlés sous Git Bash. Ces contrôles ne constituent pas une exécution sur agent Linux. Les journaux complémentaires du premier build portent son propre SHA-256.

## Validation Jenkins à recueillir

Pour chaque capture, relever job, numéro et SHA Git. Sur main approuvée, montrer tests et Quality Gate verts, JAR et provenance archivés, fingerprint, demande d’approbation, nouveau workspace, empreintes identiques, HTTP 200 ok et arrêt. Télécharger le JAR archivé et comparer son SHA-256 à la provenance. Sur PR verte, montrer les étapes d’approbation et de démarrage ignorées. Sur un autre build main, refuser ou laisser expirer les cinq minutes et montrer l’absence de lancement. Conserver aussi l’arrêt avant archivage si les tests ou le Quality Gate échouent. Aucune de ces captures Jenkins n’a encore été obtenue ici.
