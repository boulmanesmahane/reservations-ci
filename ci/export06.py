"""Instantané historique du chantier 06. Lecture seule des sources, hors données pédagogiques."""
import csv
import hashlib
import json
import os
import re
import subprocess
import xml.etree.ElementTree as ET
from collections import Counter
from datetime import datetime, timezone
from pathlib import Path
from zipfile import ZipFile

from chantier06 import BASE, OUT, STYLE, table

BRANCH = "feature/naima-chantier05-06"
BASE_SHA = "e801c7fa1405cdaf0528e8440fa7a4a33dfc610c"
JOB = "reservations-multibranch"
REPORT = Path.home() / "Downloads/Compte_rendu_DevOps_Captures.docx"


def git(*args):
    return subprocess.check_output(["git", *args], cwd=BASE, encoding="utf8").strip()


def commits():
    if git("branch", "--show-current") != BRANCH or git("rev-parse", "HEAD") != BASE_SHA:
        raise ValueError("Branche ou commit de référence inattendu")
    rows = []
    for line in git("log", "--format=%H %cI", BASE_SHA).splitlines():
        sha, date = line.split()
        rows.append(dict(commit_sha=sha, commit_time=date,
                         commit_utc=datetime.fromisoformat(date.replace("Z", "+00:00")).astimezone(timezone.utc).isoformat(),
                         branche_observee=BRANCH))
    return rows


def iso(ms):
    return datetime.fromtimestamp(ms / 1000, timezone.utc).isoformat(timespec="milliseconds")


def builds():
    home = Path(os.environ.get("JENKINS_HOME", "C:/ProgramData/Jenkins/.jenkins"))
    rows = []
    for path in sorted((home / "jobs" / JOB / "branches").glob("*/builds/*/build.xml")):
        branch = ET.parse(path.parents[2] / "config.xml").findtext(".//head/name")
        if not branch or branch == "feature/code212-projet02":
            continue
        xml = ET.parse(path)
        sha = xml.findtext(".//sha1")
        checkout = set(re.findall(rb"Checking out Revision ([0-9a-f]{40})", path.with_name("log").read_bytes()))
        if not sha or checkout != {sha.encode()}:
            raise ValueError("Checkout ambigu " + branch)
        start, duration = int(xml.findtext("startTime")), int(xml.findtext("duration"))
        rows.append(dict(job=JOB, branche=branch, build=int(path.parent.name),
                         commit_sha=sha, debut_utc=iso(start), fin_calculee_utc=iso(start+duration),
                         duree_ms=duration, resultat=xml.findtext("result"),
                         cache_maven="inconnu", cache_docker="inconnu", source="build.xml + log checkout"))
    if not rows:
        raise ValueError("Historique Jenkins indisponible")
    return rows


def deployments(history):
    # Transcription des légendes historiques, jamais des dates de commit en guise de READY.
    manifest = "k8s/recette/deployment.yaml"
    revisions = git("log", "--format=%H", BASE_SHA, "--", manifest).splitlines()[::-1]
    evidence = [
        ("83f8588", "Initial", [52, 53, 54, 58], "Healthy", "digest A"),
        ("f409421", "Promotion", [63, 64, 65, 66], "Healthy", "digest B"),
        ("3688f69", "Rollback", [68, 69], "Healthy", "digest A")]
    if [s[:7] for s in revisions] != [r[0] for r in evidence]:
        raise ValueError("Historique GitOps à revoir")
    with ZipFile(REPORT) as z:
        text = re.sub("<[^>]*>", "", z.read("word/document.xml").decode())
    rows = []
    for sha, (prefix, action, figures, health, label) in zip(revisions, evidence):
        captions = " ".join(text.split(f"Figure {i} — Chantier 4", 1)[1].split("Figure ", 1)[0] for i in figures)
        if not all(x.lower() in captions.lower() for x in (health, "Synced", label)):
            raise ValueError("Légendes à revoir " + prefix)
        digest, = re.findall(r"@(sha256:[a-f0-9]{64})", git("show", sha+":"+manifest))
        if digest not in git("show", BASE_SHA+":k8s/README.md"):
            raise ValueError("Digest non documenté")
        rows.append(dict(action=action, gitops_sha=sha, commit_manifeste_utc=history[sha]["commit_utc"],
                         digest=digest, mode="reel_documente", environnement="recette",
                         etat_documente="Healthy / Synced", ready_utc=None, commit_applicatif=None,
                         build_jenkins=None, construction="manuelle", source=REPORT.name,
                         figures=f"{figures[0]}–{figures[-1]}"))
    return rows


