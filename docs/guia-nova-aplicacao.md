# Passo a passo: nova aplicação Java + Angular

Do zero ao deploy automático com Docker, Kubernetes, GitHub Actions e Argo CD.
Para a teoria, veja a [apostila final](apostila-final.md).

## Antes de começar: troque estes nomes

| No guia | Significado |
|---|---|
| `minha-app` | Nome do projeto, do repositório e do cluster |
| `SEU_USUARIO` | Seu usuário do GitHub, em **minúsculas** |
| `br.com.exemplo` | Seu pacote Java |

Ferramentas: Git, Java 21, Maven, Node 24 ou mais novo, Docker Desktop, kubectl, Kind e Helm.

Pouca memória no Docker: pare o cluster de estudo antes (`docker stop estudo-control-plane`).

## Estrutura final

```
minha-app/
├── backend/            Dockerfile, .dockerignore, pom.xml, src/
├── frontend/           Dockerfile, .dockerignore, nginx.conf, src/
├── compose.yaml
├── .gitignore
├── .gitattributes
├── k8s/
│   ├── kind/cluster.yaml
│   ├── app/            backend.yaml, frontend.yaml, gateway.yaml,
│   │                   namespace.yaml, kustomization.yaml
│   ├── nginx-gateway/values.yaml
│   └── argocd/application.yaml
└── .github/workflows/ci.yaml
```

---

## Passo 0: Criar o projeto

```powershell
New-Item -ItemType Directory C:\git\minha-app
```
```powershell
cd C:\git\minha-app
```
```powershell
git init -b main
```

**Backend:** em https://start.spring.io escolha Maven, Java 21, Artifact `backend`, e as
dependências **Spring Web** e **Spring Boot Actuator**. Extraia na pasta `backend`.

No `backend/pom.xml`, dentro de `<build>`, acrescente (o Dockerfile espera `app.jar`):

```xml
<finalName>app</finalName>
```

No `backend/src/main/resources/application.properties`:

```properties
server.port=8080
management.endpoints.web.exposure.include=health
management.endpoint.health.probes.enabled=true
```

Crie pelo menos um endpoint começando por `/api` e um teste.

**Frontend:**

```powershell
npx -y "@angular/cli@22" new frontend --directory frontend --defaults --skip-git --ssr=false
```

Chame o backend sempre por caminho relativo (`/api/...`).

Para desenvolver sem container, crie `frontend/proxy.conf.json` com
`{ "/api": { "target": "http://localhost:8080" } }` e, no `angular.json`, em
`architect.serve`, adicione `"options": { "proxyConfig": "proxy.conf.json" }`.

**Arquivo `.gitignore`**

```gitignore
target/
node_modules/
dist/
.angular/
.env
```

**Arquivo `.gitattributes`**

```gitattributes
mvnw text eol=lf
```

---

## Passo 1: Dockerfiles

**Arquivo `backend/Dockerfile`**

```dockerfile
# Estagio 1: compila
FROM eclipse-temurin:21-jdk-alpine AS build
WORKDIR /app
COPY .mvn/ .mvn/
COPY mvnw pom.xml ./
RUN chmod +x mvnw && ./mvnw -B dependency:go-offline
COPY src/ src/
RUN ./mvnw -B package -DskipTests

# Estagio 2: executa
FROM eclipse-temurin:21-jre-alpine
WORKDIR /app
# UID fixo, repetido depois no Kubernetes
RUN addgroup -g 10001 -S app && adduser -u 10001 -S app -G app
COPY --from=build /app/target/app.jar app.jar
USER 10001
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
```

**Arquivo `backend/.dockerignore`**

```gitignore
target/
Dockerfile
.dockerignore
```

**Arquivo `frontend/Dockerfile`**

```dockerfile
FROM node:24-alpine AS build
WORKDIR /app
COPY package.json package-lock.json ./
RUN npm ci
COPY . .
RUN npm run build

FROM nginxinc/nginx-unprivileged:stable-alpine
COPY nginx.conf /etc/nginx/conf.d/default.conf
# "frontend" e o nome do projeto no angular.json
COPY --from=build /app/dist/frontend/browser /usr/share/nginx/html
EXPOSE 8080
```

**Arquivo `frontend/.dockerignore`**

```gitignore
node_modules/
dist/
.angular/
Dockerfile
.dockerignore
```

**Arquivo `frontend/nginx.conf`**

