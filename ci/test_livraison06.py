"""Tests isolés sur données fictives, sans Jenkins ni Docker."""
import unittest
from unittest.mock import patch

import livraison06 as app


class Livraison(unittest.TestCase):
    def setUp(self):
        def t(n):
            return f"2025-01-01T00:00:{n:02d}Z"
        self.w = dict(commit=t(0), debut=t(1), sha="a"*40)
        self.b = dict(sha=self.w["sha"], debut=t(2), fin=t(4), build=1, job="test",
                      resultat="SUCCESS", jar_sha256="b"*64, image_locale="sha256:"+"c"*64)
        self.d = dict(image=self.b["image_locale"], jar=self.b["jar_sha256"], id="d"*64,
                      lancement=t(5), fin=t(10), controles=[
                          dict(path="/health", http=200, utc=t(6)),
                          dict(path="/materiels", http=200, utc=t(9))])

    def test_chain(self):
        rows = app.events(self.w, self.b, self.d)
        result = app.compute(rows, "reel", self.w["debut"], self.d["fin"])
        self.assertEqual(result["deliveries"], 1)
        self.assertEqual(result["revisions"][0]["minutes"], 9/60)
        self.assertFalse(any(r["digest"] for r in rows))

    def test_http(self):
        self.d["controles"][1]["http"] = 503
        self.assertRaises(ValueError, app.events, self.w, self.b, self.d)

    def test_artifact(self):
        for key in ("image", "jar"):
            self.assertRaises(ValueError, app.events, self.w, self.b, dict(self.d, **{key:"autre"}))

    def test_time(self):
        self.d["lancement"] = self.w["commit"]
        self.assertRaises(ValueError, app.events, self.w, self.b, self.d)

    @patch.object(app, "run")
    def test_failure_blocks_docker(self, run):
        for invalid in (dict(self.b, resultat="FAILURE"), dict(self.b, sha="f"*40)):
            self.assertRaises(ValueError, app.deploy, None, self.w, invalid)
        run.assert_not_called()

    def test_cache_unknown(self):
        self.assertEqual(app.cached(b"")["docker"], "inconnu")
        self.assertEqual(app.cached(b"#8 CACHED")["couches_cached"], 1)
