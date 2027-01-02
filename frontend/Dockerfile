# Estagio 1: compila o Angular
FROM node:24-alpine AS build
WORKDIR /app

COPY package.json package-lock.json ./
RUN npm ci

COPY . .
RUN npm run build

# Estagio 2: Nginx sem root servindo os arquivos estaticos
# Variante "slim": so o Nginx, sem os modulos que nao usamos
FROM nginxinc/nginx-unprivileged:stable-alpine-slim AS runtime
# Correcoes de seguranca. A instalacao exige root
USER root
# O Nginx vem do repositorio nginx.org, por isso precisa ser pedido a parte
RUN apk upgrade --no-cache \
 && apk add --no-cache \
      --repository "https://nginx.org/packages/alpine/v$(egrep -o '^[0-9]+\.[0-9]+' /etc/alpine-release)/main" \
      'nginx>=1.30.7'
USER 101
COPY nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=build /app/dist/frontend/browser /usr/share/nginx/html

EXPOSE 8080
