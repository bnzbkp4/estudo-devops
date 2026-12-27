# Plano do projeto

Objetivo: aprender o ambiente completo (containers, Kubernetes, Nginx, CI/CD e GitOps)
com uma aplicação Java + Angular bem simples.

Cada etapa gera uma apostila em `docs/`, com: comandos numerados, o que cada um faz,
saída esperada, erros comuns e um exercício para refazer sozinho.

## Etapa 0: Preparação
- Conferir as ferramentas
- Criar o repositório Git e a estrutura de pastas
- Publicar no GitHub
- **Pronto quando:** o primeiro push estiver no GitHub

## Etapa 1: Aplicação mínima
- Spring Boot com um endpoint e health check (Actuator)
- Angular com uma tela que chama o endpoint
- Um teste em cada
- **Pronto quando:** os dois rodarem localmente

## Etapa 2: Containers e teste local
- Dockerfile do backend e do frontend (multi-stage)
- Nginx no container do front: serve o Angular e repassa `/api` para o Spring
- `compose.yaml`
- Explicação de cada linha dos arquivos e de cada comando (criar imagem, subir, parar, logs)
- **Pronto quando:** `docker compose up` funcionar

## Etapa 3: Cluster Kubernetes local (Kind)
- Criar e gerenciar o cluster
- Manifestos: Deployment, Service, ConfigMap, probes e limites de recursos
- Carregar as imagens com `kind load`
- **Pronto quando:** os pods estiverem prontos

## Etapa 4: Nginx na entrada do cluster
- Gateway API com NGINX Gateway Fabric
- Explicar o papel de cada Nginx (o do front e o da entrada)
- **Pronto quando:** a aplicação abrir no navegador sem `port-forward`

## Etapa 5: CI com GitHub Actions
- Em push ou tag: testes, build das imagens e publicação no GHCR
- Tag da imagem com o SHA do commit ou a versão, nunca `latest`
- **Pronto quando:** um push gerar as imagens no GHCR

## Etapa 6: GitOps com Argo CD
- Instalar o Argo CD no Kind
- O CI grava a nova tag no Git e o Argo CD sincroniza o cluster
- Testar drift e rollback
- Monitorar pela interface do Argo CD (Synced, Healthy, histórico)
- **Pronto quando:** um push chegar sozinho ao cluster

## Decisões
- Um único repositório: `backend/`, `frontend/`, `k8s/`, `docs/`
- Sem banco de dados na primeira versão
- O CI nunca acessa o cluster; quem aplica as mudanças é o Argo CD
