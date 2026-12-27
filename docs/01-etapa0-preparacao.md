# Etapa 0: Preparação

Comandos para PowerShell.

## 1. Conferir as ferramentas

| Comando | Para que serve | Encontrado em 27/12/2026 |
|---|---|---|
| `git --version` | Controle de versão | 2.56.0 |
| `java -version` | Compilar e rodar o backend | Temurin 21 |
| `mvn -v` | Build do Java | 3.9.16 |
| `node -v` e `npm -v` | Build do Angular | 26.13.0 e 11.20.0 |
| `docker --version` | Criar e rodar containers | 29.9.2 |
| `docker compose version` | Subir vários containers juntos | 5.6.1 |
| `kubectl version --client` | Falar com o Kubernetes | 1.36.1 |
| `kind version` | Criar o cluster local | 0.33.0 |
| `helm version` | Instalar pacotes no Kubernetes | instalado |

Faltam: `gh` (opcional, linha de comando do GitHub) e `argocd` (opcional, a etapa 6 pode usar a interface web).

Observação: o `mvn` usa o Java do `JAVA_HOME` (Microsoft 21), diferente do `java` do PATH
(Temurin 21). Os dois são da versão 21.

## 2. Conferir se o Docker está rodando

```powershell
docker desktop status
```

Precisa mostrar `running`. Se mostrar `stopped`:

```powershell
docker desktop start
```

Erro comum: `500 Internal Server Error ... dockerDesktopLinuxEngine` significa que o
cliente `docker` existe, mas o motor não está no ar.

## 3. Criar o repositório

```powershell
New-Item -ItemType Directory C:\git\estudo-devops
```

```powershell
git -C C:\git\estudo-devops init -b main
```

`init` cria o repositório; `-b main` define o nome da branch principal; `-C` indica a pasta.

## 4. Primeiro commit

```powershell
git -C C:\git\estudo-devops add .
```

```powershell
git -C C:\git\estudo-devops commit -m "Etapa 0: estrutura e plano"
```

`add` seleciona os arquivos; `commit` grava um ponto no histórico.
O Git não versiona pastas vazias: `backend/`, `frontend/` e `k8s/` aparecem quando tiverem arquivos.

## 5. Publicar no GitHub

1. Em https://github.com/new, criar o repositório `estudo-devops`, sem README nem `.gitignore`.
2. Ligar o repositório local ao remoto:

```powershell
git -C C:\git\estudo-devops remote add origin https://github.com/bnzbkp4/estudo-devops.git
```

3. Conferir o remoto:

```powershell
git -C C:\git\estudo-devops remote -v
```

4. Enviar a branch:

```powershell
git -C C:\git\estudo-devops push -u origin main
```

`-u` memoriza o destino; depois basta `git push`.

Erro comum: `403` ou `Repository not found` no push indica que o Windows está logado em outra
conta do GitHub, sem acesso ao repositório.

## 6. Criar e enviar uma tag

Uma tag é um nome fixo para um commit, usado para marcar versões.

```powershell
git -C C:\git\estudo-devops tag -a etapa-0 -m "Etapa 0 concluida"
```

```powershell
git -C C:\git\estudo-devops push origin etapa-0
```

`-a` cria uma tag anotada (com autor, data e mensagem). O `git push` comum não envia tags,
por isso o segundo comando.

## 7. Conferir

```powershell
git -C C:\git\estudo-devops log --oneline --decorate
```

```powershell
git -C C:\git\estudo-devops ls-remote origin
```

## Exercício
Crie uma pasta de teste, inicie um repositório, faça um commit e confira com `git log --oneline`.
