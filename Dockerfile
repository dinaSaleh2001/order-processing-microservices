# Build one service: docker build --build-arg MODULE=order-service .
FROM maven:3.9-eclipse-temurin-21 AS build
ARG MODULE
WORKDIR /src
COPY . .
# locked: the three builds share the Maven cache, so they take turns
RUN --mount=type=cache,target=/root/.m2,sharing=locked mvn -B -q -pl ${MODULE} -am package -DskipTests

FROM eclipse-temurin:21-jre-noble
ARG MODULE
# curl is used by the health checks in docker-compose.yml
RUN apt-get update \
    && apt-get install -y --no-install-recommends curl \
    && rm -rf /var/lib/apt/lists/* \
    && useradd --system --uid 10001 app
WORKDIR /app
COPY --from=build /src/${MODULE}/target/${MODULE}-*.jar app.jar
# A number, so that Kubernetes can check that the user is not root
USER 10001
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
