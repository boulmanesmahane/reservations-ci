"""Validation de la référence fictive et génération des figures 83 et 84."""
import argparse
import hashlib
import io
import json
import shutil
import subprocess
import sys
import unittest
from datetime import timedelta
from html import escape
from pathlib import Path

import metrics06 as metrics

BASE = Path(__file__).resolve().parents[1]
CSV = BASE / "data/chantier06/reference-pedagogique.csv"
OUT = Path.home() / "Documents/Code212-preuves/Projet02/Chantier06"
STYLE = """
*{box-sizing:border-box}body{margin:0;background:#eff4f8;color:#142e45;
font:clamp(14px,1.45vw,18px)/1.35 "Segoe UI",sans-serif}
main{width:95%;max-width:1080px;margin:2vh auto;background:white;border-top:6px solid #087870;
padding:2vh 3%;box-shadow:0 5px 24px #1734500a}
header,b{color:#087870;font-weight:650}header{letter-spacing:.06em;font-size:.86em}
h1{font-size:1.65em;margin:1.5vh 0}aside{background:#fff3dc;color:#814511;
padding:1.1vh 14px;border-left:4px solid #c97b12}
table{width:100%;border-collapse:collapse;margin:2vh 0}
td,th{text-align:left;padding:1vh 10px;border-bottom:1px solid #dde6ea}
th{background:#143653;color:white;font-size:.9em}td{font-variant-numeric:tabular-nums}
tr:nth-child(odd){background:#f5f8fa}.ok{color:#06685f;font-weight:650}
section{background:#e8f6f3;padding:2vh 18px;margin:2vh 0;color:#065f58}
strong{font-size:1.45em}footer{font-size:.83em;color:#40566c;margin-top:2vh}
"""


def page(number, title, content, footer):
    html = f"""<!doctype html><html lang="fr"><meta charset="utf-8">
    <title>Code212 · Figure {number}</title><style>{STYLE}</style>
    <main><header>CODE212 &nbsp; / &nbsp; CHANTIER 06 &nbsp; / &nbsp; FIGURE {number}</header>
    <h1>{title}</h1><aside>Données pédagogiques fictives · CSV officiel du professeur non disponible</aside>
    {content}<footer>Source · {CSV.name} &nbsp; | &nbsp; {footer}</footer></main></html>"""
    (OUT / f"figure{number}.html").write_text(html, encoding="utf-8")


def table(headers, rows):
    head = "".join(f"<th>{escape(x)}</th>" for x in headers)
    body = "".join("<tr>" + "".join(f"<td>{escape(str(x))}</td>" for x in row) + "</tr>"
                   for row in rows)
    return f"<table><thead><tr>{head}</tr></thead><tbody>{body}</tbody></table>"


def validate():
    rows = metrics.load(CSV)
    if {r["mode"] for r in rows} != {"pedagogique"}:
        raise ValueError("Source pédagogique uniquement")
    day = min(metrics.utc(r["timestamp"]) for r in rows).replace(hour=0, minute=0, second=0)
    report = metrics.compute(rows, "pedagogique", day.isoformat(), (day+timedelta(days=1)).isoformat())
    OUT.mkdir(parents=True, exist_ok=True)
    counts = {}
    for number in ("05", "06"):
        script = f"test_chantier{number}.py"
        stream = io.StringIO()
        suite = unittest.defaultTestLoader.discover(str(BASE / "ci"), pattern=script)
        result = unittest.TextTestRunner(stream=stream, verbosity=2).run(suite)
        log = stream.getvalue()
        (OUT / f"tests{number}.txt").write_text(log, encoding="utf-8")
        print(log)
        if not result.wasSuccessful() or not result.testsRun or result.skipped:
            sys.exit(1)
        counts[number] = result.testsRun
    shutil.copyfile(CSV, OUT / CSV.name)
    report.update(tests=counts, csv_sha256=hashlib.sha256(CSV.read_bytes()).hexdigest(),
                  base_git=subprocess.check_output(["git", "rev-parse", "HEAD"], cwd=BASE, text=True).strip())
    (OUT / "reference.json").write_text(json.dumps(report, ensure_ascii=False, indent=2), encoding="utf-8")
    records = [(r["revision"], r["commit_sha"][:8], r["event_type"],
                r["job"]+" #"+r["build"] if r["build"] else "—",
                metrics.utc(r["timestamp"]).strftime("%H:%M:%S")) for r in rows]
    date = day.strftime("%d/%m/%Y")
    page(83, "Événements de référence par révision",
         table(["Révision", "SHA fictif", "Événement", "Build fictif", "Heure UTC"], records)
         + f"<b>{len(rows)} événements · {len(report['revisions'])} révisions · {date} UTC</b>",
         "Horodatages convertis en UTC · Identifiants fictifs")
    delivered, = [r for r in report["revisions"] if r["minutes"] is not None]
    start, ready = [metrics.utc(delivered[k]) for k in ("commit", "ready")]
    rev = escape(delivered["revision"])
    formula = (f"<section>{rev} · Disponibilité en recette − commit ({date}, UTC)<br>"
               f"<strong>{ready:%H:%M:%S} − {start:%H:%M:%S} = "
               f"{(ready-start).total_seconds():g} s &nbsp; · &nbsp; "
               f"{(ready-start).total_seconds():g} ÷ 60 = {delivered['minutes']:g} min</strong></section>")
    summary = [(r["revision"], "Exclue" if r["exclusion"] else "Retenue",
                r["exclusion"] or "Disponibilité en recette confirmée dans le jeu fictif")
               for r in report["revisions"]]
    page(84, "Délai entre le commit et la recette",
         formula + table(["Révision", "Décision", "Justification"], summary)
         + f"<b>Tests réussis · Chantier 06 : {counts['06']}/{counts['06']} &nbsp; "
           f"Chantier 05 : {counts['05']}/{counts['05']}</b>",
         "reference.json · tests06.txt · tests05.txt")
    captions = f"""# Chantier 06 — Suivi des captures

Base Git {report['base_git']} avec modifications locales. Aucun build Jenkins.
Source fictive {CSV.name}. CSV officiel du professeur non disponible.

- [ ] Figure_83_Reference_pedagogique.png — Figure 83 — Les {len(rows)} événements fictifs présentent les temps UTC et les issues des trois révisions.
- [ ] Figure_84_Validation_Lead_Time.png — Figure 84 — Le délai de {delivered['revision']} atteint {delivered['minutes']:g} minutes. V1 et V3 sont exclues faute de livraison réussie.

Reproduction depuis la racine du dépôt avec python -B ci/chantier06.py validate-reference.
Ouvrir figure83.html puis figure84.html.
"""
    tracker = OUT / "figures.md"
    if not tracker.exists():
        tracker.write_text(captions, encoding="utf-8")
    print(OUT)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("action", choices=["validate-reference"])
    parser.parse_args()
    validate()
