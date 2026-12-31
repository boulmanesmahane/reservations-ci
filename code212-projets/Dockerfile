FROM eclipse-temurin:17-jre
WORKDIR /app
ARG GIT_REVISION
ARG GIT_DIRTY=true
ARG JAR_SHA256
LABEL org.opencontainers.image.title="code212-projets" \
      org.opencontainers.image.source="https://github.com/boulmanesmahane/reservations-ci" \
      org.opencontainers.image.revision="${GIT_REVISION}" \
      ma.uca.code212.git.dirty="${GIT_DIRTY}" \
      ma.uca.code212.jar.sha256="${JAR_SHA256}"
COPY target/code212-projets-1.0.0.jar /app/code212-projets.jar
USER 10001:10001
RUN test -n "$GIT_REVISION" && test -n "$JAR_SHA256" && \
    echo "$JAR_SHA256  /app/code212-projets.jar" | sha256sum -c -
EXPOSE 8081
ENTRYPOINT ["java", "-jar", "/app/code212-projets.jar"]
CMD ["8081", "0.0.0.0"]
