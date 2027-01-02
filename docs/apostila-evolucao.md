# Apostila de evolução: rumo a um ambiente profissional

Continuação da [apostila final](apostila-final.md). É uma apostila única, que cresce a
cada fase.

| Fase | Conteúdo | Situação |
|---|---|---|
| 1 | Pull request, Dependabot e Trivy | Concluída |
| 2 | PostgreSQL, Flyway e segredos | Concluída |
| 3 | Prometheus, Grafana e Loki | Não iniciada |
| 4 | Ambientes `dev` e `prod`, Argo Rollouts | Não iniciada |
| 5 | Nuvem e Terraform | Não iniciada |

Comandos para PowerShell, em `C:\git\estudo-devops`.

---

# Fase 1: Pull request, Dependabot e Trivy

## 1.1 O problema

Até aqui, qualquer `git push` na `main` ia direto para o cluster. Faltavam três coisas:

| Falta | Risco | Solução |
|---|---|---|
| Conferência antes de entrar na `main` | Código quebrado chega ao ambiente | Pull request e proteção da branch |
| Acompanhar as dependências | Biblioteca com falha conhecida fica esquecida | Dependabot |
| Examinar a imagem | Publicar sistema com vulnerabilidade | Trivy |

A ideia de fundo se chama **shift left**: encontrar o problema o mais cedo possível, quando
é mais barato corrigir.

## 1.2 Como fica o fluxo

```mermaid
flowchart LR
    BR["branch feature/..."] -->|push| PR["Pull request"]
    DB["Dependabot"] -->|abre| PR
    PR --> T["testes"]
    T --> S["build + Trivy<br/>(não publica)"]
    S -->|verde| MG["Merge na main"]
    S -->|vermelho| BR
    MG --> T2["testes"]
    T2 --> S2["build + Trivy"]
    S2 -->|sem falha grave| REG[("GHCR")]
    REG --> TAG["CI grava a tag<br/>no kustomization.yaml"]
    TAG --> ARGO["Argo CD"] --> K8S["Cluster"]
```

## 1.3 Teoria

### Branch e pull request

- **Branch:** linha de trabalho separada. A `main` continua estável.
- **Pull request (PR):** pedido para juntar uma branch à `main`, com espaço para revisão
  e para as verificações automáticas.
- **Merge:** a junção.
- **Regra de branch (*ruleset*):** impede push direto e exige verificações verdes.

```mermaid
gitGraph
    commit id: "etapa-6"
    branch feature
    commit id: "mudança"
    commit id: "ajuste"
    checkout main
    merge feature tag: "PR aprovado"
    commit id: "deploy: imagens"
```

### Vulnerabilidades

| Termo | Significado |
|---|---|
| CVE | Identificador público de uma falha, como `CVE-2024-12345` |
| Severidade | `LOW`, `MEDIUM`, `HIGH`, `CRITICAL` |
| Sem correção (*unfixed*) | A falha é conhecida, mas ainda não há versão corrigida |
| Cadeia de suprimentos | Tudo o que você usa de terceiros: bibliotecas, imagens, actions |

### Dependabot e Trivy

| | Dependabot | Trivy |
|---|---|---|
| Examina | Arquivos de dependências | A imagem construída |
| Onde roda | No GitHub | No runner do CI |
| Resultado | Pull request de atualização | Relatório e job vermelho |
| Quando | Semanalmente e em alertas | A cada build |

Um não substitui o outro. Nenhum encontra falhas que ainda não foram catalogadas, nem
erros do seu próprio código.

## 1.4 Prática

### A. Dependabot: `.github/dependabot.yml`

| Campo | Função |
|---|---|
| `package-ecosystem` | Tipo: `maven`, `npm`, `docker`, `github-actions` |
| `directory` / `directories` | Onde está o arquivo |
| `schedule.interval` | Frequência |
| `groups` | Junta várias atualizações em um PR |
| `ignore` | O que não atualizar sozinho |

Versões principais (*major*) de npm e Docker são ignoradas, porque costumam exigir
migração.

Os **alertas** de segurança são ligados no GitHub: **Settings**, **Advanced Security**,
ativar **Dependency graph**, **Dependabot alerts** e **Dependabot security updates**.

### B. Trivy no CI

O job `imagens` mudou de "construir e publicar" para três passos:

```
1. construir (load: true)  ->  2. examinar com Trivy  ->  3. publicar
                                        └── falha HIGH/CRITICAL: para aqui
```

