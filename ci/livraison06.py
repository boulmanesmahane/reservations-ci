"""Recette Docker dédiée. Chaque action s'exécute séparément après autorisation."""
import argparse
import csv
import hashlib
import json
import os
import re
import socket
import subprocess
import time
import xml.etree.ElementTree as ET
from datetime import datetime, timezone
from http.client import HTTPConnection
from pathlib import Path

from chantier06 import BASE, OUT
from metrics06 import FIELDS, compute, load, utc

BRANCH = "feature/naima-chantier05-06"
JOB = "naima-chantier06"
HOME = Path(os.getenv("JENKINS_HOME", "C:/ProgramData/Jenkins/.jenkins"))
PORT = 8083


def require(ok, reason):
    if not ok:
        raise ValueError(reason)


def now():
    return datetime.now(timezone.utc).isoformat()


def save(path, data):
    with path.open("x", encoding="utf8") as stream:
        json.dump(data, stream, ensure_ascii=False, indent=2)


def run(*args):
    return subprocess.check_output(args, cwd=BASE, encoding="utf8").strip()


def stages(path):
    times, names, ends, skipped = {}, {}, {}, set()
    for tag in ET.parse(path).iter("Tag"):
        node = tag.find("node")
        key = node.findtext("id")
        timing = tag.findtext("actions/wf.a.TimingAction/startTime")
        if timing:
            times[key] = int(timing)
        if node.findtext("startId"):
            ends[node.findtext("startId")] = key
        label = tag.findtext("actions/wf.a.LabelAction/displayName")
        if label:
            names[key] = label
            if any((s.text or "").startswith("SKIPPED_") for s in tag.iter("string")):
                skipped.add(key)
    return [{"etape": name, "ignoree": key in skipped,
             "duree_ms": None if key in skipped else times[ends[key]] - times[key]}
            for key, name in names.items()]


def cached(log):
    return dict(maven="inconnu", telechargements_maven=len(re.findall(rb"Downloaded from ", log)),
                docker="réutilisation observée" if re.search(rb"#\d+ CACHED", log) else "inconnu",
                couches_cached=len(re.findall(rb"#\d+ CACHED", log)))


def inspect_build(folder, expected, number):
    require(folder.name == str(number) and number > 0, "Numéro incorrect")
    parent = folder.parents[1]
    require(ET.parse(parent / "config.xml").findtext(".//head/name") == BRANCH, "Branche incorrecte")
    xml = ET.parse(folder / "build.xml")
    log = (folder / "log").read_bytes()
    start = int(xml.findtext("startTime"))
    duration = int(xml.findtext("duration"))
    def stamp(ms):
        return datetime.fromtimestamp(ms/1000, timezone.utc).isoformat(timespec="milliseconds")
    data = dict(job=JOB+"/"+BRANCH, build=number, resultat=xml.findtext("result"),
                debut=stamp(start), fin=stamp(start+duration), duree_ms=duration,
                caches=cached(log), etapes=stages(folder / "workflow-completed/flowNodeStore.xml"))
    require(data["resultat"] == "SUCCESS" and duration > 0, "Build non réussi ou incomplet")
    checkout = set(re.findall(rb"Checking out Revision ([0-9a-f]{40})", log))
    require(checkout == {expected.encode()} and xml.findtext(".//sha1") == expected, "SHA du checkout")
    env = {}
    for entry in xml.findall(".//org.jenkinsci.plugins.workflow.cps.EnvActionImpl/env/entry"):
        pair = entry.findall("string")
        if len(pair) == 2 and pair[0].text in {"OCI_LOCAL_ID", "OCI_REVISION", "JAR_SHA256", "OCI_ENGINE_ID"}:
            env[pair[0].text] = pair[1].text
    require(env.get("OCI_REVISION") == expected, "Révision OCI non attestée")
    image = env.get("OCI_LOCAL_ID", "")
    require(re.fullmatch("sha256:[a-f0-9]{64}", image), "Identifiant image Jenkins absent")
    jar = folder / "archive/target/reservations-1.0.0.jar"
    fingerprint = hashlib.sha256(jar.read_bytes()).hexdigest()
    require(fingerprint == env.get("JAR_SHA256", "").lower(), "JAR archivé différent")
    require(env.get("OCI_ENGINE_ID") == run("docker", "info", "--format", "{{.ID}}"), "Moteur différent")
    label = run("docker", "image", "inspect", "--format",
                '{{index .Config.Labels "org.opencontainers.image.revision"}}', image)
    require(label == expected, "Image d'une autre révision")
    return dict(data, sha=expected, image_locale=image, jar_sha256=fingerprint, digest_publie=None)


def verify_window(window, build):
    require(build["resultat"] == "SUCCESS", "Build non réussi")
    require(build["sha"] == window["sha"], "SHA incohérent")
    require(utc(window["commit"]) <= utc(window["debut"]) <= utc(build["debut"])
            < utc(build["fin"]) <= utc(now()), "Chronologie incohérente")


def checks():
    result = []
    for path in ("/health", "/materiels"):
        conn = HTTPConnection("127.0.0.1", PORT, timeout=3)
        try:
            conn.request("GET", path)
            response = conn.getresponse()
            body = response.read().decode().strip()
            valid = body == "ok - version 2" if path == "/health" else "CAM-01" in body
            require(response.status == 200 and valid, "Réponse invalide " + path)
            result.append(dict(path=path, http=response.status, utc=now(),
                               contenu_sha256=hashlib.sha256(body.encode()).hexdigest()))
        finally:
            conn.close()
    return result


