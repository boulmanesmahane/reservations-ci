"""Simulation locale du chantier 05. Exécuter depuis la racine du dépôt."""
import csv
import json
import math
import subprocess
import sys
import time
from concurrent.futures import ThreadPoolExecutor
from datetime import datetime, timezone
from http.client import HTTPConnection, HTTPException
from pathlib import Path

ROOT = Path.home() / "Documents/Code212-preuves/Projet02/Chantier05"
IMAGE = "naima05:c2b8e67-local"
MODES = {"stable": "normal", "saine": "normal", "degradee": "slow"}
SECONDS, RATE, LIMIT, MINIMUM = 60, 2, 300, 100


def docker(*args):
    return subprocess.check_output(["docker", *args], text=True).strip()


def name(role):
    return "naima05-" + role


def port(role):
    return 8081 if role == "stable" else 8082


def identity(role):
    info = json.loads(docker("inspect", "--type", "container", name(role)))[0]
    if (info["Config"]["Labels"].get("code212.demo05") != role
            or "CODE212_DEMO05=" + MODES[role] not in info["Config"]["Env"]
            or info["Image"] != docker("image", "inspect", "-f", "{{.Id}}", IMAGE)
            or not info["State"]["Running"]
            or info["NetworkSettings"]["Ports"]["8080/tcp"] != [
                {"HostIp": "127.0.0.1", "HostPort": str(port(role))}]):
        raise RuntimeError("Conteneur inattendu ou arrêté : " + role)
    return dict(id=info["Id"], image=info["Image"], mode=MODES[role],
                started=info["State"]["StartedAt"])


def probe(role, path="/health", phase="controle", index=0, due=None):
    conn = HTTPConnection("127.0.0.1", port(role), timeout=3)
    status, error, body = 0, "", ""
    utc = datetime.now(timezone.utc).isoformat()
    start = time.perf_counter()
    try:
        conn.request("GET", path)
        response = conn.getresponse()
        status = response.status
        body = response.read().decode().strip()
        if status != 200 or not body or (path == "/health" and body != "ok - version 2"):
            error = "HTTP ou contenu invalide"
    except (OSError, HTTPException, UnicodeError) as exc:
        error = type(exc).__name__
    finally:
        elapsed = (time.perf_counter() - start) * 1000
        conn.close()
    return dict(utc=utc, role=role, phase=phase, index=index, path=path,
                retard_ms=(start - due) * 1000 if due else 0,
                ms=elapsed, status=status, erreur=error, contenu=body)


def check(role):
    meta = identity(role)
    rows = [probe(role), probe(role, "/materiels")]
    print(name(role), "127.0.0.1", port(role), "mode", MODES[role], meta["id"][:12])
    for row in rows:
        print(row["path"], "HTTP", row["status"], row["contenu"], row["erreur"])
    if any(r["erreur"] for r in rows):
        raise RuntimeError("Contrôle HTTP échoué")
    return meta, rows


def start(role):
    docker("run", "-d", "--pull=never", "--name", name(role),
           "--label", "code212.demo05=" + role, "--memory=192m",
           "-p", f"127.0.0.1:{port(role)}:8080", "-e", "CODE212_DEMO05=" + MODES[role], IMAGE)
    for _ in range(30):
        if not probe(role)["erreur"]:
            return
        time.sleep(.5)
    raise RuntimeError("Démarrage impossible : " + role)


def sample(roles, phase, seconds):
    with ThreadPoolExecutor(max_workers=16) as pool:
        jobs = []
        begin = time.perf_counter()
        for i in range(seconds * RATE):
            due = begin + i / RATE
            time.sleep(max(0, due - time.perf_counter()))
            for role in roles:
                jobs.append(pool.submit(probe, role, "/materiels", phase, i, due))
        time.sleep(max(0, begin + seconds - time.perf_counter()))
        return [job.result() for job in jobs]


