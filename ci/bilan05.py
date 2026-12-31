"""Recalcul hors ligne à partir des CSV du chantier 05."""
import csv
import json
import statistics
import sys
from pathlib import Path

from chantier05 import LIMIT, ROOT, decide, stats

ARCHIVE = Path(__file__).resolve().parents[1] / "preuves/chantier05"


def read(folder, name):
    return json.loads((folder / (name + ".json")).read_text(encoding="utf-8"))


def load(folder):
    with (folder / "mesures.csv").open(encoding="utf-8", newline="") as stream:
        rows = list(csv.DictReader(stream))
    for r in rows:
        for key in ("ms", "retard_ms"):
            r[key] = float(r[key])
        for key in ("status", "index"):
            r[key] = int(r[key])
        if r["status"] != 200 and not r["erreur"]:
            raise ValueError("Statut HTTP incohérent")
    return rows


def compute(folder, candidate):
    rows = load(folder)
    report = read(folder, "decision")
    result = {}
    for role in ("stable", candidate):
        own = [r for r in rows if r["role"] == role]
        sample = [r for r in own if r["phase"] == "mesure"]
        warm = [r for r in own if r["phase"] == "prechauffage"]
        checks = [r for r in own if r["phase"] == "controle"]
        if (len(warm) != 20 or len(checks) != 1 or checks[0]["path"] != "/health"
                or any(r["path"] != "/materiels" for r in sample + warm)
                or [r["index"] for r in sample] != list(range(120))):
            raise ValueError("Protocole incomplet")
        values = [r["ms"] for r in sample if not r["erreur"]]
        s = stats(sample)
        if any(r["erreur"] for r in warm + checks):
            s["conforme"] = False
        if s != report["resultats"][role]:
            raise ValueError(f"Statistiques incohérentes pour {role}")
        result[role] = dict(s, requetes=len(sample),
                            timeouts=sum("timeout" in r["erreur"].lower() for r in sample),
                            moyenne_ms=statistics.mean(values) if values else None,
                            p50_ms=statistics.median(values) if values else None,
                            max_ms=max(values, default=None))
    if decide(candidate, result, True) != report["decision"]:
        raise ValueError("Décision incompatible avec les mesures à identité constante")
    return dict(run=folder.name, decision=report["decision"], resultats=result)


def main():
    paths = [Path(p) for p in sys.argv[1:]] or sorted(ARCHIVE.glob("20*"))
    if len(paths) != 2:
        sys.exit("bilan05.py [dossier_A dossier_B]")
    if read(paths[0], "versions")["stable"] != read(paths[1], "versions")["stable"]:
        sys.exit("Stable différente entre les campagnes")
    output = {}
    print(f"p95 en ms | seuil {LIMIT} ms | une barre représente environ 20 ms")
    for tag, path, role in zip("AB", paths, ("saine", "degradee")):
        output[tag] = run = compute(path, role)
        for key, s in run["resultats"].items():
            p = s["p95_ms"]
            verdict = run["decision"] if key == role else "reference"
            bar = "#" * round(p / 20) if p is not None else ""
            value = f"{p:.2f}" if p is not None else "n/d"
            print(f"{tag} {key:9} {s['valides']}/{s['requetes']} erreurs={s['erreurs']} "
                  f"{value:>7} {verdict:10} {bar}")
    ROOT.mkdir(parents=True, exist_ok=True)
    dest = ROOT / f"comparaison-{paths[1].name}.json"
    dest.write_text(json.dumps(output, indent=2), encoding="utf-8")
    print(dest)


if __name__ == "__main__":
    main()