```nginx
server {
    listen 8080;
    server_name _;
    root /usr/share/nginx/html;
    index index.html;

    # "backend" e o nome do servico no Compose e no Kubernetes
    location /api/ {
        proxy_pass http://backend:8080;
        proxy_set_header Host $host;
        proxy_set_header X-Real-IP $remote_addr;
        proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;
        proxy_set_header X-Forwarded-Proto $scheme;
    }

    location / {
        try_files $uri $uri/ /index.html;
    }
}
```

**Conferir:**

```powershell
docker build -t minha-app/backend:local ./backend
```
```powershell
docker build -t minha-app/frontend:local ./frontend
```

---

## Passo 2: Docker Compose

**Arquivo `compose.yaml`**

```yaml
name: minha-app

services:
  backend:
    build: ./backend
    image: minha-app/backend:local
    healthcheck:
      test: ["CMD", "wget", "-qO-", "http://localhost:8080/actuator/health/readiness"]
      interval: 10s
      timeout: 3s
      retries: 5
      start_period: 20s

  frontend:
    build: ./frontend
    image: minha-app/frontend:local
    ports:
      - "8081:8080"
    depends_on:
      backend:
        condition: service_healthy
```

**Conferir:**

```powershell
docker compose up --build -d --wait
```

Abra http://localhost:8081. Depois:

```powershell
docker compose down
```

**Só avance quando funcionar aqui.**

---

## Passo 3: Kubernetes

### 3.1 Arquivos

**Arquivo `k8s/kind/cluster.yaml`**

```yaml
kind: Cluster
apiVersion: kind.x-k8s.io/v1alpha4
name: minha-app
nodes:
  - role: control-plane
    extraPortMappings:
      - containerPort: 30080
        hostPort: 8090
        listenAddress: "127.0.0.1"
        protocol: TCP
```

**Arquivo `k8s/app/namespace.yaml`**

```yaml
apiVersion: v1
kind: Namespace
metadata:
  name: minha-app
```

**Arquivo `k8s/app/backend.yaml`**

```yaml
apiVersion: apps/v1
kind: Deployment
metadata:
  name: backend
spec:
  replicas: 1
  selector:
    matchLabels:
      app: backend
  template:
    metadata:
      labels:
        app: backend
    spec:
      securityContext:
        runAsNonRoot: true
        runAsUser: 10001
      containers:
        - name: backend
          image: minha-app/backend
          ports:
            - name: http
              containerPort: 8080
          resources:
            requests:
              cpu: 100m
              memory: 256Mi
            limits:
              memory: 384Mi
          startupProbe:
            httpGet:
              path: /actuator/health/liveness
              port: http
            periodSeconds: 5
            failureThreshold: 30
          livenessProbe:
            httpGet:
              path: /actuator/health/liveness
              port: http
          readinessProbe:
            httpGet:
              path: /actuator/health/readiness
              port: http
---
apiVersion: v1
kind: Service
metadata:
  name: backend
spec:
  selector:
    app: backend
  ports:
    - port: 8080
      targetPort: http
```

**Arquivo `k8s/app/frontend.yaml`**

```yaml
apiVersion: apps/v1
kind: Deployment
metadata:
  name: frontend
spec:
  replicas: 1
  selector:
    matchLabels:
      app: frontend
  template:
    metadata:
      labels:
        app: frontend
    spec:
      securityContext:
        runAsNonRoot: true
        runAsUser: 101
      containers:
        - name: frontend
          image: minha-app/frontend
          ports:
            - name: http
              containerPort: 8080
          resources:
            requests:
              cpu: 20m
              memory: 32Mi
            limits:
              memory: 64Mi
          readinessProbe:
            httpGet:
              path: /
              port: http
---
apiVersion: v1
kind: Service
metadata:
  name: frontend
spec:
  selector:
    app: frontend
  ports:
    - port: 80
      targetPort: http
```

**Arquivo `k8s/app/gateway.yaml`**

```yaml
apiVersion: gateway.networking.k8s.io/v1
kind: Gateway
metadata:
  name: minha-app
spec:
  gatewayClassName: nginx
  listeners:
    - name: http
      protocol: HTTP
      port: 80
---
apiVersion: gateway.networking.k8s.io/v1
kind: HTTPRoute
metadata:
  name: minha-app
spec:
  parentRefs:
    - name: minha-app
  rules:
    - matches:
        - path:
            type: PathPrefix
            value: /api
      backendRefs:
        - name: backend
          port: 8080
    - matches:
        - path:
            type: PathPrefix
            value: /
      backendRefs:
        - name: frontend
          port: 80
```

