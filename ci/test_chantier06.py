import unittest
from pathlib import Path

import metrics06 as m

CSV = Path(__file__).resolve().parents[1] / "data/chantier06/reference-pedagogique.csv"
START, END = "2026-01-15T00:00:00Z", "2026-01-16T00:00:00Z"


class Reference(unittest.TestCase):
    def setUp(self):
        self.rows = m.load(CSV)
        self.ready = self.rows[4]

    def calc(self, **kwargs):
        return m.compute(self.rows, kwargs.get("mode", "pedagogique"),
                         kwargs.get("start", START), kwargs.get("end", END))

    def test_v2(self):
        self.assertEqual(self.calc()["revisions"][1]["minutes"], 13)

    def test_v1(self):
        self.assertIsNone(self.calc()["revisions"][0]["minutes"])

    def test_v3(self):
        r = self.calc()["revisions"][2]
        self.assertIsNone(r["minutes"])
        self.assertIn("Déploiement", r["exclusion"])

    def test_without_delivery(self):
        self.rows.remove(self.ready)
        self.assertEqual(self.calc()["deliveries"], 0)

    def test_rejected(self):
        self.ready["event_type"] = "CANDIDATE_REJECTED"
        self.assertEqual(self.calc()["deliveries"], 0)

    def test_published_only(self):
        self.ready["event_type"] = "IMAGE_PUBLISHED"
        self.assertEqual(self.calc()["deliveries"], 0)

    def test_aborted(self):
        self.rows[1]["event_type"] = "BUILD_ABORTED"
        self.assertIsNone(self.calc()["revisions"][0]["minutes"])

    def test_duplicate(self):
        self.rows.extend([self.ready, dict(self.ready, event_id="bis")])
        result = self.calc()
        self.assertEqual(result["deliveries"], 1)
        self.assertEqual(len(result["duplicates"]), 2)

    def test_duplicate_conflict(self):
        self.rows.append(dict(self.ready, deployment_id="autre"))
        self.assertRaises(ValueError, self.calc)

    def test_sha(self):
        self.ready["commit_sha"] = "a"*40
        self.assertRaisesRegex(ValueError, "SHA", self.calc)

    def test_digest(self):
        self.ready["digest"] = "sha256:" + "a"*64
        self.assertRaisesRegex(ValueError, "digest", self.calc)

    def test_timezone(self):
        self.ready["timestamp"] = "2026-01-15T04:13:00-05:00"
        self.assertEqual(self.calc()["revisions"][1]["minutes"], 13)

    def test_negative(self):
        self.ready["timestamp"] = START
        self.assertRaisesRegex(ValueError, "négatif", self.calc)

    def test_missing_time(self):
        self.ready["timestamp"] = ""
        self.assertRaises(ValueError, self.calc)

    def test_naive_time(self):
        self.ready["timestamp"] = "2026-01-15T10:13:00"
        self.assertRaises(ValueError, self.calc)

    def test_frequency(self):
        self.assertEqual(self.calc(end="2026-01-17T00:00:00Z")["per_day"], 0.5)

    def test_boundaries(self):
        t = self.ready["timestamp"]
        self.assertEqual(self.calc(end=t)["deliveries"], 0)
        self.assertEqual(self.calc(start=t)["deliveries"], 1)

    def test_invalid_period(self):
        self.assertRaises(ValueError, self.calc, end=START)

    def test_rollback(self):
        self.rows.append(dict(self.ready, event_id="rb", deployment_id="R",
                              event_type="ROLLBACK_READY", timestamp="2026-01-15T12:00:00Z"))
        r = self.calc()
        self.assertEqual((r["deliveries"], r["rollbacks"]), (1, 1))

    def test_origins(self):
        for mode in ("simulation", "reel"):
            self.rows.extend(dict(r, mode=mode) for r in self.rows[:4])
            self.assertEqual(self.calc(mode=mode)["deliveries"], 0)
        self.assertEqual(self.calc()["deliveries"], 1)

    def test_job(self):
        self.ready["job"] = "autre"
        self.assertRaises(ValueError, self.calc)

    def test_retry(self):
        self.rows.append(dict(self.rows[3], event_id="retry", build="42", event_type="BUILD_FAILED"))
        self.assertEqual(self.calc()["deliveries"], 1)

    def test_multiple_deliveries(self):
        self.rows.insert(0, dict(self.ready, event_id="later", deployment_id="D4",
                                 timestamp="2026-01-15T12:00:00Z"))
        r = self.calc()
        self.assertEqual((r["deliveries"], r["revisions"][1]["minutes"]), (2, 13))


if __name__ == "__main__":
    unittest.main()
