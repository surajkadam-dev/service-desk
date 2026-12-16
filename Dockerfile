FROM eclipse-temurin:21-jdk-jammy AS build
WORKDIR /build
COPY .mvn .mvn
COPY mvnw pom.xml ./
COPY src src
RUN sed -i 's/\r$//' mvnw && sh mvnw -B -DskipTests package

FROM eclipse-temurin:21-jre-jammy
RUN apt-get update && apt-get install -y --no-install-recommends curl fontconfig fonts-dejavu-core && rm -rf /var/lib/apt/lists/* && useradd --create-home desk
WORKDIR /app
COPY --from=build /build/target/service-desk-*.jar app.jar
USER desk
EXPOSE 8080
HEALTHCHECK --start-period=60s --interval=20s CMD curl -fsS http://localhost:8080/actuator/health || exit 1
ENTRYPOINT ["java","-Djava.awt.headless=true","-jar","app.jar"]
