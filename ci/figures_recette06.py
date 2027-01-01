"""Régénère les figures de recette depuis les preuves, sans action Jenkins ou Docker."""
import hashlib
import json
from datetime import timedelta
from html import escape

from chantier06 import OUT, STYLE, table
from livraison06 import events, require
from metrics06 import compute, load, utc


def number(x, places=3):
    return f"{x:,.{places}f}".replace(",", " ").replace(".", ",")


def time_text(t):
    return utc(t).strftime("%H:%M:%S.%f")


def page(n, title, content, sources):
    html = f"""<!doctype html><html lang="fr"><meta charset="utf-8">
    <title>Code212 · Figure {n}</title><style>{STYLE}
    main{{font-size:clamp(14px,1.4vw,17px)}}td,th{{padding:.75vh 10px}}
    code{{font-size:.91em;overflow-wrap:anywhere}}section{{margin:1.4vh 0;padding:1.4vh 18px}}
    table{{margin:1.5vh 0}}footer{{margin-top:1.5vh}}</style>
    <main><header>CODE212 &nbsp; / &nbsp; CHANTIER 06 &nbsp; / &nbsp; FIGURE {n}</header>
    <h1>{title}</h1><aside>Recette Docker locale · Déploiement déclenché après Jenkins, hors Kubernetes</aside>
    {content}<footer>Sources · {sources}</footer></main></html>"""
    (OUT/f"figure{n}.html").write_text(html, encoding="utf8")


def main():
    folder, = (OUT/"phase3").glob("*/recette.json")
    root = folder.parent
    def read(name):
        return json.loads((root/name).read_text(encoding="utf8"))
    w, b, r = read("periode.json"), read("build-1.json"), read("recette.json")
    rows = load(root/"evenements.csv")
    require(rows == events(w, b, r), "CSV incohérent")
    require(r["sha"] == b["sha"] and r["build"] == b["build"] and r["job"] == b["job"], "Build différent")
    for file, checksum in [("reservations-1.0.0.jar", r["jar"]),
                           ("manifest-local.json", r["image"].split(":")[1])]:
        require(hashlib.sha256((root/"jenkins-1"/file).read_bytes()).hexdigest() == checksum,
                "Empreinte différente")
    m = compute(rows, "reel", w["debut"], r["fin"])
    item, = m["revisions"]
    seconds = (utc(item["ready"]) - utc(item["commit"])).total_seconds()
    require(dict(m, secondes=seconds) == read("metriques.json"), "Métriques différentes")
    date = utc(item["ready"]).strftime("%d/%m/%Y")
    checks = [(p["path"], time_text(p["utc"]), f"HTTP {p['http']}") for p in r["controles"]]
    info = f"<p><b>{escape(b['job'])} · #{b['build']} · {b['resultat']}</b><br>SHA Git et label OCI · <code>{b['sha']}</code></p>"
    info += table(["Événement", f"{date} · UTC", "Contrôle"], [
        ("Commit Git", time_text(item["commit"]), "Révision source"),
        ("Fin Jenkins", time_text(b["fin"]), "JAR archivé"), *checks])
    info += f"""<section>Disponibilité après les deux HTTP 200 − commit Git<br>
    {time_text(item['ready'])} − {time_text(item['commit'])} = {number(seconds,6)} s<br>
    <strong>{number(seconds,6)} ÷ 60 = {number(item['minutes'])} min</strong></section>
    <b>JAR identique dans l’archive, l’image et le conteneur {r['id'][:12]}</b><br>
    SHA-256 · <code>{r['jar']}</code><br>Manifeste local · <code>{r['image'][7:]}</code>"""
    page(87, "Lead Time · Du commit à la disponibilité", info,
         "evenements.csv · build-1.json · manifest-local.json · recette.json")
    span = (utc(m["end"])-utc(m["start"])).total_seconds()
    n = m["deliveries"]
    duration = str(timedelta(seconds=span))
    report = table(["Période UTC", "Horodatage ou durée"], [
        ("Début inclus", m["start"].replace("+00:00","Z")),
        ("Fin exclue", m["end"].replace("+00:00","Z")),
        ("Durée observée", f"{duration} · {number(span,6)} s")])
    report += table(["Révision", "Build source", "Recette", "Livraisons", "Rollbacks séparés"],
                    [(b["sha"][:7], f"#{b['build']}", r["nom"], n, m["rollbacks"])])
    report += f"""<section><strong>{n} livraison sur {number(span/60)} minutes</strong><br>
    Fréquence normalisée = {n} × 86 400 ÷ {number(span,6)} = {number(m['per_day'],2)} livraisons/jour</section>
    <b>Échantillon n = {n} · Une seule recette dédiée</b>
    <p>Seul le passage à READY est compté. Le build et la construction OCI ne créent aucune livraison supplémentaire.</p>
    La fenêtre se termine après le contrôle de recette. Ce taux ne représente pas la cadence habituelle du projet."""
    page(88, "Fréquence de livraison observée", report,
         "periode.json · evenements.csv · recette.json · metriques.json")


if __name__ == "__main__":
    main()
