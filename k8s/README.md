# Running KYC-Lite on Kubernetes

These manifests run the same four workloads as `docker-compose.yml` — Oracle,
the two services and the NGINX edge — with the additions a cluster makes
possible: probes, autoscaling, network policy and disruption budgets.

They are written for a local minikube cluster. Everything cluster-specific
(image registry, hostname, storage class) is called out below.

## What is here

| File | Contents |
| --- | --- |
| `01-namespace-and-config.yaml` | Namespace, ConfigMap, Secret template |
| `02-oracle.yaml` | Oracle XE StatefulSet, headless Service, schema bootstrap |
| `03-services.yaml` | Both Spring Boot Deployments, Services and HPAs |
| `04-edge.yaml` | NGINX Deployment, Service, HPA, Ingress, NetworkPolicies, PDB |

The files are numbered because the order matters: everything references the
namespace, and the Deployments will not start without the ConfigMap and Secret.

## Prerequisites

- minikube 1.33 or later, with at least 6 GB of memory and 4 CPUs — Oracle XE
  alone requests 2 GB
- `kubectl` 1.29 or later
- The three images built and reachable by the cluster

```bash
minikube start --memory=6144 --cpus=4 --driver=docker
minikube addons enable ingress
minikube addons enable metrics-server   # the HPAs need it
```

## Images

The manifests reference `ghcr.io/tharun0127/kyc-lite/*:develop`, which the CI
workflow publishes. To run entirely locally, build straight into minikube's
Docker daemon instead:

```bash
eval $(minikube docker-env)

docker build -f backend/onboarding-service/Dockerfile -t ghcr.io/tharun0127/kyc-lite/onboarding-service:develop .
docker build -f backend/screening-service/Dockerfile  -t ghcr.io/tharun0127/kyc-lite/screening-service:develop  .
docker build -f nginx/Dockerfile                      -t ghcr.io/tharun0127/kyc-lite/nginx:develop              .
```

The Deployments use `imagePullPolicy: IfNotPresent`, so a locally built image
with the same tag is used without any attempt to pull.

## Secrets

`01-namespace-and-config.yaml` contains a Secret with placeholder values so the
manifest set is complete and applies cleanly for a demonstration. **Replace it
before any other use.** For a real cluster, delete that block and create the
Secret out of band:

```bash
kubectl -n kyc-lite create secret generic kyc-secrets \
  --from-literal=ORACLE_PASSWORD="$(openssl rand -base64 24)" \
  --from-literal=SPRING_DATASOURCE_USERNAME_ONBOARDING='kyc_onboarding' \
  --from-literal=SPRING_DATASOURCE_PASSWORD_ONBOARDING="$(openssl rand -base64 24)" \
  --from-literal=SPRING_DATASOURCE_USERNAME_SCREENING='kyc_screening' \
  --from-literal=SPRING_DATASOURCE_PASSWORD_SCREENING="$(openssl rand -base64 24)" \
  --from-literal=KYC_JWT_SECRET="$(openssl rand -base64 48)" \
  --dry-run=client -o yaml | kubectl apply -f -
```

A sealed-secrets controller or an external secrets operator is the right answer
beyond a demonstration; a Secret is base64, not encryption, and anyone with read
access to the namespace can read it.

## Deploy

```bash
kubectl apply -f k8s/01-namespace-and-config.yaml
kubectl apply -f k8s/02-oracle.yaml

# Oracle takes a couple of minutes on a cold start. Everything downstream
# depends on it, so wait rather than watching pods crash-loop.
kubectl -n kyc-lite rollout status statefulset/oracle --timeout=10m

kubectl apply -f k8s/03-services.yaml
kubectl apply -f k8s/04-edge.yaml

kubectl -n kyc-lite rollout status deployment/screening-service --timeout=5m
kubectl -n kyc-lite rollout status deployment/onboarding-service --timeout=5m
kubectl -n kyc-lite rollout status deployment/kyc-web --timeout=3m
```

## Reach it

The Ingress answers on `kyc-lite.local`:

```bash
echo "$(minikube ip) kyc-lite.local" | sudo tee -a /etc/hosts
open http://kyc-lite.local
```

Or skip the Ingress and forward the edge Service directly:

```bash
kubectl -n kyc-lite port-forward svc/kyc-web 8080:80
./scripts/seed-demo-data.sh http://localhost:8080
```

## Checking it over

```bash
kubectl -n kyc-lite get pods,svc,hpa,ingress

# Probes: readiness includes the database, liveness does not.
kubectl -n kyc-lite exec deploy/onboarding-service -- \
  wget -qO- http://localhost:8081/actuator/health/readiness

# The circuit breaker's state is exposed through Actuator.
kubectl -n kyc-lite exec deploy/onboarding-service -- \
  wget -qO- http://localhost:8081/actuator/circuitbreakers

kubectl -n kyc-lite logs -f deploy/onboarding-service
```

## Things worth knowing

**Probe design.** Readiness includes the database (`readinessState,db`) so a pod
that has lost Oracle is removed from the Service endpoints. Liveness does not,
on purpose: if a database outage failed the liveness probe, every pod would
restart in a loop and be no more able to serve when it came back. The startup
probe gives the JVM up to 150 seconds to boot and migrate without forcing the
liveness probe to be lenient forever.

**maxUnavailable: 0.** Onboarding calls screening synchronously during a
submission, so a rolling update surges a new pod before removing an old one
rather than briefly running below the desired count.

**Network policy.** The namespace denies ingress by default; the edge may reach
both services, onboarding may reach screening, and both may reach Oracle.
Nothing else can, so the rate limit and the security headers in the NGINX config
cannot be bypassed by calling a service directly.

**Read-only root filesystems.** Every container runs with
`readOnlyRootFilesystem: true` and gets an `emptyDir` for the paths that
genuinely need to be writable — `/tmp` for the JVM, `/var/cache/nginx` and
`/var/run` for NGINX.

**Oracle as a StatefulSet.** Single instance, with a PVC. This is right for a
demonstration and wrong for production, where the database would be an external
managed instance rather than a pod. It is a StatefulSet rather than a Deployment
because a rolling replacement that briefly ran two pods against one volume would
corrupt it.

**Storage class.** The volume claim template does not name one, so the cluster
default is used — `standard` on minikube. Name one explicitly on a cluster where
the default is not what you want.

## Tear down

```bash
kubectl delete namespace kyc-lite   # deletes the PVC and the database with it
```
