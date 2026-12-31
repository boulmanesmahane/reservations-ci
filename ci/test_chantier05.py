import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch, call

import bilan05 as b
import chantier05 as c

A, B = sorted(b.ARCHIVE.glob("20*"))


def series(ms=20, n=120):
    return [dict(ms=ms, erreur="", retard_ms=0) for _ in range(n)]


class Control(unittest.TestCase):
    def test_threshold_inclusive(self):
        self.assertTrue(c.stats(series(300))["conforme"])

    def test_nearest_rank(self):
        self.assertTrue(c.stats(series(n=114) + series(800, 6))["conforme"])
        self.assertFalse(c.stats(series(n=113) + series(800, 7))["conforme"])

    def test_insufficient(self):
        for n in (0, 99, 100, 119):
            self.assertFalse(c.stats(series(n=n))["conforme"])

    def test_errors(self):
        for error in ("HTTP ou contenu invalide", "TimeoutError"):
            rows = series()
            rows[0]["erreur"] = error
            self.assertFalse(c.stats(rows)["conforme"])

    def test_cadence(self):
        rows = series()
        rows[0]["retard_ms"] = 500
        self.assertFalse(c.stats(rows)["conforme"])

    def test_no_stable_target(self):
        with self.assertRaises(ValueError):
            c.measure("stable", None)

    def test_archives(self):
        results = [b.compute(A, "saine"), b.compute(B, "degradee")]
        self.assertEqual(results[0]["resultats"], b.read(A, "bilan")["resultats"])
        for row in b.read(B, "bilan")["comparaison"]:
            s = results["AB".index(row["campagne"])]["resultats"][row["role"]]
            for field, key in zip(("moyenne", "p50", "p95", "max_ms", "succes", "total",
                                   "erreurs", "timeouts"), ("moyenne_ms", "p50_ms", "p95_ms",
                                   "max_ms", "valides", "requetes", "erreurs", "timeouts")):
                self.assertEqual(row[field], s[key])
        before = b.read(B, "versions")
        after = b.read(B, "apres-refus")
        self.assertEqual(b.read(A, "versions")["stable"], before["stable"])
        self.assertEqual(after["stable"], before["stable"])
        self.assertEqual(after["candidate"], "exited")
        self.assertEqual(after["retour_stop"], before["degradee"]["id"])
        self.assertEqual(b.read(B, "avant-arret")["cible"], after["retour_stop"])
        self.assertEqual([(r["path"], r["status"]) for r in after["controles"]],
                         [("/health", 200), ("/materiels", 200)])

    def replay(self, path, role, expected, failed=None):
        versions = b.read(path, "versions")
        rows = b.load(path)
        if failed:
            next(r for r in rows if r["role"] == failed and r["phase"] == "mesure")["erreur"] = "TimeoutError"
        def sample(roles, phase, seconds):
            return [r for r in rows if r["phase"] == phase]

        target = versions[role]["id"]
        controls = [r for r in rows if r["phase"] == "controle"]
        if path == B:
            controls.extend(b.read(B, "apres-refus")["controles"])
        with tempfile.TemporaryDirectory() as tmp, patch.object(c, "sample", sample), \
                patch.object(c, "identity", versions.__getitem__), patch.object(c, "probe", side_effect=controls), \
                patch.object(c.subprocess, "run"), patch.object(c, "docker") as docker, patch("builtins.print"):
            docker.side_effect = ["running", target, "exited", "fin"]
            folder = Path(tmp)
            if expected == "ACCEPTEE":
                c.measure(role, folder)
            else:
                with self.assertRaises(SystemExit) as exit_status:
                    c.measure(role, folder)
                self.assertEqual(exit_status.exception.code, 1)
            self.assertEqual(b.read(folder, "decision")["decision"], expected)
            stops = [x for x in docker.call_args_list if x.args[0] == "stop"]
            self.assertEqual(stops, [call("stop", target)] if role == "degradee" and expected == "REFUSEE" else [])

    def test_campaign_a(self):
        self.replay(A, "saine", "ACCEPTEE")

    def test_campaign_b(self):
        self.replay(B, "degradee", "REFUSEE")

    def test_healthy_failure_no_stop(self):
        self.replay(A, "saine", "REFUSEE", "saine")

    def test_invalid_reference_no_stop(self):
        self.replay(B, "degradee", "NON CONCLUANT - PROMOTION BLOQUEE", "stable")


if __name__ == "__main__":
    unittest.main()
