# Etapa 4: Nginx na entrada do cluster

```
Navegador -> localhost:8088 -> no do Kind:30080 -> [Nginx do Gateway]
                                                    ├── /api -> Service backend:8080
                                                    └── /    -> Service frontend:80 (Nginx do front)
```

Comandos para PowerShell, em `C:\git\estudo-devops`.

## Os dois Nginx

| | Nginx da entrada | Nginx do front |
|---|---|---|
| Onde está | Pod `estudo-nginx-...` | Dentro da imagem `frontend` |
| Papel | Porta de entrada do cluster, escolhe o Service pelo caminho | Serve os arquivos do Angular |
| Configuração | Gerada a partir de `Gateway` e `HTTPRoute` | `frontend/nginx.conf`, escrito à mão |
| `/api` | Vai direto ao backend | Repassa ao backend só no Compose ou com `port-forward` |

## Conceitos do Gateway API

| Recurso | O que é | Quem cuida (em empresas) |
|---|---|---|
| CRD | Ensina ao Kubernetes novos tipos de recurso | Time de plataforma |
| `GatewayClass` | Qual controlador atende (`nginx`) | Time de plataforma |
| `Gateway` | A porta de entrada: protocolo e porta | Plataforma ou time |
| `HTTPRoute` | Regras de caminho para os Services | Time da aplicação |

**NGINX Gateway Fabric** é o controlador: ele lê esses recursos, cria o pod do Nginx e gera a
configuração. O antigo `ingress-nginx` foi descontinuado e não é usado aqui.

## Arquivos

| Arquivo | Conteúdo |
|---|---|
| `k8s/nginx-gateway/values.yaml` | Opções do Helm: Service `NodePort` na porta 30080 |
| `k8s/app/gateway.yaml` | `Gateway` e `HTTPRoute` |
| `k8s/kind/cluster.yaml` | Já ligava `localhost:8088` à porta 30080 (etapa 3) |

Campos do `gateway.yaml`:

| Campo | O que faz |
|---|---|
| `gatewayClassName: nginx` | Usa o NGINX Gateway Fabric |
| `listeners` | Escuta HTTP na porta 80 |
| `parentRefs` | Liga a rota ao Gateway |
| `matches.path.PathPrefix` | Caminho que ativa a regra; a mais específica vence |
| `backendRefs` | Service e porta de destino |

## Passo a passo

### 1. Instalar os CRDs do Gateway API

```powershell
kubectl kustomize "https://github.com/nginx/nginx-gateway-fabric/config/crd/gateway-api/standard?ref=v2.9.2" | kubectl apply --server-side -f -
```

`kustomize` baixa e monta o YAML; `apply --server-side` aplica no cluster.

### 2. Instalar o NGINX Gateway Fabric

```powershell
helm install ngf oci://ghcr.io/nginx/charts/nginx-gateway-fabric --version 2.9.2 -n nginx-gateway --create-namespace -f k8s/nginx-gateway/values.yaml --wait
```

| Parte | Significado |
|---|---|
| `ngf` | Nome da instalação |
| `oci://...` | Onde está o chart (pacote) |
| `--version` | Versão fixa, para repetir o mesmo resultado |
| `-n` e `--create-namespace` | Namespace próprio |
| `-f` | Nossas opções |
| `--wait` | Só termina quando estiver pronto |

### 3. Criar o Gateway e as rotas

```powershell
kubectl apply -k k8s/app
```

```powershell
kubectl -n estudo wait --for=condition=Programmed gateway/estudo --timeout=240s
```

Logo depois, o pod do Nginx ainda pode estar iniciando:

```powershell
kubectl -n estudo wait --for=condition=Ready pod -l gateway.networking.k8s.io/gateway-name=estudo --timeout=240s
```

### 4. Testar

```powershell
curl.exe -i http://localhost:8088/api/mensagem
```

Abrir http://localhost:8088.

## Diagnóstico

| Objetivo | Comando |
|---|---|
| Classe aceita | `kubectl get gatewayclass` |
| Gateway pronto | `kubectl -n estudo get gateway` |
| Rota aceita | `kubectl -n estudo describe httproute estudo` |
| Logs do Nginx da entrada | `kubectl -n estudo logs -l gateway.networking.k8s.io/gateway-name=estudo -f` |
| Configuração gerada | `kubectl -n estudo exec deployment/estudo-nginx -- nginx -T` |
| Logs do controlador | `kubectl -n nginx-gateway logs deployment/ngf-nginx-gateway-fabric` |
| Instalações do Helm | `helm list -A` |

## Erros comuns

| Sintoma | Causa provável |
|---|---|
| `curl` sem resposta logo após criar | Pod do Nginx ainda iniciando |
| `curl` sem resposta sempre | `NodePort` diferente de 30080, ou cluster sem `extraPortMappings` |
| `ResolvedRefs=False` na rota | Nome ou porta de Service errados |
| `404` | Nenhuma regra atende o caminho |
| `no matches for kind "Gateway"` | CRDs não instalados (passo 1) |

## Remover

```powershell
helm uninstall ngf -n nginx-gateway
```

## Exercício

1. Crie uma regra `/status` que aponte para o frontend e veja a configuração gerada com `nginx -T`.
2. Aponte a regra `/api` para um Service inexistente e leia as condições da rota.
3. Recrie o cluster do zero seguindo as etapas 3 e 4.
