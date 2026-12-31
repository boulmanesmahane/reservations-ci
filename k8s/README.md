# Chantier 4 — Déploiement GitOps et Rollback avec Kubernetes et Argo CD

## 1. Objectif

L'objectif de ce chantier est de mettre en place un déploiement GitOps de l'application Code212 Projets dans un environnement Kubernetes de recette.

Le déploiement repose sur des images OCI identifiées par leur digest SHA-256 afin de garantir l'identification précise et l'immuabilité des versions déployées.

Ce chantier permet également de démontrer la mise à jour automatique de l'application et le retour à une version précédente à travers un rollback GitOps.

## 2. Technologies utilisées

| Technologie | Rôle |
|---|---|
| Maven | Compilation et génération du fichier JAR |
| Docker | Construction des images OCI |
| GHCR | Stockage et distribution des images OCI |
| Kubernetes | Déploiement et orchestration des conteneurs |
| Argo CD | Synchronisation automatique entre Git et Kubernetes |
| GitHub | Gestion des versions et stockage des manifestes |
| Git | Traçabilité des modifications et rollback |

## 3. Architecture GitOps

Le dépôt GitHub constitue la source de vérité de l'état souhaité de l'application.

Argo CD surveille les manifestes Kubernetes présents dans le dépôt GitHub et synchronise automatiquement les ressources du cluster avec leur état déclaré.

Les images OCI sont stockées dans GitHub Container Registry (GHCR).

Le processus de déploiement est le suivant :

1. Compilation de l'application Java avec Maven.
2. Construction de l'image OCI avec Docker.
3. Publication de l'image sur GHCR.
4. Récupération du digest SHA-256.
5. Modification du manifeste Kubernetes.
6. Commit et push des modifications sur GitHub.
7. Synchronisation automatique par Argo CD.
8. Déploiement de l'application dans Kubernetes.
9. Vérification du digest et des endpoints.

## 4. Structure des fichiers

| Fichier | Description |
|---|---|
| `k8s/recette/deployment.yaml` | Configuration du déploiement Kubernetes |
| `k8s/recette/service.yaml` | Configuration du service Kubernetes |
| `argocd/application.yaml` | Configuration de l'application Argo CD |
| `k8s/README.md` | Documentation du chantier 4 |

## 5. Configuration de Kubernetes

L'environnement Kubernetes est fourni par Docker Desktop.

L'application est déployée dans le namespace `recette`.

Le Deployment contient les éléments suivants :

- Une réplique de l'application.
- Une image OCI référencée par son digest SHA-256.
- Un port conteneur 8080.
- Une readiness probe sur `/health`.
- Une liveness probe sur `/health`.
- Un secret `ghcr-secret` permettant l'accès au registre privé GHCR.

Le Service de type ClusterIP permet d'accéder à l'application à l'intérieur du cluster Kubernetes sur le port 8080.

## 6. Configuration d'Argo CD

L'application Argo CD est configurée avec les paramètres suivants :

| Paramètre | Valeur |
|---|---|
| Application | code212-projets-recette |
| Projet | default |
| Dépôt | https://github.com/boulmanesmahane/reservations-ci.git |
| Branche | feature/latifa-chantier04-gitops |
| Chemin | k8s/recette |
| Namespace de destination | recette |
| Synchronisation automatique | Activée |
| Self Heal | Activé |
| Prune | Activé |

La création de l'application Argo CD est réalisée avec la commande :

```powershell
kubectl apply -f argocd/application.yaml
```

La vérification de son état est effectuée avec :

```powershell
kubectl get applications -n argocd
```

L'interface Argo CD est accessible après avoir exécuté :

```powershell
kubectl port-forward svc/argocd-server -n argocd 8081:443
```

URL : https://localhost:8081

## 7. Construction et publication des images OCI

### 7.1. Construction de la version V1

Compilation de l'application :

```powershell
mvn clean package -DskipTests
```

Construction de l'image Docker :

```powershell
docker build -t code212-projets:v1 .
```