def correlate(history, jobs, ops):
    pairs = []
    for j in jobs:
        commit = history.get(j["commit_sha"])
        pairs.append(dict(lien="Git-Jenkins", sha=j["commit_sha"], branche=j["branche"],
                          job=j["job"], build=j["build"], resultat=j["resultat"],
                          commit_utc=commit["commit_utc"] if commit else None,
                          digest=None, ready_utc=None,
                          limite="Recette non reliée" if commit else "SHA hors historique HEAD"))
    for op in ops:
        pairs.append(dict(lien="GitOps-recette", sha=op["gitops_sha"], branche=None,
                          job=None, build=None, resultat=op["etat_documente"],
                          commit_utc=op["commit_manifeste_utc"], digest=op["digest"],
                          ready_utc=op["ready_utc"], limite="SHA applicatif, build et heure READY non établis"))
    return pairs


def render(n, title, message, content, sources):
    return f"""<!doctype html><html lang="fr"><meta charset="utf-8">
    <title>Code212 · Figure {n}</title><style>{STYLE}
    td,th{{padding:.85vh 10px}}section{{padding:1.5vh 16px}}</style>
    <main><header>CODE212 &nbsp; / &nbsp; CHANTIER 06 &nbsp; / &nbsp; FIGURE {n}</header>
    <h1>{title}</h1><aside>{message}</aside>{content}
    <footer>{sources}<br>Branche observée · {BRANCH} &nbsp; | &nbsp; Base Git · {BASE_SHA[:7]}</footer></main></html>"""


def export():
    history = {r["commit_sha"]: r for r in commits()}
    jobs = builds()
    ops = deployments(history)
    links = correlate(history, jobs, ops)
    matched = [j for j in jobs if j["commit_sha"] in history]
    success = [j for j in matched if j["resultat"] == "SUCCESS"]
    status = Counter(j["resultat"] for j in jobs)
    tables = dict(git=list(history.values()), jenkins=jobs, recette=ops, correlation=links)
    OUT.mkdir(parents=True, exist_ok=True)
    hashes = {}
    for name, rows in tables.items():
        path = OUT / (name+".csv")
        with path.open("w", encoding="utf-8-sig", newline="") as stream:
            writer = csv.DictWriter(stream, fieldnames=list(rows[0]))
            writer.writeheader()
            writer.writerows(rows)
        hashes[path.name] = hashlib.sha256(path.read_bytes()).hexdigest()
    summary = dict(base=BASE_SHA, collecte_utc=datetime.now(timezone.utc).isoformat(),
                   effectifs={k:len(v) for k,v in tables.items()}, git_jenkins=len(matched),
                   succes_relies=len(success), statuts=status, empreintes=hashes,
                   source_rapport_sha256=hashlib.sha256(REPORT.read_bytes()).hexdigest())
    (OUT/"export06.json").write_text(json.dumps(summary, indent=2), encoding="utf8")
    content = table(["Source", "Lignes", "Périmètre"], [
        ["Git", len(history), "Commits accessibles depuis " + BASE_SHA[:7]],
        ["Jenkins", len(jobs), JOB + " · SHA vérifiés dans les journaux"],
        ["Recette", len(ops), "Historique Kubernetes et Argo CD · chantier 04"]])
    content += "<b>Jenkins · " + " · ".join(f"{n} {key}" for key,n in sorted(status.items())) + "</b>"
    content += table(["Opération", "SHA manifeste", "Digest OCI abrégé", "État documenté", "Figures"],
                     [[o["action"], o["gitops_sha"][:7], o["digest"][7:19]+"…",
                       o["etat_documente"], o["figures"]] for o in ops])
    content += "Les heures des commits GitOps sont distinctes des heures de disponibilité, inconnues."
    fig85 = render(85, "Export des événements historiques", "Sources réelles · Recette documentée par Latifa · Données fictives et simulations exclues",
                   content, "git.csv · jenkins.csv · recette.csv · export06.json")
    content = table(["Branche Jenkins", "Build", "SHA construit", "Résultat", "Dans HEAD"],
                    [[j["branche"], "#"+str(j["build"]), j["commit_sha"][:7], j["resultat"],
                      "Oui" if j in matched else "Non"] for j in jobs])
    content += f"<b>{len(matched)} correspondances sur {len(jobs)} par SHA complet · {len(success)} succès parmi les correspondances</b>"
    content += f"<section><strong>Aucune chaîne complète démontrée</strong><br>Les {len(ops)} opérations GitOps sont liées aux digests des manifestes. Les images ont été construites manuellement. Aucun build relié à leur livraison ni horodatage READY vérifié.</section>"
    fig86 = render(86, "Corrélation des commits, builds et livraisons",
                   "Historique multibranche · Un succès Jenkins seul ne prouve aucune livraison en recette.",
                   content, "correlation.csv · build.xml · journaux de checkout · rapport DevOps, figures 52 à 69")
    for n, page in [(85,fig85), (86,fig86)]:
        (OUT/f"figure{n}.html").write_text(page, encoding="utf8")
    print(json.dumps(summary, indent=2))


if __name__ == "__main__":
    export()
