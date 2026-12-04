FROM maven:3.9.10-eclipse-temurin-21 AS build
WORKDIR /build
COPY pom.xml ./
COPY src ./src
RUN --mount=type=cache,target=/root/.m2 mvn --batch-mode --no-transfer-progress package

FROM eclipse-temurin:21-jre-alpine AS runtime
RUN apk add --no-cache curl \
    && addgroup -S -g 10001 tuctuc \
    && adduser -S -D -H -u 10001 -G tuctuc tuctuc \
    && mkdir -p /app/uploads \
    && chown -R tuctuc:tuctuc /app
WORKDIR /app
COPY --from=build --chown=tuctuc:tuctuc /build/target/tuctuc-manager-0.0.1-SNAPSHOT.jar /app/app.jar
USER 10001:10001
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
