# Etapa 3: Cluster Kubernetes local (Kind)

```
Cluster "estudo" (um no = um container Docker)
└── namespace estudo
    ├── Service frontend (80)  -> pod frontend (Nginx)
    └── Service backend (8080) -> pods backend (2 replicas)
```

Comandos para PowerShell, em `C:\git\estudo-devops`.

## Conceitos

| Termo | O que é |
|---|---|
| Cluster e nó | O ambiente e as máquinas dele. No Kind, cada nó é um container |
| Pod | Menor unidade: um ou mais containers juntos |
| Deployment | Mantém a quantidade desejada de pods e faz atualizações |
| Service | Endereço e nome fixos para um grupo de pods |
| ConfigMap | Configuração fora da imagem |
| Namespace | Divisão lógica do cluster |
| Manifesto | Arquivo YAML que declara o estado desejado |

## Arquivos

| Arquivo | Conteúdo |
|---|---|
| `k8s/kind/cluster.yaml` | Nome do cluster e porta 8088 reservada para a etapa 4 |
| `k8s/app/namespace.yaml` | Namespace `estudo` |
| `k8s/app/backend.yaml` | ConfigMap, Deployment e Service do backend |
| `k8s/app/frontend.yaml` | Deployment e Service do frontend |
| `k8s/app/kustomization.yaml` | Lista os arquivos e define o namespace |

### Campos importantes

| Campo | O que faz |
|---|---|
| `replicas` | Quantos pods manter |
| `selector` e `labels` | Ligam Deployment e Service aos pods |
| `imagePullPolicy: IfNotPresent` | Usa a imagem já carregada no nó, sem baixar |
| `envFrom.configMapRef` | Transforma o ConfigMap em variáveis de ambiente |
| `requests` | Recursos reservados para o pod |
| `limits.memory` | Máximo; se passar, o container é encerrado (`OOMKilled`) |
| `startupProbe` | Espera o Java iniciar antes das outras verificações |
| `livenessProbe` | Se falhar, reinicia o container |
| `readinessProbe` | Se falhar, o pod para de receber tráfego |
| `runAsNonRoot` e `runAsUser` | Impede rodar como root (100 no backend, 101 no Nginx) |

O Service do backend se chama `backend` porque o `nginx.conf` usa esse nome.

## 1. Criar o cluster

```powershell
kind get clusters
```

```powershell
kind create cluster --config k8s/kind/cluster.yaml --wait 180s
```

```powershell
kubectl config get-contexts
```

O `kind create` muda o contexto atual do `kubectl` para `kind-estudo`. Se você tiver outros
clusters, confira o contexto antes de aplicar qualquer coisa.

```powershell
kubectl config use-context kind-estudo
```

```powershell
kubectl get nodes
```

## 2. Carregar as imagens

O cluster não enxerga as imagens do seu Docker. É preciso copiá-las para o nó:

```powershell
docker compose build
```

```powershell
kind load docker-image estudo-devops/backend:local estudo-devops/frontend:local --name estudo
```

> A partir da etapa 6, o `kustomization.yaml` usa as imagens do GHCR e quem aplica é o
> Argo CD. O `kind load` e o `apply` abaixo valem para o projeto até a tag `etapa-5`.

## 3. Aplicar os manifestos

```powershell
kubectl kustomize k8s/app
```

Mostra o YAML final, sem aplicar.

```powershell
kubectl apply -k k8s/app
```

```powershell
kubectl -n estudo rollout status deployment/backend
```

## 4. Testar

```powershell
kubectl -n estudo port-forward service/frontend 8082:80
```

Deixe rodando e abra http://localhost:8082. Esperado: "Versão do backend: kubernetes". `Ctrl+C` encerra.

## 5. Gerenciar o dia a dia

| Objetivo | Comando |
|---|---|
| Ver tudo | `kubectl -n estudo get deployments,pods,services` |
| Detalhes e eventos | `kubectl -n estudo describe pod NOME` |
| Logs | `kubectl -n estudo logs deployment/backend -f` |
| Logs do container que caiu | `kubectl -n estudo logs NOME --previous` |
| Entrar no pod | `kubectl -n estudo exec -it deployment/backend -- sh` |
| Escalar | `kubectl -n estudo scale deployment/frontend --replicas=2` |
| Reiniciar sem parar | `kubectl -n estudo rollout restart deployment/backend` |
| Histórico | `kubectl -n estudo rollout history deployment/backend` |
| Voltar uma versão | `kubectl -n estudo rollout undo deployment/backend` |
| Remover a aplicação | `kubectl delete -k k8s/app` |

## 6. Experimentos

**Autocura:** apague um pod e veja outro nascer.

```powershell
kubectl -n estudo delete pod NOME
```

```powershell
kubectl -n estudo get pods -w
```

**Estado desejado:** escale o frontend para 2 e reaplique os arquivos. Ele volta para 1,
porque vale o que está no YAML. O Argo CD (etapa 6) faz isso automaticamente.

**Mudar o código:** gere a imagem, carregue e reinicie.

```powershell
docker compose build
```

```powershell
kind load docker-image estudo-devops/backend:local --name estudo
```

```powershell
kubectl -n estudo rollout restart deployment/backend
```

Mudar um ConfigMap também exige `rollout restart`.

## 7. Parar, retomar e apagar o cluster

```powershell
docker stop estudo-control-plane
```

```powershell
docker start estudo-control-plane
```

```powershell
kind delete cluster --name estudo
```

O `delete` apaga o cluster e tudo nele. Para recriar, repita os passos 1 a 3.

## Erros comuns

| Status | Causa provável |
|---|---|
| `ErrImagePull` ou `ImagePullBackOff` | Faltou o `kind load` |
| `CrashLoopBackOff` | A aplicação cai ao iniciar: veja os logs |
| `Pending` | Sem CPU ou memória: veja o `describe` |
| `OOMKilled` | Limite de memória baixo |
| `Error` por alguns segundos durante um restart | O Java antigo sendo encerrado; o pod some sozinho |

## Exercício

1. Mude `APP_VERSAO` no ConfigMap, aplique, reinicie e confira na tela.
2. Aponte a `readinessProbe` para um caminho errado e observe o rollout travar sem derrubar os pods antigos.
3. Apague o cluster e recrie do zero usando só esta apostila.
