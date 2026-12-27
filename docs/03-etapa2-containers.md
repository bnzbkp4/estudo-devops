# Etapa 2: Containers e teste local

```
Navegador -> localhost:8081 -> [frontend: Nginx:8080] --/api--> [backend: Java:8080]
```

Comandos para PowerShell, em `C:\git\estudo-devops`.

## Conceitos

| Termo | O que é |
|---|---|
| Dockerfile | Receita para construir uma imagem |
| Imagem | Pacote imutável com a aplicação e o que ela precisa |
| Container | Uma imagem em execução |
| Rede | Permite que containers se encontrem pelo nome |
| Compose | Descreve vários containers em um arquivo |

**Multi-stage:** o primeiro estágio compila, o segundo só executa. JDK, Maven, Node e
código-fonte ficam fora da imagem final.

## 1. `backend/Dockerfile`

| Linha | O que faz |
|---|---|
| `FROM eclipse-temurin:21-jdk-alpine AS build` | Imagem com JDK; o estágio se chama `build` |
| `WORKDIR /app` | Pasta de trabalho dentro da imagem |
| `COPY .mvn/ .mvn/` e `COPY mvnw pom.xml ./` | Copia só o que define as dependências |
| `RUN chmod +x mvnw && ./mvnw -B dependency:go-offline` | Baixa as dependências |
| `COPY src/ src/` | Copia o código |
| `RUN ./mvnw -B package -DskipTests` | Gera o jar; os testes rodam no CI (etapa 5) |
| `FROM eclipse-temurin:21-jre-alpine` | Novo estágio, só com o necessário para executar |
| `RUN addgroup ... adduser ...` | Cria um usuário sem privilégios |
| `COPY --from=build /app/target/app.jar app.jar` | Traz o jar do estágio `build` |
| `USER app` | O processo não roda como root |
| `EXPOSE 8080` | Documenta a porta (não a publica) |
| `ENTRYPOINT ["java","-jar","app.jar"]` | Comando ao iniciar o container |

**Cache:** o Docker reaproveita cada linha enquanto os arquivos dela não mudam. Por isso as
dependências vêm antes do código: mudar um `.java` não baixa tudo de novo.

## 2. `frontend/Dockerfile`

| Linha | O que faz |
|---|---|
| `FROM node:24-alpine AS build` | Node 24 (LTS) para compilar o Angular |
| `WORKDIR /app` | Pasta de trabalho |
| `COPY package.json package-lock.json ./` | Lista de dependências |
| `RUN npm ci` | Instala exatamente as versões do lock |
| `COPY . .` | Copia o resto do projeto |
| `RUN npm run build` | Gera os arquivos estáticos |
| `FROM nginxinc/nginx-unprivileged:stable-alpine` | Nginx que roda sem root |
| `COPY nginx.conf /etc/nginx/conf.d/default.conf` | Nossa configuração |
| `COPY --from=build .../browser /usr/share/nginx/html` | O Angular compilado |
| `EXPOSE 8080` | Porta do Nginx |

O `.dockerignore` de cada pasta impede o envio de `node_modules/` e `target/` para o build.

## 3. `frontend/nginx.conf`

| Trecho | O que faz |
|---|---|
| `listen 8080` | Porta (sem root não se usa a 80) |
| `server_name _` | Aceita qualquer nome de host |
| `root` e `index` | Onde estão os arquivos do Angular |
| `location /api/` + `proxy_pass http://backend:8080` | Repassa a API ao container `backend` |
| `proxy_set_header ...` | Informa ao backend o host, o IP e o protocolo originais |
| `try_files $uri $uri/ /index.html` | Rotas do Angular não dão 404 |

Papel do Nginx aqui: servidor de arquivos estáticos e proxy reverso. O navegador fala com
um endereço só, então não há CORS, e o backend não fica exposto.

## 4. `compose.yaml`

| Chave | O que faz |
|---|---|
| `name` | Nome do projeto, prefixo dos containers e da rede |
| `services` | Lista de containers |
| `build` | Pasta que tem o Dockerfile |
| `image` | Nome e tag da imagem gerada |
| `environment` | Variáveis de ambiente (`APP_VERSAO`) |
| `healthcheck.test` | Comando que verifica se a aplicação responde |
| `interval`, `timeout`, `retries` | De quanto em quanto tempo, quanto esperar, quantas falhas |
| `start_period` | Tolerância enquanto o Java inicia |
| `ports: "8081:8080"` | Porta do seu PC : porta do container |
| `depends_on` + `service_healthy` | O front só sobe com o backend saudável |

O Compose cria uma rede própria, e o nome do serviço (`backend`) vira nome de host.

## 5. Guia com Compose (o dia a dia)

1. Iniciar o Docker:
   ```powershell
   docker desktop start
   ```
2. Validar o arquivo:
   ```powershell
   docker compose config --quiet
   ```
3. Construir as imagens e subir em segundo plano:
   ```powershell
   docker compose up --build -d --wait
   ```
4. Ver os containers:
   ```powershell
   docker compose ps
   ```
5. Testar (e abrir http://localhost:8081):
   ```powershell
   curl.exe http://localhost:8081/api/mensagem
   ```
6. Acompanhar os logs (`Ctrl+C` sai):
   ```powershell
   docker compose logs -f
   ```
7. Entrar em um container (`exit` sai):
   ```powershell
   docker compose exec backend sh
   ```
8. Parar e remover containers e rede:
   ```powershell
   docker compose down
   ```

## 6. Guia sem Compose (para entender o que ele faz)

Rode `docker compose down` antes, para liberar a porta.

1. Criar a rede:
   ```powershell
   docker network create estudo-net
   ```
2. Criar as imagens (`-t` dá nome e tag; o último argumento é a pasta):
   ```powershell
   docker build -t estudo-devops/backend:local ./backend
   ```
   ```powershell
   docker build -t estudo-devops/frontend:local ./frontend
   ```
3. Listar as imagens:
   ```powershell
   docker images
   ```
4. Rodar o backend (o `--name` precisa ser `backend`, usado no `nginx.conf`):
   ```powershell
   docker run -d --name backend --network estudo-net -e APP_VERSAO=manual estudo-devops/backend:local
   ```
5. Rodar o frontend, depois do backend:
   ```powershell
   docker run -d --name frontend --network estudo-net -p 8081:8080 estudo-devops/frontend:local
   ```
6. Conferir:
   ```powershell
   docker ps
   ```
   ```powershell
   docker logs backend
   ```
7. Limpar:
   ```powershell
   docker stop frontend backend
   ```
   ```powershell
   docker rm frontend backend
   ```
   ```powershell
   docker network rm estudo-net
   ```

`-d` roda em segundo plano, `-e` define variável, `-p` publica porta, `--network` liga à rede.

## Erros comuns

| Sintoma | Causa provável |
|---|---|
| `500 ... dockerDesktopLinuxEngine` | Docker parado |
| `port is already allocated` | Porta 8081 em uso |
| Nginx: `host not found in upstream "backend"` | Frontend iniciado sem o backend na mesma rede |
| `./mvnw: not found` | `mvnw` com fim de linha do Windows (ver `.gitattributes`) |
| Mudança no código não aparece | Faltou `--build` |

## Exercício

1. Troque `APP_VERSAO` no `compose.yaml` e suba de novo.
2. Publique o frontend na porta 9090.
3. Altere um texto do Angular, rode com `--build` e observe quais passos vieram do cache.