def events(window, build, delivery):
    verify_window(window, build)
    probes = delivery["controles"]
    require([(p["path"], p["http"]) for p in probes] == [("/health", 200), ("/materiels", 200)],
            "Contrôles incomplets")
    require(delivery["image"] == build["image_locale"] and delivery["jar"] == build["jar_sha256"],
            "Artefact incohérent")
    require(utc(build["fin"]) <= utc(delivery["lancement"]) <= utc(probes[0]["utc"])
            <= utc(probes[1]["utc"]) < utc(delivery["fin"]), "Dates de recette invalides")
    sha = build["sha"]
    rows = []
    for kind, t in [("COMMIT", window["commit"]), ("BUILD_SUCCEEDED", build["fin"]),
                    ("DEPLOYMENT_READY", probes[-1]["utc"])]:
        did = delivery["id"] if kind == "DEPLOYMENT_READY" else ""
        rows.append(dict(event_id=kind+":"+sha+":"+did, mode="reel", revision=sha,
                         commit_sha=sha, event_type=kind, timestamp=t,
                         job=build["job"] if kind != "COMMIT" else "",
                         build=str(build["build"]) if kind != "COMMIT" else "",
                         digest="", deployment_id=did))
    return rows


def deploy(folder, window, build):
    verify_window(window, build)
    name = "naima06-recette"
    with socket.socket() as listener:
        listener.bind(("127.0.0.1", PORT))
    proof = json.loads((folder/"jenkins-1/image.json").read_text(encoding="utf8"))
    require(build["build"] == 1 and proof["id"] == build["image_locale"]
            and proof["jar_sha256"] == build["jar_sha256"] and proof["revision"] == build["sha"]
            and proof["port"] == 8080, "Preuve de l'image absente ou incohérente")
    started = now()
    cid = run("docker", "run", "-d", "--pull=never", "--name", name, "--memory=192m",
              "-e", "CODE212_DEMO05=normal", "-p", f"127.0.0.1:{PORT}:8080", build["image_locale"])
    require(re.fullmatch("[a-f0-9]{64}", cid), "Identifiant Docker absent")
    save(folder/"lancement.json", dict(id=cid, lancement=started))
    jar = run("docker", "exec", cid, "sha256sum", "/app/reservations.jar").split()[0]
    require(jar == build["jar_sha256"], "JAR déployé différent")
    for attempt in range(20):
        try:
            probes = checks()
            break
        except (OSError, ValueError):
            if attempt == 19:
                raise
            time.sleep(.5)
    info = json.loads(run("docker", "inspect", cid))[0]
    require(info["State"]["Running"] and info["RestartCount"] == 0
            and "CODE212_DEMO05=normal" in info["Config"]["Env"] and
            info["NetworkSettings"]["Ports"]["8080/tcp"] == [{"HostIp":"127.0.0.1","HostPort":str(PORT)}],
            "Conteneur ou port incorrect")
    delivery = dict(id=cid, lancement=started, image=info["Image"], jar=jar,
                    nom=name, mode="normal", sha=build["sha"], job=build["job"],
                    build=build["build"], ready_utc=probes[-1]["utc"], port=PORT,
                    controles=probes, fin=now(), environnement="recette Docker locale")
    rows = events(window, build, delivery)
    save(folder/"recette.json", delivery)
    path = folder/"evenements.csv"
    with path.open("x", encoding="utf8", newline="") as stream:
        writer = csv.DictWriter(stream, fieldnames=FIELDS)
        writer.writeheader()
        writer.writerows(rows)
    report = compute(load(path), "reel", window["debut"], delivery["fin"])
    report["secondes"] = (utc(probes[-1]["utc"]) - utc(window["commit"])).total_seconds()
    save(folder/"metriques.json", report)


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("action", choices=["ouvrir", "verifier", "deployer"])
    parser.add_argument("--build", type=int)
    args = parser.parse_args()
    require(run("git", "branch", "--show-current") == BRANCH, "Mauvaise branche")
    sha = run("git", "rev-parse", "HEAD")
    folder = OUT / "phase3" / sha
    if args.action == "ouvrir":
        cache = run("docker", "buildx", "du", "--format", "{{.ID}}").splitlines()
        require(not run("docker", "ps", "-aq", "--filter", "name=naima06-recette-"),
                "Recette existante à examiner")
        folder.mkdir(parents=True, exist_ok=False)
        save(folder/"periode.json", dict(sha=sha, commit=utc(run("git", "show", "-s", "--format=%cI", sha)).isoformat(),
             entrees_cache_docker_avant=len(cache), cache_maven_avant="inconnu",
             debut=now(), borne_fin="inspection Docker après les deux HTTP 200", port=PORT))
        return
    window = json.loads((folder/"periode.json").read_text())
    require(args.build and args.build > 0, "Build obligatoire")
    candidates = HOME / "jobs" / JOB / "branches"
    target, = [p.parent for p in candidates.glob("*/config.xml")
               if ET.parse(p).findtext(".//head/name") == BRANCH]
    build = inspect_build(target / "builds" / str(args.build), sha, args.build)
    verify_window(window, build)
    proof = folder / f"build-{args.build}.json"
    if args.action == "verifier":
        save(proof, build)
    else:
        require(json.loads(proof.read_text(encoding="utf8")) == build, "Build modifié")
        require(not (folder/"lancement.json").exists(), "Tentative déjà enregistrée")
        deploy(folder, window, build)


if __name__ == "__main__":
    main()
