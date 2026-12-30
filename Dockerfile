FROM eclipse-temurin:17-jre
WORKDIR /app
COPY target/reservations-1.0.0.jar /app/reservations.jar
USER 10001:10001
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/reservations.jar"]
CMD ["8080", "0.0.0.0"]
