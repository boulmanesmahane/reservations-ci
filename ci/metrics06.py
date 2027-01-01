"""Une source par projet et environnement. Intervalles UTC [début, fin[."""
import csv
import re
from collections import defaultdict
from datetime import datetime, timezone

FIELDS = "event_id mode revision commit_sha event_type timestamp job build digest deployment_id".split()
MODES = {"pedagogique", "simulation", "reel"}
BUILDS = {"BUILD_SUCCEEDED", "BUILD_FAILED", "BUILD_ABORTED"}
DEPLOYS = {"DEPLOYMENT_READY", "DEPLOYMENT_FAILED", "ROLLBACK_READY"}
EVENTS = BUILDS | DEPLOYS | {"COMMIT", "IMAGE_PUBLISHED", "CANDIDATE_REJECTED"}


def utc(value):
    if not value or 'T' not in value:
        raise ValueError("Horodatage ISO manquant ou incomplet")
    dt = datetime.fromisoformat(value.replace("Z", "+00:00"))
    if dt.utcoffset() is None:
        raise ValueError("Fuseau obligatoire")
    return dt.astimezone(timezone.utc)


def load(path, columns=None, delimiter=","):
    """columns associe un en-tête externe à son nom canonique."""
    with open(path, encoding="utf-8-sig", newline="") as f:
        reader = csv.DictReader(f, delimiter=delimiter, strict=True)
        names = [(columns or {}).get(k, k) for k in reader.fieldnames or []]
        if len(set(names)) != len(names) or not set(FIELDS) <= set(names):
            raise ValueError("Colonnes absentes ou ambiguës")
        reader.fieldnames = names
        rows = []
        for r in reader:
            if None in r or None in r.values():
                raise ValueError(f"Ligne CSV incomplète ou décalée {reader.line_num}")
            rows.append({k: r[k].strip() for k in FIELDS})
    return rows


def register(index, key, value, label):
    if key in index:
        if index[key] != value:
            raise ValueError("Conflit " + label + " " + str(key))
        return False
    index[key] = value
    return True


def compute(rows, mode, start, end):
    """Une livraison par deployment_id, premier READY par révision pour le délai."""
    lo, hi = utc(start), utc(end)
    if hi <= lo or mode not in MODES:
        raise ValueError("Période ou mode invalide")
    ids, sha, commits, builds, deliveries = {}, {}, {}, {}, {}
    groups = defaultdict(list)
    duplicates = []
    for raw in rows:
        if raw.get("mode") not in MODES:
            raise ValueError("Origine inconnue")
        if raw["mode"] != mode:
            continue
        r = raw.copy()
        if any(not r.get(k) for k in FIELDS[:6]) or r["event_type"] not in EVENTS:
            raise ValueError("Événement incomplet ou inconnu")
        r["timestamp"] = utc(r["timestamp"])
        rev, typ, eid = r["revision"], r["event_type"], r["event_id"]
        if not re.fullmatch("[0-9a-f]{40}", r["commit_sha"]):
            raise ValueError("SHA invalide")
        if r["digest"] and not re.fullmatch("sha256:[0-9a-f]{64}", r["digest"]):
            raise ValueError("Digest invalide")
        register(sha, rev, r["commit_sha"], "SHA")
        if not register(ids, eid, r, "event_id"):
            duplicates.append(eid)
            continue
        payload = {k: v for k, v in r.items() if k != "event_id"}
        unique = True
        if typ == "COMMIT":
            unique = register(commits, rev, payload, "commit")
        else:
            if not r["job"] or not re.fullmatch("[1-9][0-9]*", r["build"]):
                raise ValueError("Job ou numéro de build absent")
            if typ in BUILDS:
                unique = register(builds, (r["job"], r["build"]), payload, "build")
            if typ in DEPLOYS:
                if not r["deployment_id"]:
                    raise ValueError("Identifiant de déploiement absent")
                unique = register(deliveries, r["deployment_id"], payload, "déploiement")
        if unique:
            groups[rev].append(r)
        else:
            duplicates.append(eid)
    if not groups:
        raise ValueError("Aucune donnée pour ce mode")

    count = rollbacks = 0
    details = []
    for rev, events in sorted(groups.items()):
        if rev not in commits:
            raise ValueError("Commit absent " + rev)
        origin = commits[rev]["timestamp"]
        first = None
        digests = {}
        rejected = {(r["job"], r["build"]) for r in events if r["event_type"] == "CANDIDATE_REJECTED"}
        for r in sorted(events, key=lambda x: x["timestamp"]):
            typ, t = r["event_type"], r["timestamp"]
            if t < origin:
                raise ValueError("Délai négatif")
            if typ == "COMMIT":
                continue
            key = (r["job"], r["build"])
            build = builds.get(key)
            if not build or build["revision"] != rev or t < build["timestamp"]:
                raise ValueError("Association build incohérente")
            if r["digest"]:
                register(digests, key, r["digest"], "digest")
            if typ not in BUILDS and build["event_type"] != "BUILD_SUCCEEDED":
                raise ValueError("Build non réussi")
            if typ == "ROLLBACK_READY":
                rollbacks += int(lo <= t < hi)
            if typ == "DEPLOYMENT_READY":
                if key in rejected:
                    raise ValueError("Candidate refusée et livrée")
                count += int(lo <= t < hi)
                first = first or t
        reason = "Aucune livraison réussie en recette"
        types = {r["event_type"] for r in events}
        for code, message in [("DEPLOYMENT_FAILED", "Déploiement échoué"),
                              ("CANDIDATE_REJECTED", "Candidate refusée"),
                              ("BUILD_FAILED", "Build échoué"),
                              ("BUILD_ABORTED", "Build interrompu")]:
            if code in types:
                reason = message + " · aucune livraison réussie"
                break
        included = first is not None and lo <= first < hi
        details.append(dict(revision=rev, sha=sha[rev], commit=origin.isoformat(),
                            ready=first.isoformat() if first else None,
                            minutes=(first-origin).total_seconds()/60 if included else None,
                            exclusion=None if included else ("Hors période" if first else reason)))
    return dict(mode=mode, start=lo.isoformat(), end=hi.isoformat(), revisions=details,
                duplicates=duplicates, deliveries=count, rollbacks=rollbacks,
                per_day=count * 86400 / (hi-lo).total_seconds())
