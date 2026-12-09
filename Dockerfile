# Construye cualquier módulo ejecutable: docker build --build-arg MODULO=gateway|cumplimiento-service|identidad-service|evaluacion-service|billetera-service|credito-service|asistente-service .
FROM maven:3.9-eclipse-temurin-21 AS construccion
ARG MODULO
WORKDIR /app
COPY pom.xml .
COPY kapikua-common/pom.xml kapikua-common/
COPY cumplimiento-service/pom.xml cumplimiento-service/
COPY identidad-service/pom.xml identidad-service/
COPY evaluacion-service/pom.xml evaluacion-service/
COPY billetera-service/pom.xml billetera-service/
COPY credito-service/pom.xml credito-service/
COPY asistente-service/pom.xml asistente-service/
COPY gateway/pom.xml gateway/
RUN mvn -q -B -pl ${MODULO} -am dependency:go-offline
COPY kapikua-common/src kapikua-common/src
COPY cumplimiento-service/src cumplimiento-service/src
COPY identidad-service/src identidad-service/src
COPY evaluacion-service/src evaluacion-service/src
COPY billetera-service/src billetera-service/src
COPY credito-service/src credito-service/src
COPY asistente-service/src asistente-service/src
COPY gateway/src gateway/src
RUN mvn -q -B -pl ${MODULO} -am -DskipTests -Djacoco.skip=true package

FROM eclipse-temurin:21-jre
ARG MODULO
WORKDIR /app
COPY --from=construccion /app/${MODULO}/target/${MODULO}-*.jar app.jar
ENV JAVA_OPTS="-XX:MaxRAMPercentage=75"
CMD ["sh", "-c", "java $JAVA_OPTS -jar app.jar"]