| Opção | Função |
|---|---|
| `uses: ...@ed142fd...` | Action fixada pelo SHA do commit, que não pode ser trocado |
| `version: v0.77.0` | Versão do Trivy |
| `image-ref` | Imagem a examinar |
| `severity: HIGH,CRITICAL` | Só falhas graves |
| `ignore-unfixed: true` | Não barra o que ainda não tem correção |
| `exit-code: "1"` | Faz o job falhar |

**Por que o SHA:** em março de 2026, o Trivy sofreu um ataque à cadeia de suprimentos.
Uma tag pode ser movida para outro código; um SHA não. O Dependabot atualiza o SHA.

### C. Quando o Trivy barrar

Isso é esperado e não é defeito do pipeline. No log, veja o pacote, a versão instalada e a
versão corrigida.

| Onde está a falha | Como corrigir |
|---|---|
| Biblioteca Java | Atualizar a versão do Spring Boot no `pom.xml` |
| Biblioteca npm | Atualizar o `package-lock.json` |
| Sistema (Alpine) | Usar a imagem base mais nova, ou `apk upgrade` no Dockerfile |

Se decidir aceitar um risco por um tempo, registre o CVE em um arquivo `.trivyignore`, com
um comentário explicando o motivo e a data para rever.

### Caso real: a primeira execução falhou

No primeiro pull request, o Trivy barrou a imagem do frontend: **39 falhas HIGH/CRITICAL
com correção disponível**, em pacotes do Alpine 3.24.2 que vieram da imagem base
`nginx-unprivileged`. O nosso código não tinha mudado.

A correção foi atualizar os pacotes no estágio final dos dois Dockerfiles:

```dockerfile
FROM nginxinc/nginx-unprivileged:stable-alpine AS runtime
USER root
RUN apk upgrade --no-cache
USER 101
```

| Ajuste no `ci.yaml` | Motivo |
|---|---|
| `no-cache-filters: runtime` | Sem ele, o `apk upgrade` viria do cache, com pacotes antigos |
| `fail-fast: false` | A falha do frontend cancelava o exame do backend |

**A troca:** duas construções em dias diferentes podem ter pacotes diferentes. Quando a
imagem base já vier atualizada, o `apk upgrade` não muda quase nada.

#### Segunda rodada: sobrou o Nginx

Depois do `apk upgrade`, restaram 6 falhas (4 CRITICAL e 2 HIGH), todas no pacote `nginx`
1.30.6, corrigidas na 1.30.7. A imagem oficial instala o Nginx a partir do repositório
**nginx.org** e fixa a versão, por isso o `apk upgrade` não o atualizava.

```dockerfile
FROM nginxinc/nginx-unprivileged:stable-alpine-slim AS runtime
USER root
RUN apk upgrade --no-cache \
 && apk add --no-cache \
      --repository "https://nginx.org/packages/alpine/v$(egrep -o '^[0-9]+\.[0-9]+' /etc/alpine-release)/main" \
      'nginx>=1.30.7'
USER 101
```

- **`slim`:** menos pacotes, portanto menos falhas possíveis.
- **`nginx>=1.30.7`:** exige no mínimo a versão corrigida.
- **Teste no CI:** o passo *Testar se o frontend sobe* inicia o container e pede a página.
  Um exame limpo não garante que a imagem funciona.

Quando a imagem oficial já trouxer a versão corrigida, essa instalação pode ser removida.

**Lições:** leia a coluna *Library* antes de corrigir, e lembre que a imagem base também é
uma dependência sua.

### D. Enviar pela branch

```powershell
git switch -c feature/seguranca-pipeline
```
```powershell
git add .
```
```powershell
git commit -m "Fase 1: Dependabot e Trivy no pipeline"
```
```powershell
git push -u origin feature/seguranca-pipeline
```

No GitHub: **Compare & pull request**, **Create pull request**, esperar as verificações e
**Merge pull request**. Depois:

```powershell
git switch main
```
```powershell
git pull --rebase
```

### E. Deixar o CI gravar na `main` protegida

O job `atualizar-manifestos` faz push direto na `main`. Com a proteção, ele seria
recusado. A saída é uma **deploy key**: um par de chaves SSH que vale só para este
repositório e que pode ser liberado na regra.

