# Réservation de matériel · Code 212

Service Java 17 pour un catalogue de matériel et la réservation de créneaux. Le domaine gère les réservations, les conflits horaires et les annulations en mémoire. Le serveur HTTP de démonstration expose trois routes GET et écoute uniquement sur la machine locale. Les opérations métier de création et d’annulation sont couvertes par les tests et restent dans le service Java.

## Démarrage local

Avec un JDK 17+, Maven 3.9+ et accès à Maven Central ou au miroir de l’établissement pour le premier build :

```powershell
mvn -B clean verify
java -jar target/reservations-1.0.0.jar 8080
```

Depuis un second terminal :

```powershell
curl.exe -fsS http://127.0.0.1:8080/health
curl.exe -fsS http://127.0.0.1:8080/materiels
curl.exe -fsS http://127.0.0.1:8080/reservations
```

La première commande renvoie `ok`. Le catalogue contient trois matériels et une réservation de démonstration apparaît dans la liste. Arrêtez le serveur avec Ctrl+C.

## Jenkins

Le Jenkinsfile utilise `sh` sur Linux et `bat` avec PowerShell sur Windows. Prévoir Git, un JDK 17+ et Maven 3.9+ dans le PATH. Sous Windows, JAVA_HOME doit désigner le JDK. Pour le TP6 officiel, réserver un agent Linux avec curl et sha256sum et définir TP6_PORT avec le port attribué au binôme.

Utilisez un projet Multibranch Pipeline avec le script `Jenkinsfile` à la racine pour que la condition de branche `main` pilote l’approbation et la promotion. Prévoyez Pipeline (Declarative), Git, JUnit, Coverage et Pipeline: Input Step, ainsi que GitHub Branch Source pour la découverte des branches GitHub.

Après un build Maven réussi, Coverage lit `target/site/jacoco/jacoco.xml` via `recordCoverage`, sans seuil obligatoire. Jenkins publie les résultats JUnit même en cas d’échec des tests. Le rapport HTML local se trouve dans `target/site/jacoco/index.html`.

Les tests HTTP démarrent le serveur sur un port libre de la boucle locale et l’arrêtent après chaque test. Ils ne nécessitent aucun service externe.

Le [guide du TP3](TP3.md) décrit la découverte des PR, les contrôles avant fusion et la reproduction locale de la régression historique.

La [comparaison du TP2](TP2.md) isole l’effet des tests de filtrage. Le [guide du TP4](TP4.md) détaille la configuration SonarQube obligatoire dans Jenkins. Le build Maven local reste autonome. Dans Jenkins, une configuration absente ou un Quality Gate sans verdict favorable bloque la livraison et l’archivage.

Le [TP5](TP5.md) compare les deux JDK dans des jobs de mesure. Le [TP6](TP6.md) décrit la promotion du JAR du build courant et les essais locaux. Le [bilan de la partie 1](BILAN-PARTIE1.md) recense les validations Jenkins restantes.