Attribution du tag GHCR :

```powershell
docker tag code212-projets:v1 ghcr.io/code-latifa/code212-projets:v1
```

Publication de l'image :

```powershell
docker push ghcr.io/code-latifa/code212-projets:v1
```

Digest A obtenu :

```text
sha256:ceaa03c0f41386fc9ca359a8a8f44cde52220283ec0873528f8eb5856f3c8fa4
```

### 7.2. Construction de la version V2

Une modification de l'endpoint `/health` a été effectuée dans le fichier `Application.java` afin de distinguer les deux versions pendant la démonstration.

Version V1 :

```java
serveur.createContext("/health", exchange -> repondre(exchange, "/health", "ok\n"));
```

Version V2 :

```java
serveur.createContext("/health", exchange -> repondre(exchange, "/health", "ok - version 2\n"));
```

Construction et publication :

```powershell
mvn clean package -DskipTests
docker build -t code212-projets:v2 .
docker tag code212-projets:v2 ghcr.io/code-latifa/code212-projets:v2
docker push ghcr.io/code-latifa/code212-projets:v2
```

Digest B obtenu :

```text
sha256:93e83c73bc4bb4ad90a2f481c0c4bc30f0ad8f4121903fcb4e1db03a5b628453
```

## 8. Authentification au registre GHCR

Les images étant privées, un secret Kubernetes nommé `ghcr-secret` a été créé dans le namespace `recette`.

Ce secret permet à Kubernetes de récupérer les images depuis GHCR.

Vérification du secret :

```powershell
kubectl get secret ghcr-secret -n recette
```

Le secret est référencé dans le Deployment :

```yaml
imagePullSecrets:
  - name: ghcr-secret
```

Les identifiants et les tokens GitHub ne doivent jamais être enregistrés dans le dépôt Git. Le fichier `.env` doit être exclu du versionnement.

## 9. Déploiement initial de V1

Le manifeste `deployment.yaml` référence l'image V1 par son digest :

```yaml
image: ghcr.io/code-latifa/code212-projets@sha256:ceaa03c0f41386fc9ca359a8a8f44cde52220283ec0873528f8eb5856f3c8fa4
```

Après publication du manifeste sur GitHub, Argo CD synchronise automatiquement l'application avec Kubernetes.

Résultats obtenus :

- Commit Git : `83f8588`.
- Révision Kubernetes : 1.
- Argo CD : Healthy et Synced.
- Pod : Running 1/1.
- Endpoint `/health` : `ok`.

## 10. Promotion de V2

Pour déployer V2, le digest de l'image dans le manifeste Kubernetes a été remplacé par le digest B :

```yaml
image: ghcr.io/code-latifa/code212-projets@sha256:93e83c73bc4bb4ad90a2f481c0c4bc30f0ad8f4121903fcb4e1db03a5b628453
```

La modification a été enregistrée et publiée sur GitHub :

```powershell
git add k8s/recette/deployment.yaml
git commit -m "feat(gitops): promote OCI image V2 to recette using digest"
git push origin feature/latifa-chantier04-gitops
```

Argo CD a détecté la modification et déclenché automatiquement le déploiement de V2.

Kubernetes a effectué un Rolling Update en conservant temporairement l'ancien Pod jusqu'à ce que le nouveau Pod soit opérationnel.

Résultats obtenus :

- Commit Git : `f409421`.
- Révision Kubernetes : 2.
- Argo CD : Healthy et Synced.
- Pod V2 : Running 1/1.
- Endpoint `/health` : `ok - version 2`.

## 11. Rollback GitOps vers V1

Le rollback consiste à restaurer une version précédente de l'application.

Dans une architecture GitOps, Git constitue la source de vérité. Le rollback est donc effectué en annulant le commit de promotion de V2.

```powershell
git revert --no-edit f409421
git push origin feature/latifa-chantier04-gitops
```

Cette opération restaure le digest A dans le manifeste Kubernetes sans supprimer l'historique Git.