**Arquivo `k8s/app/kustomization.yaml`**

```yaml
apiVersion: kustomize.config.k8s.io/v1beta1
kind: Kustomization
namespace: minha-app
resources:
  - namespace.yaml
  - backend.yaml
  - frontend.yaml
  - gateway.yaml
# O CI troca o newTag a cada build
images:
  - name: minha-app/backend
    newName: ghcr.io/SEU_USUARIO/minha-app-backend
    newTag: inicial
  - name: minha-app/frontend
    newName: ghcr.io/SEU_USUARIO/minha-app-frontend
    newTag: inicial
```

**Arquivo `k8s/nginx-gateway/values.yaml`**

```yaml
nginx:
  service:
    type: NodePort
    nodePorts:
      - port: 30080
        listenerPort: 80
```

### 3.2 Criar o cluster e o Nginx de entrada

```powershell
kind create cluster --config k8s/kind/cluster.yaml --wait 180s
```
```powershell
kubectl config current-context
```

Precisa mostrar `kind-minha-app`.

```powershell
kubectl kustomize "https://github.com/nginx/nginx-gateway-fabric/config/crd/gateway-api/standard?ref=v2.9.2" | kubectl apply --server-side -f -
```
```powershell
helm install ngf oci://ghcr.io/nginx/charts/nginx-gateway-fabric --version 2.9.2 -n nginx-gateway --create-namespace -f k8s/nginx-gateway/values.yaml --wait
```

A aplicação ainda não é aplicada: as imagens serão criadas no passo 4, e quem aplica é o
Argo CD (passo 5).

---

## Passo 4: CI/CD com GitHub Actions

### 4.1 Arquivo

**Arquivo `.github/workflows/ci.yaml`**

```yaml
name: CI

on:
  push:
    branches: [main]
    tags: ["v*"]
    paths-ignore: ["**.md", "k8s/**"]
  pull_request:
    branches: [main]
  workflow_dispatch:

permissions:
  contents: read

jobs:
  testar-backend:
    runs-on: ubuntu-latest
    defaults:
      run:
        working-directory: backend
    steps:
      - uses: actions/checkout@v7
      - uses: actions/setup-java@v6
        with:
          distribution: temurin
          java-version: "21"
          cache: maven
      - run: ./mvnw -B test

  testar-frontend:
    runs-on: ubuntu-latest
    defaults:
      run:
        working-directory: frontend
    steps:
      - uses: actions/checkout@v7
      - uses: actions/setup-node@v7
        with:
          node-version: "24"
          cache: npm
          cache-dependency-path: frontend/package-lock.json
      - run: npm ci
      - run: npm test -- --watch=false

  imagens:
    needs: [testar-backend, testar-frontend]
    if: github.event_name != 'pull_request'
    runs-on: ubuntu-latest
    permissions:
      contents: read
      packages: write
    strategy:
      matrix:
        servico: [backend, frontend]
    steps:
      - uses: actions/checkout@v7
      - uses: docker/setup-buildx-action@v4
      - uses: docker/login-action@v4
        with:
          registry: ghcr.io
          username: ${{ github.actor }}
          password: ${{ secrets.GITHUB_TOKEN }}
      - id: meta
        uses: docker/metadata-action@v6
        with:
          images: ghcr.io/${{ github.repository_owner }}/minha-app-${{ matrix.servico }}
          flavor: latest=false
          tags: |
            type=sha
            type=semver,pattern={{version}}
      - uses: docker/build-push-action@v7
        with:
          context: ./${{ matrix.servico }}
          push: true
          tags: ${{ steps.meta.outputs.tags }}
          labels: ${{ steps.meta.outputs.labels }}
          cache-from: type=gha,scope=${{ matrix.servico }}
          cache-to: type=gha,mode=max,scope=${{ matrix.servico }}

  atualizar-manifestos:
    needs: imagens
    if: github.ref == 'refs/heads/main'
    runs-on: ubuntu-latest
    permissions:
      contents: write
    concurrency: atualizar-manifestos
    steps:
      - uses: actions/checkout@v7
        with:
          ref: main
      - name: Gravar a nova tag
        working-directory: k8s/app
        run: |
          TAG="sha-${GITHUB_SHA::7}"
          for servico in backend frontend; do
            kustomize edit set image "minha-app/$servico=ghcr.io/$GITHUB_REPOSITORY_OWNER/minha-app-$servico:$TAG"
          done
      - name: Commit e push
        run: |
          git config user.name "github-actions[bot]"
          git config user.email "41898282+github-actions[bot]@users.noreply.github.com"
          if git diff --quiet; then exit 0; fi
          git commit -am "deploy: imagens sha-${GITHUB_SHA::7}"
          git pull --rebase
          git push
```

