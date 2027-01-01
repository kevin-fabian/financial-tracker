# syntax=docker/dockerfile:1.7

ARG APP_UID=10001
ARG APP_GID=10001
ARG APP_HOME=/opt/app
ARG APP_JAR=app/target/*.jar

FROM eclipse-temurin:25-jre-alpine AS jvm-runtime

ARG APP_UID
ARG APP_GID
ARG APP_HOME
ARG APP_JAR

# Install curl for healthcheck
RUN apk add --no-cache curl

# Create a locked-down, non-root runtime user.
RUN addgroup -g "${APP_GID}" app \
	&& adduser -u "${APP_UID}" -G app \
	-D -H -s /usr/sbin/nologin app

WORKDIR ${APP_HOME}

COPY --chown=${APP_UID}:${APP_GID} ${APP_JAR} app.jar

USER ${APP_UID}:${APP_GID}

EXPOSE 9000

ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-Djava.security.egd=file:/dev/urandom", "-jar", "/opt/app/app.jar"]