```mermaid
flowchart LR
    PUB["chave pública (.pub)"] -->|cadastrada em| DK["Deploy keys<br/>com escrita"]
    PRIV["chave privada"] -->|guardada em| SEC["Secret DEPLOY_KEY"]
    SEC -->|usada pelo| JOB["job atualizar-manifestos"]
    JOB -->|autentica com| DK
    DK -->|liberada na bypass list| MAIN["main protegida"]
```

**Faça este passo você mesmo.** A chave privada é um segredo: não a cole em conversas nem a
coloque no Git. **Rode um comando por vez.**

1. Criar a pasta, se não existir:
   ```powershell
   New-Item -ItemType Directory -Force "$env:USERPROFILE\.ssh"
   ```
2. Gerar o par. Em `Enter passphrase`, pressione Enter duas vezes:
   ```powershell
   ssh-keygen -t ed25519 -C "ci-estudo-devops" -f "$env:USERPROFILE\.ssh\estudo_deploy"
   ```
3. Copiar a chave **pública** (o comando não mostra nada na tela):
   ```powershell
   Get-Content "$env:USERPROFILE\.ssh\estudo_deploy.pub" | Set-Clipboard
   ```
4. No repositório: **Settings**, **Deploy keys**, **Add deploy key**. Colar o texto que
   começa com `ssh-ed25519` e marcar **Allow write access**. A linha `SHA256:...` mostrada
   pelo `ssh-keygen` é só a impressão digital, não é a chave.
5. **Testar antes de continuar:**
   ```powershell
   ssh -i "$env:USERPROFILE\.ssh\estudo_deploy" -o IdentitiesOnly=yes -T git@github.com
   ```
   Na primeira conexão, só aceite se a impressão digital do servidor for
   `SHA256:+DiY3wvvV6TuJJhbpZisF/zLDA0zPMSvHdkr4UvCOqU`. O esperado é
   `Hi SEU_USUARIO/estudo-devops!`.
6. Copiar a chave **privada**, da linha `BEGIN` até a `END`:
   ```powershell
   notepad "$env:USERPROFILE\.ssh\estudo_deploy"
   ```
7. **Settings**, **Secrets and variables**, **Actions**, **New repository secret**. Nome:
   `DEPLOY_KEY`. Colar.
8. **Só depois de o CI gravar uma tag com sucesso**, apagar os arquivos:
   ```powershell
   Remove-Item "$env:USERPROFILE\.ssh\estudo_deploy", "$env:USERPROFILE\.ssh\estudo_deploy.pub"
   ```
   ```powershell
   Set-Clipboard " "
   ```

#### O que aconteceu na prática

| Sintoma | Causa | Solução |
|---|---|---|
| `.pub` não encontrado | A pasta `.ssh` não existia | Criar a pasta e gerar de novo |
| Arquivo não encontrado ao copiar a privada | Arquivos apagados antes do teste | Gerar um par novo |
| Falha no passo *Commit e push* | Segredo sem a chave certa | Cadastrar o par de novo |
| `Could not read from remote repository` | Chave privada e pública não formavam o par cadastrado | Um par só, testado com `ssh -T` |

Depois de corrigir, **Re-run failed jobs** na execução reaproveita as imagens já geradas.

### F. Proteger a `main`

**Settings**, **Rules**, **Rulesets**, **New branch ruleset**:

| Campo | Valor |
|---|---|
| Nome | `proteger-main` |
| Enforcement status | Active |
| Bypass list | **Deploy keys** |
| Target branches | Include default branch |
| Regras | **Require a pull request before merging** (0 aprovações, pois você está sozinho) |
| | **Require status checks to pass**: `testar-backend`, `testar-frontend`, `imagens (backend)`, `imagens (frontend)` |
| | **Block force pushes** |

Os nomes das verificações aparecem na busca depois que elas rodarem uma vez.

A partir daí, **toda** mudança sua, inclusive de documentação, passa por branch e PR.

### G. O dia a dia

```powershell
git switch main
```
```powershell
git pull --rebase
```
```powershell
git switch -c feature/nome-da-mudanca
```
```powershell
git add .
```
```powershell
git commit -m "Descreva a mudança"
```
```powershell
git push -u origin feature/nome-da-mudanca
```

Abrir o PR, esperar o verde, fazer o merge e apagar a branch.

### Resultado da fase

| Verificação | Resultado |
|---|---|
| PR com testes e Trivy antes do merge | Funcionando |
| Dependabot | Abriu PRs do Maven e do Maven Wrapper, aceitos com as verificações verdes |
| CI gravando a tag na `main` protegida | Funcionando, com a deploy key |
| Deploy no cluster | **Não conferido:** a virtualização da máquina estava desligada |