### 4.2 Enviar

1. Crie em https://github.com/new um repositório **público** `minha-app`, vazio.
2. Envie:

```powershell
git add .
```
```powershell
git update-index --chmod=+x backend/mvnw
```
```powershell
git commit -m "Primeira versao"
```
```powershell
git remote add origin https://github.com/SEU_USUARIO/minha-app.git
```
```powershell
git push -u origin main
```

### 4.3 Conferir

1. Em `https://github.com/SEU_USUARIO/minha-app/actions`, todos os jobs devem ficar verdes.
2. Traga o commit do CI:
   ```powershell
   git pull --rebase
   ```
3. O `k8s/app/kustomization.yaml` deve ter `newTag: sha-...`.
4. Em **Packages**, no seu perfil, os dois pacotes precisam estar **públicos**
   (Package settings, Change visibility).

---

## Passo 5: Argo CD

### 5.1 Instalar

```powershell
kubectl create namespace argocd
```
```powershell
kubectl apply -n argocd --server-side --force-conflicts -f https://raw.githubusercontent.com/argoproj/argo-cd/v3.6.7/manifests/install.yaml
```
```powershell
kubectl -n argocd wait --for=condition=Available deployment --all --timeout=420s
```

### 5.2 Ligar ao repositório

**Arquivo `k8s/argocd/application.yaml`**

```yaml
apiVersion: argoproj.io/v1alpha1
kind: Application
metadata:
  name: minha-app
  namespace: argocd
spec:
  project: default
  source:
    repoURL: https://github.com/SEU_USUARIO/minha-app.git
    targetRevision: main
    path: k8s/app
  destination:
    server: https://kubernetes.default.svc
    namespace: minha-app
  syncPolicy:
    automated:
      prune: true
      selfHeal: true
```

```powershell
kubectl apply -f k8s/argocd/application.yaml
```
```powershell
kubectl -n argocd get application minha-app
```

Esperado após alguns minutos: `Synced` e `Healthy`. Abra http://localhost:8090.

Guarde o arquivo no Git:

```powershell
git add k8s/argocd
```
```powershell
git commit -m "Application do Argo CD"
```
```powershell
git push
```

### 5.3 Painel

```powershell
kubectl -n argocd port-forward service/argocd-server 8443:443
```

Em outro terminal:

```powershell
kubectl -n argocd get secret argocd-initial-admin-secret -o jsonpath='{.data.password}' | ForEach-Object { [Text.Encoding]::UTF8.GetString([Convert]::FromBase64String($_)) }
```

Acesse https://localhost:8443 com o usuário `admin`.

---

## Depois de pronto: o dia a dia

1. Alterar o código.
2. `git pull --rebase`
3. `git add .` e `git commit -m "..."`
4. `git push`
5. Acompanhar o Actions e o Argo CD.

## Lista de conferência

- [ ] Testes passam localmente
- [ ] `docker compose up` funciona
- [ ] `package-lock.json` e `mvnw` estão no Git
- [ ] `SEU_USUARIO` foi trocado em `kustomization.yaml` e `application.yaml`
- [ ] Actions todo verde
- [ ] Pacotes públicos
- [ ] Argo CD `Synced` e `Healthy`

## Erros comuns

| Sintoma | Causa provável |
|---|---|
| Build: `app.jar` não encontrado | Faltou `<finalName>app</finalName>` |
| Build: `dist/frontend/browser` não encontrado | Nome do projeto Angular diferente de `frontend` |
| `./mvnw: Permission denied` | Faltou o `update-index --chmod=+x` |
| `invalid reference format` | Usuário com letra maiúscula no nome da imagem |
| `ImagePullBackOff` | Pacote privado, ou o CI ainda não gravou a tag |
| `port is already allocated` | Porta 8081 ou 8090 em uso |
| Push recusado | Faltou `git pull --rebase` |
