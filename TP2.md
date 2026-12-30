# TP2 — Effet des tests de filtrage par matériel

Référence : énoncé officiel du kit Jenkins, page 2. Les mesures sont locales, sous Maven 3.9.9, JDK 21 et compilation Java 17. Le dossier intermédiaire est une reconstruction sans commit. Aucun numéro de build Jenkins ne lui est attribué.

## Résultats des trois builds

| Sources | Tests réussis | Instructions | Lignes | Branches |
|---|---:|---:|---:|---:|
| A · dd4033a | 8/8 | 155/322 (48,14 %) | 25/62 (40,32 %) | 16/26 (61,54 %) |
| B · A avec le service de 3f2b710 | 8/8 | 155/335 (46,27 %) | 25/65 (38,46 %) | 16/26 (61,54 %) |
| C · 3f2b710 | 10/10 | 168/335 (50,15 %) | 28/65 (43,08 %) | 16/26 (61,54 %) |

Les trois commandes ont produit BUILD SUCCESS, sans échec, erreur ou test ignoré. La comparaison B/C garde le même code de production. En B, les huit tests existants ne visitent aucune des trois lignes ajoutées. En C, un test vérifie que le résultat pour CAM-01 exclut VR-01 et un autre attend une liste vide. La couverture globale gagne 4,62 points de lignes et 3,88 points d’instructions, calculés sur les fractions avant arrondi.

| Compteur JaCoCo | A | B | C |
|---|---|---|---|
| listerParMateriel, instructions | absente | 0/8 | 8/8 |
| listerParMateriel, lignes | absente | 0/3 | 3/3 |
| Prédicat lambda, instructions | absent | 0/5 | 5/5 |
| Prédicat lambda, lignes | absent | 0/1 | 1/1 |
| Branches de la méthode et du prédicat | sans objet | aucune mesurable | aucune mesurable |

La lambda partage une ligne avec le filtre. Elle explique les cinq instructions supplémentaires, sans ajouter une quatrième ligne. Le prédicat retourne directement le résultat de equals. JaCoCo n’enregistre pas de branche conditionnelle dans ces deux méthodes. Le total des branches reste donc constant.

## Reproduction depuis la racine dans PowerShell

```powershell
$ErrorActionPreference = 'Stop'
$t = Join-Path $env:TEMP ("tp2-" + [guid]::NewGuid())
New-Item -ItemType Directory $t | Out-Null
$m = 'C:\Program Files\JetBrains\IntelliJ IDEA Community Edition 2024.3.2.2\plugins\maven\lib\maven3\bin\mvn.cmd'
foreach ($rev in 'dd4033a','3f2b710') {
    git archive --format=zip -o "$t\$rev.zip" $rev src pom.xml
    if ($LASTEXITCODE) { throw $rev }
    Expand-Archive "$t\$rev.zip" "$t\$rev"
}
Expand-Archive "$t\dd4033a.zip" "$t\sansTestsFiltre"
$f = 'src/main/java/ma/uca/code212/ServiceReservations.java'
Copy-Item "$t\3f2b710\$f" "$t\sansTestsFiltre\$f"
foreach ($n in 'dd4033a','sansTestsFiltre','3f2b710') {
    Push-Location "$t\$n"
    try {
        & $m -B clean verify | Tee-Object build.log
        if ($LASTEXITCODE) { throw $n }
    } finally { Pop-Location }
}
```

Dans chaque dossier, lire les XML de target/surefire-reports et les compteurs directs de report dans target/site/jacoco/jacoco.xml. Ouvrir target/site/jacoco/index.html puis ServiceReservations pour les détails. L’archive TP2-TP4-local.zip contient les états et les rapports.

## Preuves Jenkins à compléter

Le stage Maven publie JUnit dans post/always et Coverage avec le parseur JACOCO après verify. Retrouver le détail du test échoué dans Jenkins ou le reproduire sur un job isolé autorisé. Capturer le retour au vert, la référence Coverage et la comparaison. Pour l’essai supplémentaire de seuil, choisir sur une copie un seuil supérieur à la mesure observée, constater le blocage, puis corriger et justifier la valeur retenue. Aucun seuil permanent n’a été imposé. Joindre à chaque capture le SHA, le nom du job et le numéro du build.