## 1.5 Imagens das telas

Os diagramas acima são desenhados pelo GitHub. Para guardar as telas reais, salve os
prints em `docs/img/` e acrescente aqui, por exemplo:
`![Verificações do PR](img/pr-verificacoes.png)`.

## 1.6 Erros comuns

| Sintoma | Causa provável |
|---|---|
| Job vermelho no passo do Trivy | Falha grave com correção disponível (seção C) |
| `protected branch` ou `rule violations` no push | Push direto na `main`: use uma branch |
| Push do CI recusado | Deploy key sem escrita, fora da *bypass list*, ou segredo errado |
| `Load key ... error in libcrypto` | Chave privada colada incompleta |
| PR esperando uma verificação para sempre | Nome da verificação na regra não existe |

## 1.7 Exercícios

1. Abra um PR com um teste quebrado e veja o merge bloqueado.
2. Tente um `git push` direto na `main` e leia a recusa.
3. Use em um PR uma imagem base antiga e leia o relatório do Trivy.
4. Revise o primeiro PR do Dependabot antes de aceitar.

---

# Fase 2: PostgreSQL, Flyway e segredos

## 2.1 O que muda

```mermaid
flowchart LR
    NAV["Navegador"] --> GW["Nginx de entrada"]
    GW -->|/| FE["frontend"]
    GW -->|/api| BE["backend (2 réplicas)"]
    BE -->|JDBC 5432| DB[("PostgreSQL<br/>StatefulSet db")]
    DB --- PVC[("disco<br/>PersistentVolumeClaim")]
    SEC["Secret db-credenciais<br/>(fora do Git)"] -.-> BE
    SEC -.-> DB
```

A mensagem da tela deixa de estar escrita no código e passa a vir do banco.

## 2.2 Teoria

### Estado

Os containers do backend e do frontend são **descartáveis**: podem ser apagados e recriados
sem perda. Um banco guarda **estado**, e por isso precisa de um disco que sobreviva ao
container.

| | Compose | Kubernetes |
|---|---|---|
| Quem roda | Serviço `db` | `StatefulSet` |
| Disco | Volume `dados-db` | `PersistentVolumeClaim` |
| Nome na rede | `db` | Service `db` |

**Deployment ou StatefulSet?** No Deployment os pods são iguais e trocáveis. No StatefulSet
cada pod tem nome fixo (`db-0`) e o seu próprio disco.

Em empresas, é comum usar o banco como serviço gerenciado, fora do cluster. Aqui ele fica
dentro para aprender.

### Migrações com Flyway

Scripts SQL numerados em `backend/src/main/resources/db/migration`. Ao iniciar, o backend
aplica os que ainda não rodaram e registra em `flyway_schema_history`.

```mermaid
sequenceDiagram
    participant B as Backend
    participant D as PostgreSQL
    B->>D: existe flyway_schema_history?
    B->>D: pega o bloqueio (só uma réplica migra)
    B->>D: executa V1, V2... pendentes
    B->>D: registra cada versão
    Note over B: só então a aplicação fica pronta
```

Regras: nunca edite uma migração já aplicada, e lembre que voltar a imagem não desfaz o banco.

### Segredos

Senha não vai para o Git. Um `Secret` do Kubernetes é só **codificado** em Base64, não
cifrado: quem tem acesso ao cluster consegue ler. Depois dá para evoluir para Sealed Secrets
ou um cofre de senhas.

| Ambiente | Onde fica a senha |
|---|---|
| Compose | Arquivo `.env` (no `.gitignore`) |
| Kubernetes | `Secret db-credenciais`, criado à mão |
| CI | Não precisa: o Testcontainers cria um banco temporário |

## 2.3 Prática

### Arquivos

| Arquivo | Mudança |
|---|---|
| `backend/pom.xml` | `starter-jdbc`, `starter-flyway`, driver do PostgreSQL e Testcontainers |
| `V1__cria_tabela_mensagem.sql` | Cria a tabela e insere a primeira mensagem |
| `MensagemRepository.java` | Lê a mensagem com `JdbcClient` |
| `application.properties` | Endereço do banco e *readiness* incluindo o banco |
| `MensagemRepositoryTest.java` | Teste com PostgreSQL de verdade |
| `compose.yaml` e `.env.example` | Serviço `db`, volume e senha |
| `k8s/app/postgres.yaml` | Service e StatefulSet |
| `k8s/app/backend.yaml` | Endereço no ConfigMap e senha vinda do Secret |

