# Etapa 5: CI com GitHub Actions

```
git push -> testar-backend  ─┐
         -> testar-frontend ─┴-> imagens (backend e frontend) -> ghcr.io
```

O CI não acessa o cluster. Atualizar o cluster é papel do Argo CD (etapa 6).

## Conceitos

| Termo | O que é |
|---|---|
| Workflow | Arquivo YAML em `.github/workflows/` |
| Evento | O que dispara o workflow (push, tag, pull request, manual) |
| Job | Grupo de passos em uma máquina própria |
| Step | Um comando (`run`) ou uma ação pronta (`uses`) |
| Runner | A máquina que executa (`ubuntu-latest`) |
| GHCR | Registry de imagens do GitHub (`ghcr.io`) |

## O arquivo `.github/workflows/ci.yaml`

| Trecho | O que faz |
|---|---|
| `on.push.branches` e `tags: ["v*"]` | Dispara em push na `main` e em tags `v1.0.0` |
| `paths-ignore` | Push só de arquivos `.md` não dispara |
| `pull_request` | Roda os testes antes de juntar o código |
| `workflow_dispatch` | Botão para rodar manualmente |
| `permissions` | O token começa só com leitura; `packages: write` apenas no job `imagens` |
| `needs` | As imagens só são geradas se os dois testes passarem |
| `if: github.event_name != 'pull_request'` | Pull request não publica |
| `matrix.servico` | Repete o job para `backend` e `frontend` |
| `cache` e `cache-from`/`cache-to` | Reaproveita dependências e camadas |
| `secrets.GITHUB_TOKEN` | Token criado pelo GitHub a cada execução; não precisa cadastrar nada |

### Ações usadas

| Ação | Para que serve |
|---|---|
| `actions/checkout` | Baixa o código no runner |
| `actions/setup-java` e `setup-node` | Instalam Java e Node |
| `docker/setup-buildx-action` | Prepara o construtor de imagens |
| `docker/login-action` | Login no GHCR |
| `docker/metadata-action` | Calcula as tags |
| `docker/build-push-action` | Constrói e publica |

### Tags das imagens

| Evento | Tag |
|---|---|
| Push na `main` | `sha-<7 primeiros caracteres do commit>` |
| Tag `v1.2.0` | `1.2.0` e `sha-...` |

Nunca `latest`: cada tag aponta para um código conhecido.

## Passo a passo

1. Criar o arquivo `.github/workflows/ci.yaml`.
2. Enviar:
   ```powershell
   git add .
   ```
   ```powershell
   git commit -m "Etapa 5: CI com GitHub Actions"
   ```
   ```powershell
   git push origin main
   ```
3. Acompanhar em https://github.com/bnzbkp4/estudo-devops/actions.
4. Ver as imagens em https://github.com/bnzbkp4?tab=packages.
5. O cluster precisa baixar as imagens sem senha. Neste repositório os pacotes já
   nasceram públicos. Se algum estiver privado: abrir o pacote,
   **Package settings**, **Change visibility**, **Public**.
6. Testar o download (trocar `TAG`):
   ```powershell
   docker pull ghcr.io/bnzbkp4/estudo-devops-backend:TAG
   ```

## Publicar uma versão

```powershell
git tag -a v0.1.0 -m "Versao 0.1.0"
```

```powershell
git push origin v0.1.0
```

As tags `etapa-N` não disparam o CI, porque não começam com `v`.

## Erros comuns

| Sintoma | Causa provável |
|---|---|
| `./mvnw: Permission denied` | Falta o bit executável: `git update-index --chmod=+x backend/mvnw` |
| `denied` ao publicar | Falta `packages: write`, ou o pacote não está ligado ao repositório |
| Push recusado citando `workflow` | A credencial do Git não tem permissão para alterar workflows |
| `ImagePullBackOff` no cluster | Pacote ainda privado |
| Workflow não disparou | Só mudaram arquivos `.md` |

## Exercício

1. Quebre um teste, envie e veja que as imagens não são geradas. Depois corrija.
2. Abra um pull request e confira que só os testes rodam.
3. Publique a tag `v0.1.0` e veja a tag `0.1.0` no pacote.