def stats(rows):
    valid = sorted(r["ms"] for r in rows if not r["erreur"])
    n = len(valid)
    p95 = valid[math.ceil(.95 * n) - 1] if n else None
    ok = (len(rows) == RATE * SECONDS and n == len(rows) and n >= MINIMUM
          and p95 <= LIMIT and all(r["retard_ms"] < 1000 / RATE for r in rows))
    return dict(valides=n, erreurs=len(rows)-n, p95_ms=p95, conforme=ok)


def save(folder, filename, data):
    (folder / filename).write_text(json.dumps(data, indent=2, ensure_ascii=False),
                                    encoding="utf-8")


def decide(role, results, unchanged):
    if not unchanged or not results["stable"]["conforme"]:
        return "NON CONCLUANT - PROMOTION BLOQUEE"
    return "ACCEPTEE" if results[role]["conforme"] else "REFUSEE"


def measure(role, folder):
    if role not in ("saine", "degradee"):
        raise ValueError("Candidate attendue")
    roles = ["stable", role]
    before = {k: identity(k) for k in roles}
    save(folder, "versions.json", before)
    warm = sample(roles, "prechauffage", 10)
    rows = sample(roles, "mesure", SECONDS)
    health = [probe(k) for k in roles]
    with (folder / "mesures.csv").open("w", newline="", encoding="utf-8") as stream:
        writer = csv.DictWriter(stream, fieldnames=rows[0].keys())
        writer.writeheader()
        writer.writerows(warm + rows + health)
    results = {k: stats([r for r in rows if r["role"] == k]) for k in roles}
    for k in roles:
        if any(r["erreur"] for r in warm + health if r["role"] == k):
            results[k]["conforme"] = False
    unchanged = before == {k: identity(k) for k in roles}
    decision = decide(role, results, unchanged)
    report = dict(mode="simulation Docker locale", duree_s=SECONDS, requetes_s=RATE,
                  seuil_ms=LIMIT, minimum=MINIMUM, resultats=results, decision=decision)
    save(folder, "decision.json", report)
    for k in roles:
        with (folder / f"{k}.log").open("wb") as log:
            subprocess.run(["docker", "logs", "--timestamps", before[k]["id"]],
                           stdout=log, stderr=subprocess.STDOUT, check=True)
    print(json.dumps(report, indent=2))
    if decision != "ACCEPTEE":
        if (role != "degradee" or decision != "REFUSEE"
                or before[role]["id"] == before["stable"]["id"]
                or identity(role) != before[role]):
            sys.exit(1)
        target = before[role]["id"]
        save(folder, "avant-arret.json", dict(action="docker stop", cible=target,
             utc=datetime.now(timezone.utc).isoformat(), decision=decision,
             etat=docker("inspect", "-f", "{{.State.Status}}", target)))
        receipt = docker("stop", target)
        stopped = docker("inspect", "-f", "{{.State.Status}}", target)
        finished = docker("inspect", "-f", "{{.State.FinishedAt}}", target)
        checks = [probe("stable"), probe("stable", "/materiels")]
        stable = identity("stable")
        same = stable == before["stable"]
        save(folder, "apres-refus.json", dict(candidate=stopped, meme_stable=same, controles=checks,
             stable=stable, retour_stop=receipt, fin=finished))
        if stopped != "exited" or not same or any(r["erreur"] for r in checks):
            raise RuntimeError("Interruption ou disponibilité stable non confirmée")
        print("Candidate arrêtée, même stable accessible")
        sys.exit(1)


def main():
    action, role = sys.argv[1:]
    if role not in ("saine", "degradee") or action not in ("start", "check", "measure"):
        sys.exit("start|check|measure saine|degradee")
    folder = ROOT / (datetime.now(timezone.utc).strftime("%Y%m%dT%H%M%S%fZ-") + role)
    folder.mkdir(parents=True)
    print(folder)
    if action == "start":
        if role == "saine":
            start("stable")
        else:
            identity("stable")
            docker("stop", identity("saine")["id"])
        start(role)
    save(folder, "disponibilite.json", {k: check(k) for k in ("stable", role)})
    if action == "measure":
        measure(role, folder)


if __name__ == "__main__":
    main()
