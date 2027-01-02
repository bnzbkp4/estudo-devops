# Apostila final: do código ao cluster

Java (Spring Boot) + Angular, Docker, Kubernetes (Kind), Nginx, GitHub Actions e Argo CD.

Reúne a teoria e a prática feita no projeto `estudo-devops`. Comandos para PowerShell,
a partir de `C:\git\estudo-devops`, salvo indicação.

## Sumário

1. [Visão geral e diagramas](#1-visão-geral-e-diagramas)
2. [A aplicação](#2-a-aplicação)
3. [Containers: teoria](#3-containers-teoria)
4. [Dockerfile](#4-dockerfile)
5. [Docker Compose e redes](#5-docker-compose-e-redes)
6. [Comandos Docker](#6-comandos-docker)
7. [Kubernetes: teoria](#7-kubernetes-teoria)
8. [Kind](#8-kind)
9. [Os manifestos do projeto](#9-os-manifestos-do-projeto)
10. [Comandos kubectl](#10-comandos-kubectl)
11. [Nginx](#11-nginx)
12. [CI com GitHub Actions](#12-ci-com-github-actions)
13. [GitOps com Argo CD](#13-gitops-com-argo-cd)
14. [O que foi feito na prática](#14-o-que-foi-feito-na-prática)
15. [Recriar do zero](#15-recriar-do-zero)
16. [Diagnóstico](#16-diagnóstico)
17. [Glossário e exercícios](#17-glossário-e-exercícios)

---

## 1. Visão geral e diagramas

### 1.1 Do commit ao navegador

```mermaid
flowchart LR
    DEV["Você<br/>código em C:\git\estudo-devops"] -->|git push| GH["GitHub<br/>repositório estudo-devops"]
    GH -->|dispara| CI["GitHub Actions<br/>testes e build"]
    CI -->|docker push| REG[("GHCR<br/>imagens")]
    CI -->|commit da nova tag| GH
    ARGO["Argo CD<br/>dentro do cluster"] -->|lê k8s/app| GH
    ARGO -->|aplica| K8S["Cluster Kind<br/>namespace estudo"]
    REG -->|download da imagem| K8S
    USER["Navegador"] -->|localhost:8088| K8S
```

Repare no sentido das setas: o CI **nunca** acessa o cluster. É o Argo CD, de dentro do
cluster, que busca o que mudou.

### 1.2 O caminho de uma requisição no Kubernetes

```mermaid
flowchart TB
    B["Navegador<br/>http://localhost:8088"] --> W["Windows 127.0.0.1:8088"]
    W -->|extraPortMappings| N["Nó do Kind: porta 30080<br/>(um container Docker)"]
    N -->|Service NodePort estudo-nginx| GW["Pod estudo-nginx<br/>Nginx de entrada, porta 80"]
    GW -->|"caminho /api"| BE["Pods backend (2)<br/>Spring Boot :8080"]
    GW -->|"caminho /"| FE["Pod frontend<br/>Nginx :8080 + Angular"]
    CM["ConfigMap backend-config<br/>APP_VERSAO=kubernetes"] -.->|variável de ambiente| BE
    CTRL["NGINX Gateway Fabric<br/>(controlador)"] -.->|gera a configuração| GW
    GWR["Gateway + HTTPRoute"] -.->|lidos por| CTRL
```

### 1.3 O mesmo caminho em texto

```
┌──────────────────────── Windows 11 ─────────────────────────────────────────┐
│ Navegador ── http://localhost:8088                                          │
│ ┌──────────────── Docker Desktop (Linux via WSL 2) ───────────────────────┐ │
│ │ ┌──────── container "estudo-control-plane" = nó do Kubernetes ────────┐ │ │
│ │ │  :30080                                                             │ │ │
│ │ │    │                                                                │ │ │
│ │ │  namespace estudo                                                   │ │ │
│ │ │    ▼                                                                │ │ │
│ │ │  [pod estudo-nginx]──/────> [pod frontend: Nginx + Angular]         │ │ │
│ │ │    │                                                                │ │ │
│ │ │    └──────────────/api────> [pod backend 1: Java]                   │ │ │
│ │ │                             [pod backend 2: Java]                   │ │ │
│ │ │                                                                     │ │ │
│ │ │  namespace argocd         [Argo CD] ── lê o GitHub                  │ │ │
│ │ │  namespace nginx-gateway  [NGINX Gateway Fabric]                    │ │ │
│ │ └─────────────────────────────────────────────────────────────────────┘ │ │
│ └─────────────────────────────────────────────────────────────────────────┘ │
└─────────────────────────────────────────────────────────────────────────────┘
```

### 1.4 O que acontece quando você abre a página

```mermaid
sequenceDiagram
    participant N as Navegador
    participant G as Nginx de entrada
    participant F as Frontend (Nginx)
    participant B as Backend (Java)
    N->>G: GET /
    G->>F: GET /
    F-->>N: index.html
    N->>G: GET /main-XXXX.js
    G->>F: arquivo estático
    F-->>N: JavaScript do Angular
    Note over N: O Angular executa no navegador
    N->>G: GET /api/mensagem
    G->>B: GET /api/mensagem
    B-->>N: {"mensagem":"Ola do backend!","versao":"kubernetes"}
```

### 1.5 Os três ambientes

| Ambiente | Endereço | Quem repassa `/api` | `versao` exibida |
|---|---|---|---|
| Desenvolvimento | http://localhost:4200 | Proxy do Angular (`proxy.conf.json`) | `local` |
| Docker Compose | http://localhost:8081 | Nginx do front | `compose` |
| Kubernetes | http://localhost:8088 | Nginx de entrada | `kubernetes` |

O código é o mesmo nos três. Só muda a configuração em volta.

### 1.6 Pastas do projeto

```
estudo-devops/
├── backend/               Spring Boot + Dockerfile
├── frontend/              Angular + Dockerfile + nginx.conf
├── compose.yaml           os dois containers no seu PC
├── k8s/
│   ├── kind/              definição do cluster
│   ├── app/               o que o Argo CD aplica
│   ├── nginx-gateway/     opções do Helm
│   └── argocd/            a Application
├── .github/workflows/     CI
└── docs/                  apostilas
```

---

## 2. A aplicação

| Parte | Tecnologia | O que faz |
|---|---|---|
| Backend | Java 21, Spring Boot 4.2.1 | `GET /api/mensagem` e `/actuator/health` |
| Frontend | Angular 22 | Uma tela que mostra a mensagem e a versão |

O `actuator` fornece dois endereços de saúde, usados por Docker e Kubernetes:

| Endereço | Pergunta que responde |
|---|---|
| `/actuator/health/liveness` | A aplicação está viva ou travou? |
| `/actuator/health/readiness` | Já pode receber requisições? |

O Angular chama `/api/mensagem` com **caminho relativo**, sem host. Assim a mesma imagem
funciona em qualquer ambiente e não há problema de CORS.

---

## 3. Containers: teoria

### 3.1 O problema

"Na minha máquina funciona." Versões diferentes de Java, Node ou bibliotecas fazem o mesmo
código se comportar de formas diferentes. O container empacota a aplicação junto com o
ambiente de que ela precisa.

### 3.2 Container não é máquina virtual

```
   Máquina virtual                      Container
┌────────┬────────┐               ┌────────┬────────┐
│ App A  │ App B  │               │ App A  │ App B  │
│ Libs   │ Libs   │               │ Libs   │ Libs   │
│ Kernel │ Kernel │               ├────────┴────────┤
├────────┴────────┤               │  Kernel Linux   │ <- compartilhado
│   Hipervisor    │               ├─────────────────┤
│    Hardware     │               │    Hardware     │
└─────────────────┘               └─────────────────┘
```

Um container é um **processo comum do Linux** com visão isolada e recursos limitados. Por
isso inicia em segundos. No Windows, o Docker Desktop mantém o kernel Linux pelo WSL 2.

### 3.3 Namespaces: o que o processo enxerga

Recurso do kernel que dá a cada container a sua própria visão do sistema.

| Namespace | Isola | Efeito prático |
|---|---|---|
| `pid` | Processos | O Java é o processo número 1 e não vê os outros |
| `net` | Rede | Interfaces, IP e portas próprios: dois containers usam a 8080 |
| `mnt` | Montagens | Disco próprio |
| `uts` | Nome do host | Cada container tem o seu |
| `ipc` | Comunicação entre processos | Memória compartilhada separada |
| `user` | Usuários | Pode mapear o root do container para um usuário comum (opcional) |
| `cgroup` | Visão dos cgroups | O container vê só o próprio grupo |

### 3.4 Cgroups: quanto o processo pode usar

*Control groups* limitam e medem recursos.

| Recurso | Quando passa do limite |
|---|---|
| Memória | O kernel encerra o processo (`OOMKilled`) |
| CPU | O processo é desacelerado, não encerrado |
| Número de processos (`pids`) | Não consegue criar novos |

No projeto, o `resources` do Kubernetes vira configuração de cgroup:

```yaml
resources:
  requests: { cpu: 100m, memory: 256Mi }   # reserva usada para escolher o nó
  limits:   { memory: 384Mi }              # teto aplicado pelo cgroup
```

`100m` = 0,1 de um núcleo.

**Resumo:** namespaces controlam o que se **vê**; cgroups controlam quanto se **usa**.

### 3.5 Experimente

Com o Docker ligado:

```powershell
docker run --rm --memory 100m alpine cat /sys/fs/cgroup/memory.max
```

Mostra o limite em bytes (104857600).

```powershell
docker run --rm alpine ps
```

O container enxerga apenas o próprio processo.

### 3.6 Imagem, camadas e registry

- **Imagem:** arquivos (executáveis, bibliotecas, aplicação) mais metadados. É imutável.
- **Camada:** o conjunto de mudanças de uma instrução. Camadas são reaproveitadas.
- **Container:** a imagem em execução, com uma camada gravável descartável.
- **Registry:** onde as imagens são guardadas (Docker Hub, GHCR).
- **Tag:** rótulo de uma imagem (`sha-9075657`). Evite `latest`: não diz qual código é.
- **Volume:** pasta que sobrevive à remoção do container (para bancos de dados).

Nome completo de uma imagem:

```
ghcr.io / bnzbkp4 / estudo-devops-backend : sha-9075657
registry   dono        repositório             tag
```

---

## 4. Dockerfile

### 4.1 Por que é necessário

O Docker não sabe como compilar ou executar o seu projeto. O Dockerfile é a **receita**
escrita e versionada: qualquer máquina obtém a mesma imagem, sem instalar Java ou Node.

### 4.2 Instruções principais

| Instrução | Função |
|---|---|
| `FROM` | Imagem base (baixada se não existir) |
| `WORKDIR` | Pasta de trabalho |
| `COPY` | Copia arquivos para a imagem |
| `RUN` | Executa um comando **durante o build** |
| `ENV` | Variável de ambiente |
| `USER` | Usuário que executa |
| `EXPOSE` | Documenta a porta (não publica) |
| `ENTRYPOINT` / `CMD` | Comando executado **quando o container inicia** |

### 4.3 Backend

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
RUN addgroup -S app && adduser -S app -G app
COPY --from=build /app/target/app.jar app.jar
USER app
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
```

### 4.4 Frontend

```dockerfile
FROM node:24-alpine AS build
WORKDIR /app
COPY package.json package-lock.json ./
RUN npm ci
COPY . .
RUN npm run build

FROM nginxinc/nginx-unprivileged:stable-alpine
COPY nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=build /app/dist/frontend/browser /usr/share/nginx/html
EXPOSE 8080
```

### 4.5 Três ideias importantes

1. **Multi-stage:** o JDK e o Node ficam no estágio de build. A imagem final é menor e tem
   menos coisas que possam ter falhas de segurança.
2. **Ordem e cache:** dependências antes do código. Mudar um `.java` não baixa tudo de novo.
3. **Sem root:** se a aplicação for invadida, o invasor tem menos poder.

O `.dockerignore` impede que `node_modules/` e `target/` da sua máquina entrem no build.

---

## 5. Docker Compose e redes

### 5.1 Por que é necessário

Sem o Compose, subir o projeto exige criar a rede, construir duas imagens e rodar dois
containers na ordem certa. O `compose.yaml` declara tudo isso, e um comando executa.

```yaml
name: estudo-devops
services:
  backend:
    build: ./backend
    image: estudo-devops/backend:local
    environment:
      APP_VERSAO: compose
    healthcheck:
      test: ["CMD", "wget", "-qO-", "http://localhost:8080/actuator/health/readiness"]
      interval: 10s
      timeout: 3s
      retries: 5
      start_period: 20s
  frontend:
    build: ./frontend
    image: estudo-devops/frontend:local
    ports:
      - "8081:8080"
    depends_on:
      backend:
        condition: service_healthy
```

| Chave | Função |
|---|---|
| `build` | Pasta com o Dockerfile (o contexto do build) |
| `image` | Nome da imagem gerada |
| `environment` | Variáveis de ambiente |
| `healthcheck` | Como saber se a aplicação responde |
| `ports` | `porta do PC:porta do container` |
| `depends_on` | O front só sobe com o backend saudável |

### 5.2 Rede

Containers na mesma rede criada pelo usuário se encontram **pelo nome** (DNS interno). O
Compose cria a rede sozinho. Por isso o `nginx.conf` pode usar `http://backend:8080`.

```
Navegador -> localhost:8081 -> frontend ──rede──> backend (sem porta publicada)
```

### 5.3 Sem Compose

```powershell
docker network create estudo-net
```
```powershell
docker build -t estudo-devops/backend:local ./backend
```
```powershell
docker build -t estudo-devops/frontend:local ./frontend
```
```powershell
docker run -d --name backend --network estudo-net -e APP_VERSAO=manual estudo-devops/backend:local
```
```powershell
docker run -d --name frontend --network estudo-net -p 8081:8080 estudo-devops/frontend:local
```

---

## 6. Comandos Docker

### Imagens

| Comando | Função |
|---|---|
| `docker build -t nome:tag pasta` | Cria uma imagem |
| `docker images` | Lista imagens |
| `docker pull nome:tag` | Baixa do registry |
| `docker push nome:tag` | Envia ao registry (exige login) |
| `docker history nome:tag` | Mostra as camadas |
| `docker image inspect nome:tag` | Detalhes e metadados |
| `docker rmi nome:tag` | Remove a imagem |

### Containers

| Comando | Função |
|---|---|
| `docker run -d --name x imagem` | Cria e inicia em segundo plano |
| `docker ps` / `docker ps -a` | Em execução / todos |
| `docker logs -f x` | Acompanha os logs |
| `docker exec -it x sh` | Terminal dentro do container |
| `docker stop x` / `docker start x` | Para / retoma |
| `docker rm x` | Remove um container parado |
| `docker stats` | Uso de CPU e memória |
| `docker inspect x` | Detalhes em JSON |

### Redes, volumes e limpeza

| Comando | Função |
|---|---|
| `docker network ls` | Lista redes |
| `docker network inspect x` | Quem está na rede |
| `docker volume ls` | Lista volumes |
| `docker system df` | Espaço ocupado |
| `docker system prune` | **Apaga** containers parados, redes sem uso, imagens soltas e cache |

> **Cuidado:** um cluster Kind parado é um container parado. O `docker system prune` o
> apaga junto. Confira com `docker ps -a` antes.

### Compose

| Comando | Função |
|---|---|
| `docker compose up --build -d --wait` | Constrói, sobe e espera ficar saudável |
| `docker compose ps` | Estado |
| `docker compose logs -f` | Logs |
| `docker compose exec backend sh` | Entra no container |
| `docker compose down` | Para e remove containers e rede |
| `docker compose config` | Mostra o arquivo final e valida |

---

## 7. Kubernetes: teoria

### 7.1 Por que usar

O Compose sobe containers em uma máquina. O Kubernetes **mantém** aplicações em várias
máquinas: reinicia o que cai, cria réplicas, atualiza sem parar e distribui a carga.

A ideia central é o **estado desejado**: você declara "quero 2 backends", e controladores
trabalham sem parar para que a realidade seja essa.

### 7.2 Arquitetura

```mermaid
flowchart TB
    K["kubectl (seu PC)"] -->|HTTPS| API
    subgraph CP["Control plane"]
      API["API Server"]
      ETCD[("etcd<br/>estado do cluster")]
      SCH["Scheduler"]
      CM["Controller Manager"]
      API --- ETCD
      SCH --> API
      CM --> API
    end
    subgraph NODE["Nó"]
      KL["kubelet"]
      RT["containerd + runc"]
      KP["kube-proxy"]
      P["Pods"]
      KL --> RT --> P
    end
    KL --> API
    KP --> API
```

| Componente | Função |
|---|---|
| API Server | Única porta de entrada do cluster |
| etcd | Banco com o estado desejado e atual |
| Scheduler | Escolhe o nó de cada pod |
| Controller Manager | Compara desejado com atual e corrige |
| kubelet | Agente do nó: garante os containers dos pods |
| containerd | Baixa imagens e executa containers |
| kube-proxy | Faz os Services encaminharem para os pods |
| CoreDNS | Resolve nomes como `backend` |

No Kind há um nó só, que faz os dois papéis.

### 7.3 Como o Kubernetes se liga aos containers

```mermaid
flowchart LR
    A["kubectl apply<br/>ou Argo CD"] --> B["API Server<br/>grava o Deployment"]
    B --> C["Controlador cria<br/>ReplicaSet e Pods"]
    C --> D["Scheduler<br/>escolhe o nó"]
    D --> E["kubelet"]
    E -->|interface CRI| F["containerd"]
    F --> G["baixa a imagem"]
    F --> H["runc cria o processo<br/>com namespaces e cgroups"]
```

O Kubernetes **não usa o seu Docker** para rodar os pods: dentro do nó há o `containerd`.
A imagem é a mesma, porque segue o padrão OCI. O `docker build` cria; o `containerd` executa.

### 7.4 Objetos

| Objeto | Função |
|---|---|
| Pod | Menor unidade: um ou mais containers com a mesma rede |
| ReplicaSet | Mantém N cópias de um pod (criado pelo Deployment) |
| Deployment | Atualizações graduais e histórico |
| Service | Nome e IP fixos para pods que mudam |
| ConfigMap / Secret | Configuração / dados sensíveis (o Secret é só codificado, não cifrado, por padrão) |
| Namespace | Separação lógica |
| Gateway / HTTPRoute | Entrada do tráfego externo |

```
Deployment ──> ReplicaSet ──> Pod ──> Container(s)
Service ──(labels app=backend)──> Pods
```

### 7.5 kubectl

É o cliente de linha de comando. Ele lê o arquivo `~/.kube/config`, que guarda os clusters
e o **contexto** atual, e fala com o API Server. Você tem dois clusters (`lab` e `estudo`):
confira o contexto antes de alterar algo.

```powershell
kubectl config current-context
```

---

## 8. Kind

*Kubernetes IN Docker*: cada nó do cluster é um container. Serve para estudo e testes, não
para produção.

```yaml
kind: Cluster
apiVersion: kind.x-k8s.io/v1alpha4
name: estudo
nodes:
  - role: control-plane
    extraPortMappings:
      - containerPort: 30080
        hostPort: 8088
        listenAddress: "127.0.0.1"
        protocol: TCP
```

O `extraPortMappings` liga a porta 8088 do Windows à 30080 do nó. Só pode ser definido na
criação do cluster.

| Comando | Função |
|---|---|
| `kind get clusters` | Lista os clusters |
| `kind create cluster --config k8s/kind/cluster.yaml --wait 180s` | Cria |
| `kind load docker-image IMAGEM --name estudo` | Copia uma imagem local para o nó |
| `kind get nodes --name estudo` | Lista os nós |
| `kind export logs --name estudo` | Exporta logs para diagnóstico |
| `kind delete cluster --name estudo` | Apaga o cluster |
| `docker stop estudo-control-plane` | Pausa o cluster |
| `docker start estudo-control-plane` | Retoma |

---

## 9. Os manifestos do projeto

Todo manifesto tem quatro partes:

```yaml
apiVersion: apps/v1     # versão da API
kind: Deployment        # tipo de objeto
metadata:               # nome e rótulos
  name: backend
spec:                   # estado desejado
  replicas: 2
```

| Arquivo | Conteúdo |
|---|---|
| `namespace.yaml` | Namespace `estudo` |
| `backend.yaml` | ConfigMap, Deployment (2 réplicas) e Service |
| `frontend.yaml` | Deployment (1 réplica) e Service |
| `gateway.yaml` | Gateway e HTTPRoute |
| `kustomization.yaml` | Reúne os arquivos e define as imagens |

### Campos do backend

| Campo | Função |
|---|---|
| `selector.matchLabels` | Quais pods pertencem ao Deployment |
| `securityContext` | Não roda como root |
| `envFrom` | ConfigMap vira variável de ambiente |
| `requests` e `limits` | Reserva e teto de recursos |
| `startupProbe` | Dá tempo ao Java para iniciar (até 30 x 5 s) |
| `livenessProbe` | Falhou: reinicia o container |
| `readinessProbe` | Falhou: tira o pod do tráfego |
| `Service.port` e `targetPort` | Porta do Service e porta do pod |

### Kustomize

Troca valores sem editar os Deployments. Neles a imagem é `estudo-devops/backend:local`;
o `kustomization.yaml` a substitui:

```yaml
images:
- name: estudo-devops/backend
  newName: ghcr.io/bnzbkp4/estudo-devops-backend
  newTag: sha-9075657
```

```powershell
kubectl kustomize k8s/app
```

Mostra o resultado final sem aplicar.

---

## 10. Comandos kubectl

Use `-n estudo` para o namespace do projeto.

### Consultar

| Comando | Função |
|---|---|
| `kubectl get nodes` | Nós |
| `kubectl -n estudo get pods -o wide` | Pods com IP e nó |
| `kubectl -n estudo get deployments,services` | Deployments e Services |
| `kubectl -n estudo describe pod NOME` | Detalhes e **eventos** |
| `kubectl -n estudo logs deployment/backend -f` | Logs |
| `kubectl -n estudo logs NOME --previous` | Logs do container que caiu |
| `kubectl -n estudo get events --sort-by=.lastTimestamp` | Eventos em ordem |
| `kubectl -n estudo get endpointslices` | Para onde cada Service aponta |
| `kubectl explain deployment.spec.replicas` | Documentação de um campo |

### Alterar

| Comando | Função |
|---|---|
| `kubectl apply -k k8s/app` | Aplica os manifestos |
| `kubectl -n estudo scale deployment/frontend --replicas=2` | Escala |
| `kubectl -n estudo rollout status deployment/backend` | Acompanha a atualização |
| `kubectl -n estudo rollout restart deployment/backend` | Reinicia sem parar |
| `kubectl -n estudo rollout history deployment/backend` | Histórico |
| `kubectl -n estudo rollout undo deployment/backend` | Volta uma versão |
| `kubectl -n estudo delete pod NOME` | Apaga (o Deployment recria) |

### Acessar

| Comando | Função |
|---|---|
| `kubectl -n estudo exec -it deployment/backend -- sh` | Terminal no pod |
| `kubectl -n estudo port-forward service/frontend 8082:80` | Túnel para um Service |

> Com o Argo CD ativo, mudanças manuais (`scale`, `delete`, `undo`) são desfeitas. Mude no Git.

---

## 11. Nginx

### 11.1 O que é

Um servidor web muito usado para três funções: **entregar arquivos**, **proxy reverso**
(receber a requisição e repassar a outro servidor) e **balancear carga**.

### 11.2 Os dois Nginx do projeto

| | Nginx do front | Nginx de entrada |
|---|---|---|
| Função | Entrega o Angular | Decide o destino pelo caminho |
| Configuração | `frontend/nginx.conf` (à mão) | Gerada a partir de `Gateway` e `HTTPRoute` |
| Onde roda | Compose e Kubernetes | Só no Kubernetes |

### 11.3 Estrutura da configuração

```
nginx.conf principal
└── http { }
    └── include conf.d/*.conf
        └── server { }          <- um site (porta e nome)
            └── location { }    <- regra por caminho
```

Nosso arquivo contém só o bloco `server`, porque é incluído dentro do `http`.

```nginx
server {
    listen 8080;
    server_name _;

    root /usr/share/nginx/html;
    index index.html;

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

| Diretiva | Função |
|---|---|
| `listen` | Porta (acima de 1024, pois roda sem root) |
| `server_name` | Nome do site; `_` é um nome qualquer, e este é o único `server` |
| `root` / `index` | Pasta dos arquivos e arquivo padrão |
| `location /api/` | Regra para o que começa com `/api/`; vence a `/` por ser mais longa |
| `proxy_pass` | Repassa a requisição |
| `proxy_set_header` | Preserva host, IP e protocolo originais |
| `try_files` | Tenta o arquivo, depois a pasta, senão `index.html` |

**Detalhe:** em `proxy_pass http://backend:8080;` (sem caminho no final), o backend recebe
`/api/mensagem` inteiro. Com uma barra no final, o prefixo `/api/` seria removido.

### 11.4 Como alterar e testar

1. Editar `frontend/nginx.conf`.
2. Reconstruir e subir:
   ```powershell
   docker compose up --build -d --wait
   ```
3. Validar a configuração:
   ```powershell
   docker compose exec frontend nginx -t
   ```
4. Ver a configuração carregada:
   ```powershell
   docker compose exec frontend nginx -T
   ```

### 11.5 Nginx de entrada (Gateway API)

```yaml
kind: Gateway            # a porta: HTTP 80, classe "nginx"
kind: HTTPRoute          # /api -> backend:8080    / -> frontend:80
```

O **NGINX Gateway Fabric** observa esses objetos, cria o pod `estudo-nginx` e escreve a
configuração dele, enviando o tráfego aos pods que estão por trás de cada Service.

Instalação:

```powershell
kubectl kustomize "https://github.com/nginx/nginx-gateway-fabric/config/crd/gateway-api/standard?ref=v2.9.2" | kubectl apply --server-side -f -
```
```powershell
helm install ngf oci://ghcr.io/nginx/charts/nginx-gateway-fabric --version 2.9.2 -n nginx-gateway --create-namespace -f k8s/nginx-gateway/values.yaml --wait
```

O `values.yaml` usa `NodePort` 30080, porque o Kind não tem balanceador de carga.

**Helm** é o gerenciador de pacotes do Kubernetes: um *chart* é o pacote, e `-f` informa as
suas opções.

Ver a configuração gerada:

```powershell
kubectl -n estudo exec deployment/estudo-nginx -- nginx -T
```

O `ingress-nginx`, comum em tutoriais antigos, foi descontinuado.

---

## 12. CI com GitHub Actions

**CI** (integração contínua): a cada mudança, testar e empacotar automaticamente.

O workflow constrói **imagens**. Ele **não** sobe containers nem acessa o Kubernetes: só
grava no Git qual imagem deve rodar.

### 12.1 Fluxo

```mermaid
flowchart LR
    P["push na main"] --> TB["testar-backend"]
    P --> TF["testar-frontend"]
    TB --> I["imagens<br/>(backend e frontend)"]
    TF --> I
    I --> M["atualizar-manifestos<br/>commit da tag"]
```

### 12.2 Quando dispara

```yaml
on:
  push:
    branches: [main]
    tags: ["v*"]
    paths-ignore: ["**.md", "k8s/**"]
  pull_request:
    branches: [main]
  workflow_dispatch:
```

| Evento | Testa | Publica imagem | Atualiza o ambiente |
|---|---|---|---|
| Push na `main` (código) | Sim | Sim | Sim |
| Tag `v1.0.0` | Sim | Sim | Não |
| Pull request | Sim | Não | Não |
| Só `.md` ou `k8s/` | Não dispara | | |

### 12.3 Testes

```yaml
testar-backend:
  runs-on: ubuntu-latest            # máquina limpa do GitHub
  defaults:
    run:
      working-directory: backend
  steps:
    - uses: actions/checkout@v7     # baixa o código
    - uses: actions/setup-java@v6   # instala o Java 21
      with:
        distribution: temurin
        java-version: "21"
        cache: maven
    - run: ./mvnw -B test
```

O do frontend é igual em formato: Node 24, `npm ci` e `npm test -- --watch=false`.

### 12.4 Imagens

```yaml
imagens:
  needs: [testar-backend, testar-frontend]   # só se os testes passarem
  if: github.event_name != 'pull_request'
  permissions:
    contents: read
    packages: write                          # publicar no GHCR
  strategy:
    matrix:
      servico: [backend, frontend]           # o job roda duas vezes
```

| Passo | Função |
|---|---|
| `setup-buildx-action` | Prepara o construtor |
| `login-action` | Entra no GHCR com o `GITHUB_TOKEN`, criado a cada execução |
| `metadata-action` | Calcula as tags (`sha-xxxxxxx` ou a versão) |
| `build-push-action` | Constrói com o mesmo Dockerfile e publica |

### 12.5 Atualizar os manifestos

```yaml
atualizar-manifestos:
  needs: imagens
  if: github.ref == 'refs/heads/main'
  permissions:
    contents: write                   # único job que escreve no repositório
  concurrency: atualizar-manifestos   # um de cada vez
  steps:
    # checkout da main, depois:
    - run: kustomize edit set image "estudo-devops/$servico=ghcr.io/$OWNER/estudo-devops-$servico:$TAG"
    # git commit, git pull --rebase, git push
```

O trecho acima é resumido. O arquivo completo está em `.github/workflows/ci.yaml`.

Não há laço infinito: commits feitos com o `GITHUB_TOKEN` não disparam outro workflow.

**Consequência para você:** antes de cada `git push`, rode `git pull --rebase`.

### 12.6 Publicar uma versão

```powershell
git tag -a v0.1.0 -m "Versao 0.1.0"
```
```powershell
git push origin v0.1.0
```

---

## 13. GitOps com Argo CD

### 13.1 Ideia

O Git é a **única fonte da verdade**. Um agente no cluster compara o Git com a realidade e
corrige as diferenças. Vantagens: histórico de cada mudança, rollback com `git revert` e o
CI sem credenciais do cluster.

### 13.2 Componentes

| Componente | Função |
|---|---|
| `argocd-repo-server` | Clona o repositório e gera o YAML |
| `argocd-application-controller` | Compara e sincroniza |
| `argocd-server` | Interface web e API |
| `argocd-redis` | Cache |

Dex, ApplicationSet e Notifications foram desligados para poupar memória.

### 13.3 Instalar

```powershell
kubectl create namespace argocd
```
```powershell
kubectl apply -n argocd --server-side --force-conflicts -f https://raw.githubusercontent.com/argoproj/argo-cd/v3.6.7/manifests/install.yaml
```
```powershell
kubectl -n argocd wait --for=condition=Available deployment --all --timeout=420s
```
```powershell
kubectl -n argocd scale deployment argocd-dex-server argocd-applicationset-controller argocd-notifications-controller --replicas=0
```
```powershell
kubectl apply -f k8s/argocd/application.yaml
```

### 13.4 A Application

```yaml
spec:
  project: default
  source:
    repoURL: https://github.com/bnzbkp4/estudo-devops.git
    targetRevision: main        # branch observada
    path: k8s/app               # pasta com os manifestos
  destination:
    server: https://kubernetes.default.svc   # o próprio cluster
    namespace: estudo
  syncPolicy:
    automated:
      prune: true               # remove o que saiu do Git
      selfHeal: true            # desfaz mudanças manuais
```

O Argo CD consulta o Git periodicamente (cerca de 3 minutos). O botão `Refresh` antecipa.

### 13.5 Abrir o painel

Deixe rodando:

```powershell
kubectl -n argocd port-forward service/argocd-server 8443:443
```

Em outro terminal, leia a senha:

```powershell
kubectl -n argocd get secret argocd-initial-admin-secret -o jsonpath='{.data.password}' | ForEach-Object { [Text.Encoding]::UTF8.GetString([Convert]::FromBase64String($_)) }
```

Abra https://localhost:8443, aceite o certificado local e entre como `admin`.

### 13.6 Ler o painel

| Estado | Significado |
|---|---|
| `Synced` / `OutOfSync` | Cluster igual / diferente do Git |
| `Healthy` | Tudo funcionando |
| `Progressing` | Atualização em andamento |
| `Degraded` | Algo falhou (veja os eventos do pod) |
| `Missing` | O recurso deveria existir e não existe |

### 13.7 Rollback

```powershell
git pull --rebase
```
```powershell
git log --oneline -5
```
```powershell
git revert --no-edit HASH
```
```powershell
git push origin main
```

`HASH` é o do commit `deploy: imagens sha-...`. O CI não roda, porque só `k8s/` mudou. O
próximo push de código publica a versão mais recente de novo.

---

## 14. O que foi feito na prática

| Tag | Etapa | Entrega | Verificado |
|---|---|---|---|
| `etapa-0` | Preparação | Repositório e estrutura | Push no GitHub |
| `etapa-1` | Aplicação | API e tela | Testes e navegador |
| `etapa-2` | Containers | Dockerfiles, Nginx, Compose | Compose e `docker run` |
| `etapa-3` | Kubernetes | Cluster e manifestos | Autocura, escala, restart |
| `etapa-4` | Entrada | Gateway API | http://localhost:8088 |
| `etapa-5` | CI | Imagens no GHCR | Execução com sucesso |
| `etapa-6` | GitOps | Argo CD | Deploy, drift e rollback |

Para ver o projeto como estava em uma etapa:

```powershell
git switch --detach etapa-2
```
```powershell
git switch main
```

### Problemas reais e soluções

| Problema | Causa | Solução |
|---|---|---|
| `500 ... dockerDesktopLinuxEngine` | Motor do Docker parado | `docker desktop start` |
| Angular CLI recusou o Node 26 | CLI 21 não suporta | `npx @angular/cli@22` |
| `Unable to establish loopback connection` | Java no Windows e pasta temporária | `-Djdk.net.unixdomain.tmpdir=C:\Users\Public` |
| `ERR_CONNECTION_REFUSED` na 8443 | `port-forward` não estava rodando | Abrir o túnel |
| `ingress-nginx` descontinuado | Fim do projeto | Gateway API |

---

## 15. Recriar do zero

Esta sequência reúne os passos usados, mas não foi executada de uma vez, do zero.

1. Ligar o Docker:
   ```powershell
   docker desktop start
   ```
2. Apagar o cluster antigo, se existir (apaga tudo o que está nele):
   ```powershell
   kind delete cluster --name estudo
   ```
3. Criar o cluster:
   ```powershell
   kind create cluster --config k8s/kind/cluster.yaml --wait 180s
   ```
4. Instalar Gateway API e NGINX Gateway Fabric (seção 11.5).
5. Instalar o Argo CD e criar a Application (seção 13.3).
6. Conferir e testar:
   ```powershell
   kubectl -n argocd get application estudo
   ```
   ```powershell
   curl.exe -i http://localhost:8088/api/mensagem
   ```

Não é preciso `kind load`: as imagens vêm do GHCR.

---

## 16. Diagnóstico

Siga de fora para dentro:

```
1. Docker ligado?            docker desktop status
2. Nó ligado?                docker ps
3. Pods prontos?             kubectl -n estudo get pods
4. Por que não?              kubectl -n estudo describe pod NOME
5. O que a aplicação diz?    kubectl -n estudo logs NOME
6. Service tem destino?      kubectl -n estudo get endpointslices
7. Rota aceita?              kubectl -n estudo describe httproute estudo
8. Argo sincronizado?        kubectl -n argocd get application estudo
```

| Status | Causa provável |
|---|---|
| `ImagePullBackOff` | Tag inexistente, pacote privado ou falta de `kind load` |
| `CrashLoopBackOff` | A aplicação cai ao iniciar |
| `Pending` | Falta CPU ou memória |
| `OOMKilled` | Limite de memória baixo |
| `port is already allocated` | Porta em uso |
| Push recusado (`fetch first`) | Faltou `git pull --rebase` |

---

## 17. Glossário e exercícios

| Termo | Significado |
|---|---|
| Build | Transformar código em algo executável |
| Deploy | Colocar em execução |
| Rollback | Voltar à versão anterior |
| CI / CD | Integrar e testar / entregar automaticamente |
| OCI | Padrão de imagens e containers |
| CRD | Novo tipo de objeto no Kubernetes |
| Drift | Cluster diferente do Git |

### Exercícios

1. Mude o texto da tela, faça o push e acompanhe até o navegador.
2. Quebre um teste e veja o CI impedir a publicação. Depois corrija.
3. Mude `replicas` do backend no Git e observe o Argo CD.
4. Escale pelo `kubectl` e veja o Argo CD desfazer.
5. Publique uma tag `v0.1.0`.
6. Acrescente um campo na resposta do backend e mostre na tela, com testes.
7. Apague o cluster e recrie seguindo a seção 15.

### Apostilas por etapa

[Plano](00-plano.md) ·
[0](01-etapa0-preparacao.md) ·
[1](02-etapa1-aplicacao.md) ·
[2](03-etapa2-containers.md) ·
[3](04-etapa3-kubernetes.md) ·
[4](05-etapa4-nginx.md) ·
[5](06-etapa5-ci.md) ·
[6](07-etapa6-argocd.md)
