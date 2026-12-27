# Etapa 6: GitOps com Argo CD

```
git push -> CI: testes -> imagens no GHCR -> commit da nova tag no Git
                                                      │
                          cluster <- Argo CD <- lê o Git
```

Comandos para PowerShell, em `C:\git\estudo-devops`.

## Conceitos

| Termo | O que é |
|---|---|
| GitOps | O Git descreve o estado desejado; um agente aplica no cluster |
| Application | Recurso do Argo CD: qual repositório, qual pasta, qual destino |
| Sync status | `Synced` (cluster igual ao Git) ou `OutOfSync` |
| Health status | `Healthy`, `Progressing`, `Degraded` ou `Missing` |
| Drift | Cluster diferente do Git |
| Self-heal | O Argo CD desfaz o drift sozinho |
| Prune | Apaga do cluster o que saiu do Git |

## O que mudou no projeto

| Arquivo | Mudança |
|---|---|
| `k8s/argocd/application.yaml` | A `Application` com sync automático, prune e self-heal |
| `k8s/app/kustomization.yaml` | `images` troca a imagem local pela do GHCR; o CI atualiza o `newTag` |
| `.github/workflows/ci.yaml` | Job `atualizar-manifestos` e `paths-ignore` com `k8s/**` |

O job `atualizar-manifestos` usa `kustomize edit set image`, faz um commit como
`github-actions[bot]` e envia. Só ele tem `contents: write`. Commits feitos com o
`GITHUB_TOKEN` não disparam outro workflow, então não há laço.

**Antes de cada push seu**, traga os commits do CI:

```powershell
git pull --rebase
```

## Instalação

1. Criar o namespace:
   ```powershell
   kubectl create namespace argocd
   ```
2. Instalar:
   ```powershell
   kubectl apply -n argocd --server-side --force-conflicts -f https://raw.githubusercontent.com/argoproj/argo-cd/v3.6.7/manifests/install.yaml
   ```
3. Esperar:
   ```powershell
   kubectl -n argocd wait --for=condition=Available deployment --all --timeout=420s
   ```
4. Desligar o que não usamos, para poupar memória:
   ```powershell
   kubectl -n argocd scale deployment argocd-dex-server argocd-applicationset-controller argocd-notifications-controller --replicas=0
   ```
5. Criar a Application (única aplicação manual):
   ```powershell
   kubectl apply -f k8s/argocd/application.yaml
   ```

## Monitorar

### Interface web

1. Abrir o túnel (deixar rodando):
   ```powershell
   kubectl -n argocd port-forward service/argocd-server 8443:443
   ```
2. Em outro terminal, ler a senha inicial:
   ```powershell
   kubectl -n argocd get secret argocd-initial-admin-secret -o jsonpath='{.data.password}' | ForEach-Object { [Text.Encoding]::UTF8.GetString([Convert]::FromBase64String($_)) }
   ```
3. Abrir https://localhost:8443, aceitar o certificado local e entrar com o usuário `admin`.

Não grave a senha no repositório.

| Onde olhar | O que mostra |
|---|---|
| Cartão `estudo` | Sync e Health |
| Árvore de recursos | Deployment, ReplicaSet, pods, Services, Gateway |
| Clique em um pod | Eventos e logs |
| `App Diff` | Diferença entre o Git e o cluster |
| `History and Rollback` | Cada revisão aplicada |
| `Refresh` | Lê o Git agora, sem esperar o intervalo (cerca de 3 minutos) |
| `Sync` | Aplica manualmente |

### Linha de comando

```powershell
kubectl -n argocd get application estudo
```

```powershell
kubectl -n argocd describe application estudo
```

```powershell
kubectl -n argocd annotate application estudo argocd.argoproj.io/refresh=normal --overwrite
```

```powershell
kubectl -n argocd logs statefulset/argocd-application-controller --tail=50
```

## Testar o fluxo completo

1. Alterar um texto em `frontend/src/app/app.html`.
2. Enviar:
   ```powershell
   git add .
   ```
   ```powershell
   git commit -m "Muda o texto da tela"
   ```
   ```powershell
   git push origin main
   ```
3. Acompanhar em https://github.com/bnzbkp4/estudo-devops/actions.
4. Ver o Argo CD sincronizar e abrir http://localhost:8088.

## Testar drift

```powershell
kubectl -n estudo scale deployment/frontend --replicas=3
```

```powershell
kubectl -n estudo delete service frontend
```

Em segundos o Argo CD volta para 1 réplica e recria o Service.

## Testar rollback

Com sync automático, o rollback é feito no Git. O botão `Rollback` da interface fica
indisponível.

```powershell
git pull --rebase
```

```powershell
git log --oneline -5
```

Reverter o commit `deploy: imagens sha-...` (trocar `HASH`):

```powershell
git revert --no-edit HASH
```

```powershell
git push origin main
```

O CI não roda, porque só `k8s/` mudou. Para voltar à versão nova, reverta o revert.
O próximo push de código volta a publicar a versão mais recente.

## Erros comuns

| Sintoma | Causa provável |
|---|---|
| Push recusado (`fetch first`) | Faltou `git pull --rebase` |
| `OutOfSync` que não resolve | Ver `App Diff` |
| `ImagePullBackOff` | Tag inexistente ou pacote privado |
| `Unknown` | Argo CD não alcança o repositório ou o YAML é inválido |
| Pods `Pending` ou reiniciando | Pouca memória no Docker |

## Recriar tudo do zero

1. Etapa 3, passo 1 (criar o cluster). Não é preciso `kind load`.
2. Etapa 4, passos 1 e 2 (Gateway API e NGINX Gateway Fabric).
3. Instalação desta etapa. O Argo CD aplica o restante.

## Exercício

1. Faça uma mudança visível no backend e acompanhe até o navegador.
2. Coloque uma tag inexistente no `kustomization.yaml`, envie e observe o `Degraded`. Depois reverta.
3. Mude `replicas` no Git e veja o Argo CD aplicar.
