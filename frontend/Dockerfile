# Estagio 1: compila o Angular
FROM node:24-alpine AS build
WORKDIR /app

COPY package.json package-lock.json ./
RUN npm ci

COPY . .
RUN npm run build

# Estagio 2: Nginx sem root servindo os arquivos estaticos
FROM nginxinc/nginx-unprivileged:stable-alpine AS runtime
# Aplica as correcoes de seguranca do Alpine. A instalacao exige root
USER root
RUN apk upgrade --no-cache
USER 101
COPY nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=build /app/dist/frontend/browser /usr/share/nginx/html

EXPOSE 8080
