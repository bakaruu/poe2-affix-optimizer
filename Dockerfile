# Everything in one image: the app, PathOfBuilding-PoE2 and LuaJIT. Easiest way to run it on Windows.
#   docker build -t poe2-affix-optimizer .
#   docker run --rm -p 8080:8080 poe2-affix-optimizer
# Then open http://localhost:8080/swagger-ui.html

FROM debian:bookworm-slim AS pob
RUN apt-get update && apt-get install -y --no-install-recommends git make gcc libc6-dev ca-certificates \
    && rm -rf /var/lib/apt/lists/*
WORKDIR /app
COPY scripts/setup-pob.sh scripts/
COPY pob-bridge pob-bridge
RUN ./scripts/setup-pob.sh && rm -rf .pob/build .pob/PathOfBuilding-PoE2/.git

FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /src
COPY pom.xml .
RUN mvn -q -B dependency:go-offline
COPY src src
RUN mvn -q -B package -DskipTests

FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=pob /app/.pob .pob
COPY pob-bridge pob-bridge
COPY --from=build /src/target/poe2-affix-optimizer-*.jar app.jar
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
