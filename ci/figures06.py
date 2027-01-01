"""Rendu HTML autonome des deux figures finales."""


def render(root, out, m, dur, rev, fmt):
    names = [row["mesure"] for row in out]
    css='\n*{box-sizing:border-box}body{margin:0;background:#eff4f8;color:#142e45;\nfont:clamp(14px,1.45vw,18px)/1.35 "Segoe UI",sans-serif}\nmain{width:95%;max-width:1080px;margin:2vh auto;background:white;border-top:6px solid #087870;\npadding:2vh 3%;box-shadow:0 5px 24px #1734500a}\nheader,b{color:#087870;font-weight:650}header{letter-spacing:.06em;font-size:.86em}\nh1{font-size:1.65em;margin:1.5vh 0}aside{background:#fff3dc;color:#814511;\npadding:1.1vh 14px;border-left:4px solid #c97b12}\ntable{width:100%;border-collapse:collapse;margin:2vh 0}\ntd,th{text-align:left;padding:1vh 10px;border-bottom:1px solid #dde6ea}\nth{background:#143653;color:white;font-size:.9em}td{font-variant-numeric:tabular-nums}\ntr:nth-child(odd){background:#f5f8fa}.ok{color:#06685f;font-weight:650}\nsection{background:#e8f6f3;padding:2vh 18px;margin:2vh 0;color:#065f58}\nstrong{font-size:1.45em}footer{font-size:.83em;color:#40566c;margin-top:2vh}\n\n    main{font-size:16px}.charts{display:grid;grid-template-columns:1fr 1fr;gap:1em}\n    .line{display:grid;grid-template-columns:2.5em 1fr 6em;gap:.5em;margin:6px 0;align-items:center}\n    .track{background:#edf2f6}.track div{height:14px;background:#087870}span{text-align:right}\n    th,td{font-size:14px;padding:6px}h3{margin:.3em 0}main{margin:1vh auto;padding:1.2vh 2.5%}table{margin:1.2vh 0}td,th{padding:.65vh 6px}h1{font-size:1.4em}aside{padding:.8vh 10px}'
    css+="""
    main{max-width:1160px;padding:1.7vh 2.4%;margin:1vh auto}body{font-size:clamp(13px,1.24vw,17px)}
    h1{font-size:1.65em;margin:.8vh 0}table{margin:1.1vh 0}th,td{padding:.5vh .55vw}
    td:not(:first-child),th:not(:first-child){text-align:right}
    .grid{display:grid;grid-template-columns:repeat(4,1fr);gap:1vw;margin:1.6vh 0}
    article{background:#f0f6f8;padding:1.4vh 1vw;border-radius:6px}i{display:block;height:.7vh;background:#315678;margin:.5vh 0}
    i.after{background:#087870}small{color:#40566c}section{margin:1.3vh 0;padding:1.3vh 1vw}
    h2{margin:0 0 1vh;font-size:1em}strong{display:block;color:#087870}aside{margin:1vh 0}footer{margin-top:1vh}
    """
    def page(n,title,body,source):
        html = f'<!doctype html><html lang="fr"><meta charset="utf-8"><title>Figure {n}</title><style>{css}</style><main><header>CODE212 &nbsp; / &nbsp; PROJET 02 &nbsp; · &nbsp; CHANTIER 06 &nbsp; · &nbsp; FIGURE {n}</header><h1>{title}</h1>{body}<footer>{source}</footer></main></html>'
        (root/f'figure{n}.html').write_text(html,encoding='utf8',newline='\n')
    def gain(i):return fmt(out[i]['reduction_pct'][1],2)+' %'
    cards=''
    table='<table><tr><th>Durées (s)</th><th>Série</th><th>Moyenne</th><th>Médiane</th><th>Min.</th><th>Max.</th><th>Écart-type</th></tr>'
    for i,r in enumerate(out):
        u,v=r['avant'][1],r['apres'][1]
        cards+=f"""<article><h2>{names[i]}</h2>Avant · {fmt(u)} s<i></i>Après · {fmt(v)} s<i class="after" style="width:{v/u*100}%"></i><b>−{fmt(u-v)} s &nbsp; / &nbsp; −{gain(i)}</b></article>"""
        for k in ['avant','apres']:
            table+='<tr><td>'+names[i]+'</td><td>'+k.capitalize()+'</td>'+''.join('<td>'+('<b>'+fmt(x)+'</b>' if j==1 else fmt(x))+'</td>' for j,x in enumerate(r[k]))+'</tr>'
    page(91,'Durées Jenkins avant et après le regroupement PowerShell',
     f"""Avant · e801c7f · #4, 5, 6, 9, 10 &nbsp; | &nbsp; Après · c531285 · #12 à 16 &nbsp; | &nbsp; 5 builds par série · 69 tests réussis par build
     <div class="grid">{cards}</div><small>Médianes · chaque graphique prend sa propre valeur avant comme base de 100 %. Les durées ne s’additionnent pas.</small>
     {table}</table><section>Préparation OCI · 4 sessions → 1 &nbsp; | &nbsp; Par build · 0 téléchargement Maven observé et 1 étape Docker CACHED (WORKDIR).</section>
     <aside>Préchauffages #3 et #11 exclus. Le temps Maven varie aussi. La baisse totale ne peut pas être attribuée au seul regroupement.</aside>""",
     'Sources · Jenkins naima-chantier06 · build.xml, journaux et graphes d’exécution · comparaison.csv · écart-type échantillon (n − 1).')
    page(92,'Du commit à la recette Docker locale',
     f"""<small>Livraison de la révision {rev['sha'][:7]} · Jenkins #1 · 31 décembre 2026 · heures UTC</small>
     <section><b>Commit &nbsp; {rev['commit'][11:19]} &nbsp; → &nbsp; Jenkins SUCCESS &nbsp; → &nbsp; JAR vérifié &nbsp; → &nbsp; Recette &nbsp; {rev['ready'][11:26]}</b><br>Déploiement manuel après Jenkins · naima06-recette · /health et /materiels en HTTP 200</section>
     <div class="grid"><article>Lead Time<strong>{fmt(rev['minutes'])} min</strong>{fmt(m['secondes'],6)} s</article><article>Livraisons<strong>{m['deliveries']} réussie</strong>{m['rollbacks']} rollback</article><article>Fréquence normalisée<strong>{fmt(m['per_day'],2)} / jour</strong>sur {fmt(dur)} s</article><article>Préparation OCI<strong>−{gain(3)}</strong>4 sessions → 1</article></div>
     <h2>Fenêtre de livraison · [{m['start'][11:26]} ; {m['end'][11:26]}[ UTC</h2>
     Fréquence = {m['deliveries']} × 86 400 / {fmt(dur,6)}. Le délai inclut l’attente avant la recette. Un build seul ne compte pas comme livraison.
     <h1>Optimisation du pipeline</h1>
     <table><tr><th>Médianes · 5 builds par série</th><th>Avant · e801c7f</th><th>Après · c531285</th><th>Baisse observée</th></tr>"""+
     ''.join(f"<tr><td>{names[i]}</td><td>{fmt(out[i]['avant'][1])} s</td><td>{fmt(out[i]['apres'][1])} s</td><td><b>{gain(i)}</b></td></tr>" for i in [0,3])+
     """</table><section>69 tests réussis par build · Pact et intégrité du JAR vérifiés · aucune publication GHCR ni nouvelle recette pendant les deux séries.</section>
     <aside>Une seule livraison observée, sans extrapolation à l’historique. Séries courtes, SHA distincts et charge non contrôlée. L’effet propre sur la durée totale reste incertain.</aside>""",
     'Sources · metriques.json · Jenkins #1, #4–6, #9–10 et #12–16 · comparaison.csv · Docker local, sans Kubernetes.')
