# Etapa 1: Aplicação mínima

```
Navegador -> Angular (4200) --/api--> Spring Boot (8080)
```

Comandos para PowerShell, a partir de `C:\git\estudo-devops`.

## Parte A: Backend (Spring Boot 4.2.1, Java 21)

### 1. Arquivos criados à mão

| Arquivo | Papel |
|---|---|
| `backend/pom.xml` | Dependências e build do Maven |
| `.../BackendApplication.java` | Ponto de entrada |
| `.../MensagemController.java` | `GET /api/mensagem` |
| `.../application.properties` | Porta, versão e health check |
| `.../MensagemControllerTest.java` | Teste do endpoint |

Dependências: `webmvc` (API REST), `actuator` (health check) e `webmvc-test` (testes).

A propriedade `app.versao` pode ser trocada pela variável de ambiente `APP_VERSAO`.

Em um próximo projeto, o site https://start.spring.io gera essa estrutura.

### 2. Gerar o Maven Wrapper

```powershell
cd backend
```

```powershell
mvn wrapper:wrapper
```

Cria o `mvnw` e o `mvnw.cmd`, que baixam a versão certa do Maven. Assim o Docker e o CI
não precisam ter o Maven instalado.

### 3. Testar e empacotar

```powershell
.\mvnw.cmd package
```

Compila, roda os testes e gera `target\app.jar`. Esperado: `Tests run: 1, Failures: 0` e `BUILD SUCCESS`.
Para rodar só os testes: `.\mvnw.cmd test`.

### 4. Rodar

```powershell
java "-Djdk.net.unixdomain.tmpdir=C:\Users\Public" -jar target\app.jar
```

### 5. Conferir (em outro terminal)

```powershell
curl.exe http://localhost:8080/api/mensagem
```

```powershell
curl.exe http://localhost:8080/actuator/health
```

Esperado: a mensagem em JSON e `"status":"UP"`.

### Erro comum: `Unable to establish loopback connection`

Aconteceu nesta máquina. O Java no Windows cria um arquivo de socket na pasta temporária
e a conexão falha. A opção `-Djdk.net.unixdomain.tmpdir` usa outra pasta. É um ajuste só
do Windows: não vai para o código nem para o container.

## Parte B: Frontend (Angular 22)

### 1. Criar o projeto

```powershell
cd C:\git\estudo-devops
```

```powershell
npx -y "@angular/cli@22" new frontend --directory frontend --defaults --skip-git --ssr=false --style=css --routing=false --ai-config=none
```

| Opção | Efeito |
|---|---|
| `npx -y @angular/cli@22` | Usa o CLI 22 sem instalar globalmente (o CLI 21 não suporta Node 26) |
| `--directory` | Pasta de destino |
| `--defaults` | Não faz perguntas |
| `--skip-git` | Não cria outro repositório |
| `--ssr=false` | Sem renderização no servidor: gera só arquivos estáticos |
| `--style=css`, `--routing=false` | CSS puro, sem rotas |
| `--ai-config=none` | Sem arquivos de configuração de IA |

### 2. Arquivos alterados

| Arquivo | Mudança |
|---|---|
| `src/app/app.ts` | Busca `/api/mensagem` com `httpResource` |
| `src/app/app.html` e `app.css` | A tela |
| `src/app/app.config.ts` | `provideHttpClient()` |
| `src/app/app.spec.ts` | Teste com backend simulado |
| `proxy.conf.json` | Repassa `/api` para a porta 8080 |
| `angular.json` | `serve.options.proxyConfig` aponta para o proxy |

**Por que o proxy:** o código chama `/api`, sem host nem porta. Em desenvolvimento quem
repassa é o Angular; nos containers será o Nginx. O código não muda entre ambientes e não
há problema de CORS.

### 3. Testar, compilar e rodar

```powershell
cd frontend
```

```powershell
npm test -- --watch=false
```

```powershell
npm run build
```

O resultado fica em `dist\frontend\browser`. É essa pasta que o Nginx vai servir.

```powershell
npm start
```

Abrir http://localhost:4200 com o backend rodando. Esperado: "Ola do backend!" e "Versão do backend: local".

Para parar os servidores: `Ctrl+C`.

## Exercício

1. Adicione um campo `ambiente` na resposta do backend e mostre-o na tela.
2. Atualize os dois testes.
3. Pare o backend e veja a mensagem de erro na tela.