### Liveness e readiness com banco

| Verificação | Inclui o banco? | Banco fora do ar |
|---|---|---|
| *liveness* | Não | O backend **não** é reiniciado (reiniciar não conserta o banco) |
| *readiness* | Sim | O backend sai do tráfego até o banco voltar |

### Dois tipos de teste

| Teste | Usa | Verifica |
|---|---|---|
| `MensagemControllerTest` | Repositório simulado | A camada web, em segundos |
| `MensagemRepositoryTest` | Testcontainers | Migração e consulta em um banco real (exige Docker) |

```powershell
cd C:\git\estudo-devops\backend
```
```powershell
.\mvnw.cmd test
```

### Rodar com Compose

```powershell
cd C:\git\estudo-devops
```
```powershell
Copy-Item .env.example .env
```

Troque a senha no `.env` (`notepad .env`) **antes** de subir pela primeira vez.

```powershell
docker compose up --build -d --wait
```
```powershell
docker compose exec db psql -U estudo -d estudo -c "select version, description from flyway_schema_history"
```
```powershell
docker compose down
```

`down` mantém os dados. `down -v` apaga o volume. A senha é gravada no banco na primeira
subida: trocá-la depois no `.env` causa erro de autenticação.

### Preparar o Kubernetes, **antes do merge**

O Argo CD não cria o Secret, porque ele não está no Git. Crie com uma senha aleatória:

```powershell
kubectl --context kind-estudo -n estudo create secret generic db-credenciais --from-literal=senha=$([guid]::NewGuid().ToString('N'))
```
```powershell
kubectl --context kind-estudo -n estudo get secret db-credenciais
```

Apagar o cluster apaga o Secret e os dados. Ao recriar, crie o Secret de novo.

### Conferir no cluster

```powershell
kubectl --context kind-estudo -n estudo get statefulset,pods,pvc
```
```powershell
kubectl --context kind-estudo -n estudo exec db-0 -- psql -U estudo -d estudo -c "select * from mensagem"
```

## 2.4 O que aconteceu na prática

| Problema | Causa | Solução |
|---|---|---|
| Teste falhou ao buscar a imagem | Download do Docker travou | `docker pull` e repetir |
| PostgreSQL não iniciou a tempo no teste | Máquina sobrecarregada por clusters Kind ligados | Parar os clusters que não estão em uso |
| `db-0` ficou `Pending` | Agendador do cluster caindo por falta de CPU | O mesmo |
| Depois do merge, `Synced` mas `Progressing`, sem criar o `db-0` | Outro cluster Kind ligado de novo, consumindo a CPU | `docker stop lab-control-plane` |

Resultados no Compose: migração aplicada, dado preservado após recriar os containers e, com o
banco parado, *liveness* `200` e *readiness* `503`.

Resultados no Kubernetes (em um namespace temporário, com o cluster `lab` parado): `db-0` pronto
em cerca de 1 minuto, migração aplicada pelas 2 réplicas do backend e dado preservado depois de
apagar o pod do banco.

### Depois do merge

| Verificação | Resultado |
|---|---|
| CI da `main` | Passou e gravou a tag nova |
| Argo CD | `Synced` e `Healthy` |
| Banco | `db-0` rodando, disco de 1 GiB, migração 1 aplicada |
| Aplicação | `http://localhost:8088/api/mensagem` responde `Ola do banco de dados!` |

Enquanto os pods novos não ficaram prontos, os antigos continuaram atendendo: a aplicação não
saiu do ar. `Synced` significa que o Argo aplicou o que está no Git; só `Healthy` significa que
está funcionando.

## 2.5 Erros comuns

| Sintoma | Causa provável |
|---|---|
| `CreateContainerConfigError` | Falta o Secret `db-credenciais` |
| `password authentication failed` | Senha mudou depois que o banco foi criado |
| `relation "mensagem" does not exist` | Migração não rodou: veja o log do backend |
| `Validate failed: checksum mismatch` | Migração já aplicada foi editada |
| `db-0` em `Pending` | Falta de recurso ou disco: `describe pod db-0` |

## 2.6 Exercícios

1. Crie `V2__adiciona_autor.sql` e mostre o autor na tela, com testes.
2. Edite a V1 já aplicada e leia o erro. Depois desfaça.
3. Apague o pod `db-0` e confira que os dados continuam.