Argo CD détecte automatiquement la modification et synchronise Kubernetes avec la version V1.

Aucune reconstruction de l'image ni modification manuelle du Deployment Kubernetes n'est nécessaire.

Résultats obtenus :

- Commit de rollback : `3688f69`.
- Révision Kubernetes : 3.
- Digest A restauré.
- Argo CD : Healthy et Synced.
- Pod V1 : Running 1/1.
- Endpoint `/health` : `ok`.

## 12. Vérification du déploiement

Vérification des ressources Kubernetes :

```powershell
kubectl get all -n recette
```

Vérification de l'état du déploiement :

```powershell
kubectl rollout status deployment/code212-projets -n recette
```

Consultation de l'historique :

```powershell
kubectl rollout history deployment/code212-projets -n recette
```

Vérification du digest déclaré :

```powershell
kubectl get deployment code212-projets -n recette -o jsonpath='{.spec.template.spec.containers[0].image}'
```

Vérification de l'image réellement utilisée par le Pod :

```powershell
kubectl get pods -n recette -o custom-columns="NAME:.metadata.name,IMAGE:.spec.containers[0].image,IMAGE_ID:.status.containerStatuses[0].imageID"
```

Les vérifications réalisées ont confirmé le retour au digest initial après le rollback.

## 13. Tests fonctionnels

Pour accéder à l'application depuis la machine locale :

```powershell
kubectl port-forward svc/code212-projets -n recette 8085:8080
```

| Endpoint | Résultat après rollback | Statut |
|---|---|---|
| http://localhost:8085/health | ok | Réussi |
| http://localhost:8085/materiels | Liste des trois matériels | Réussi |
| http://localhost:8085/reservations | Réservation de démonstration | Réussi |

## 14. Comparaison des versions

| Critère | V1 initiale | V2 | Après rollback |
|---|---|---|---|
| Commit Git | 83f8588 | f409421 | 3688f69 |
| Révision Kubernetes | 1 | 2 | 3 |
| Digest OCI | A | B | A |
| Argo CD | Healthy / Synced | Healthy / Synced | Healthy / Synced |
| Endpoint /health | ok | ok - version 2 | ok |

## 15. Preuves de validation

Les preuves collectées pendant la réalisation du chantier comprennent :

- Publication des images V1 et V2 sur GHCR.
- Digests SHA-256 des deux images.
- Déploiement initial de V1 dans Argo CD.
- Synchronisation automatique de V2.
- Rolling Update Kubernetes.
- Commit Git de rollback.
- Retour au digest initial.
- État Healthy et Synced après rollback.
- Résultats des tests fonctionnels.

## 16. Limites et améliorations

En raison d'un problème de résolution DNS rencontré lors de l'exécution du pipeline Jenkins du chantier 3, les images OCI utilisées pour cette démonstration ont été construites et publiées manuellement.

La validation complète des images par le pipeline CI Jenkins reste donc à réaliser.

Les tests Maven ont été désactivés pendant la construction des images de démonstration. La modification de l'endpoint `/health` devra également être vérifiée par rapport aux tests automatisés existants.

Le rollback concerne uniquement le manifeste de déploiement. Le code source Java conserve la modification de V2.

## 17. Conclusion

Ce chantier a permis de mettre en place un mécanisme de déploiement GitOps fonctionnel avec Kubernetes, Argo CD et GHCR.

L'utilisation des digests OCI garantit l'identification précise des images déployées. La synchronisation automatique assure la cohérence entre l'état déclaré dans Git et les ressources Kubernetes.

Le scénario V1 → V2 → V1 a démontré la capacité à promouvoir une nouvelle version puis à restaurer une version précédente à travers un simple commit Git.

La démonstration du déploiement et du rollback GitOps a été validée avec succès.

---

**Réalisé par :** Latifa Ait Hammou  
**Projet :** Code212 Projets  
**Chantier :** 4 — GitOps et Rollback  
**Établissement :** ENSA Marrakech