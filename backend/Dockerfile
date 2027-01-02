# Estagio 1: compila (tem JDK e Maven Wrapper)
FROM eclipse-temurin:21-jdk-alpine AS build
WORKDIR /app

# Primeiro so o que define as dependencias, para aproveitar o cache
COPY .mvn/ .mvn/
COPY mvnw pom.xml ./
RUN chmod +x mvnw && ./mvnw -B dependency:go-offline

COPY src/ src/
RUN ./mvnw -B package -DskipTests

# Estagio 2: executa (so JRE e o jar)
FROM eclipse-temurin:21-jre-alpine AS runtime
# Aplica as correcoes de seguranca do Alpine
RUN apk upgrade --no-cache
WORKDIR /app

RUN addgroup -S app && adduser -S app -G app
COPY --from=build /app/target/app.jar app.jar
USER app

EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
