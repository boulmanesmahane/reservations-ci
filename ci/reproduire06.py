"""Recalcul hors ligne depuis les exports du chantier 06 (bibliothèque standard)."""
import argparse
import csv
import hashlib
import json
import statistics
from pathlib import Path
from tempfile import TemporaryDirectory

from figures06 import render
from metrics06 import compute, load, utc

BASE = Path(__file__).resolve().parents[1]
DATA = BASE / "preuves/chantier06"
REFERENCE = BASE / "data/chantier06/reference-pedagogique.csv"
COLUMNS = ["moyenne", "mediane", "minimum", "maximum", "ecart_type_echantillon"]
GROUPS = [(4, 5, 6, 9, 10), (12, 13, 14, 15, 16)]


def check(condition, message):
    if not condition:
        raise ValueError(message)


def delivery():
    source = json.loads((DATA / "livraison.json").read_bytes())
    window, build, ready = (source[k] for k in ("periode", "build", "recette"))
    rows = load(DATA / "evenements.csv")
    report = compute(rows, "reel", window["debut"], ready["fin"])
    rev, = report["revisions"]
    check(window["sha"] == build["sha"] == ready["sha"] == rev["sha"], "Révision")
    check(build["resultat"] == "SUCCESS" and build["jar_sha256"] == ready["jar"]
          and build["image_locale"] == ready["image"], "Artefact")
    for row in rows:
        if row["event_type"] != "COMMIT":
            check(row["job"] == build["job"] == ready["job"]
                  and int(row["build"]) == build["build"] == ready["build"], "Build")
    times = {row["event_type"]: utc(row["timestamp"]) for row in rows}
    check(times["BUILD_SUCCEEDED"] == utc(build["fin"]) and rev["commit"] == window["commit"]
          and rev["ready"] == ready["ready_utc"], "Chronologie")
    probes = ready["controles"]
    check({q["path"] for q in probes} == {"/health", "/materiels"}
          and all(q["http"] == 200 for q in probes)
          and max(utc(q["utc"]) for q in probes) == utc(rev["ready"]), "Recette")
    check(utc(rev["commit"]) <= utc(build["debut"]) <= utc(build["fin"])
          <= utc(ready["lancement"]) <= min(utc(q["utc"]) for q in probes), "Ordre")
    report["secondes"] = (utc(rev["ready"]) - utc(rev["commit"])).total_seconds()
    return report


def stats(values):
    return [statistics.mean(values), statistics.median(values), min(values),
            max(values), statistics.stdev(values)]


def compare():
    builds = json.loads((DATA / "builds.json").read_bytes())
    check([b["build"] for b in builds if b["inclus_statistiques"]] == list(sum(GROUPS, ())),
          "Périmètre des mesures")
    series = [[], []]
    end = None
    for b in builds:
        group = int(b["build"] >= 11)
        check(b["sha"] == ("c531285275ebcfc4826b1e0ea980f3f055e75753" if group else
                           "e801c7fa1405cdaf0528e8440fa7a4a33dfc610c"), "Commit")
        check(b["resultat"] == "SUCCESS" and b["tests"] == {"unitaires": 58, "integration": 11},
              "Tests")
        check(end is None or end <= utc(b["debut"]), "Chevauchement")
        end = utc(b["fin"])
        check(round((end - utc(b["debut"])).total_seconds() * 1000) == b["duree_ms"], "Durée")
        stages = b["etapes_ms"]
        check(stages["Publication GHCR et preuves OCI"] is None
              and stages["Démarrage et vérification"] is None, "Publication ou déploiement")
        if not b["inclus_statistiques"]:
            continue
        check(b["caches"]["telechargements_maven"] == 0 and b["caches"]["couches_cached"] == 1,
              "Cache différent du protocole observé")
        prep = b["preparation_ms"]
        check(len(prep) == (1 if group else 4) and min(prep.values()) > 0, "Sessions")
        series[group].append((b["duree_ms"] / 1000, b["maven_s"],
                              stages["Construction OCI"] / 1000, sum(prep.values()) / 1000))
    results = []
    for i, name in enumerate(["Jenkins", "Maven", "Construction OCI", "Préparation OCI"]):
        u, v = [stats([row[i] for row in sample]) for sample in series]
        results.append(dict(mesure=name, avant=u, apres=v,
                            ecart_s=[x-y for x, y in zip(u, v)],
                            reduction_pct=[100*(x-y)/x for x, y in zip(u, v)]))
    return results


def generate(folder):
    demo = compute(load(REFERENCE), "pedagogique", "2026-01-15T00:00:00Z", "2026-01-16T00:00:00Z")
    check({r["revision"]: r["minutes"] for r in demo["revisions"]} ==
          {"V1": None, "V2": 13, "V3": None}, "Exemple pédagogique")
    report, results = delivery(), compare()
    with (folder / "comparaison.csv").open("w", encoding="utf8", newline="") as f:
        writer = csv.writer(f, lineterminator="\n")
        writer.writerow(["indicateur", "statistique", "avant_s", "apres_s",
                         "avant_moins_apres_s", "reduction_pct"])
        for result in results:
            for i, key in enumerate(COLUMNS):
                writer.writerow([result["mesure"], key, *[result[z][i] for z in
                                 ("avant", "apres", "ecart_s", "reduction_pct")]])
    (folder / "metriques.json").write_text(json.dumps(report, indent=2) + "\n",
                                            encoding="utf8", newline="\n")
    duration = (utc(report["end"]) - utc(report["start"])).total_seconds()
    render(folder, results, report, duration, report["revisions"][0],
           lambda x, n=3: f"{x:.{n}f}".replace(".", ","))


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--sortie", type=Path, help="Générer dans un nouveau répertoire")
    target = parser.parse_args().sortie
    if target:
        target.mkdir(parents=True, exist_ok=False)
        generate(target)
    else:
        with TemporaryDirectory() as temp:
            generate(Path(temp))
            for p in Path(temp).iterdir():
                check(p.read_bytes() == (DATA / p.name).read_bytes(), p.name)
        for line in (DATA / "SHA256SUMS.txt").read_text().splitlines():
            h, path = line.split("  ", 1)
            check(hashlib.sha256((BASE / path).read_bytes()).hexdigest() == h, path)
        print("Calculs, graphiques et empreintes conformes.")
