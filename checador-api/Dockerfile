# syntax=docker/dockerfile:1
# API del checador: se compila dentro de Docker (no necesitas Maven ni Java instalados para levantarla).

# ---------- 1. Compilación ----------
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /build

# Primero solo el pom: las dependencias quedan en caché y no se bajan de nuevo si solo cambia el código.
COPY pom.xml .
RUN --mount=type=cache,target=/root/.m2 mvn -B -q dependency:go-offline

COPY src ./src
RUN --mount=type=cache,target=/root/.m2 mvn -B -q -DskipTests package \
    && cp target/checador-api-*.jar /build/app.jar

# ---------- 2. Ejecución ----------
FROM eclipse-temurin:21-jre
WORKDIR /app

# Usuario sin privilegios.
RUN groupadd --system checador && useradd --system --gid checador --no-create-home checador
COPY --from=build /build/app.jar app.jar
USER checador

ENV TZ=UTC \
    JAVA_OPTS="-XX:MaxRAMPercentage=75 -Duser.timezone=UTC"
EXPOSE 8082
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar /app/app.jar"]
