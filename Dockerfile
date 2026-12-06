FROM maven:3.9-eclipse-temurin-21 AS construccion
WORKDIR /app
COPY pom.xml .
COPY kapikua-common/pom.xml kapikua-common/
COPY monolito/pom.xml monolito/
RUN mvn -q -B -pl monolito -am dependency:go-offline
COPY kapikua-common/src kapikua-common/src
COPY monolito/src monolito/src
RUN mvn -q -B -pl monolito -am -DskipTests -Djacoco.skip=true package

FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=construccion /app/monolito/target/monolito-*.jar app.jar
EXPOSE 8080
ENV JAVA_OPTS="-XX:MaxRAMPercentage=75"
CMD ["sh", "-c", "java $JAVA_OPTS -jar app.jar"]
