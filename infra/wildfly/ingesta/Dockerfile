# WildFly de ingesta-tracking: despliega ingesta-tracking.war (en /ingesta).
# Solo usa Kafka y Mongo, cuyos clientes van dentro del WAR: no necesita driver
# ni datasource. Se construye con el contexto en la raiz del repo:
#   docker build -f infra/wildfly/ingesta/Dockerfile --target prod .

FROM maven:3.9-eclipse-temurin-25 AS build
WORKDIR /src
COPY . .
RUN mvn -B -pl ingesta-tracking -am -DskipTests package


FROM quay.io/wildfly/wildfly:41.0.0.Final-jdk25 AS server

COPY --chown=jboss:jboss infra/wildfly/ingesta/configuracion.cli /tmp/

RUN /opt/jboss/wildfly/bin/jboss-cli.sh --file=/tmp/configuracion.cli \
    && rm -rf /tmp/configuracion.cli /opt/jboss/wildfly/standalone/configuration/standalone_xml_history

# Si la JVM se queda sin memoria, termina en vez de seguir con hilos internos
# muertos (por ejemplo el del consumidor de Kafka) que WildFly no reemplaza; el
# orquestador (restart del compose) la levanta sana. Se agrega en
# standalone.conf para conservar los JAVA_OPTS por defecto (heap, etc.), que
# se pierden si se define la variable JAVA_OPTS.
RUN echo 'JAVA_OPTS="$JAVA_OPTS -XX:+ExitOnOutOfMemoryError"' >> /opt/jboss/wildfly/bin/standalone.conf

EXPOSE 8080

CMD ["/opt/jboss/wildfly/bin/standalone.sh", \
     "-c", "standalone.xml", \
     "-b", "0.0.0.0"]


FROM server AS dev

RUN /opt/jboss/wildfly/bin/add-user.sh admin admin --silent

EXPOSE 9990 8787

CMD ["/opt/jboss/wildfly/bin/standalone.sh", \
     "-c", "standalone.xml", \
     "-b", "0.0.0.0", \
     "-bmanagement", "0.0.0.0"]


FROM server AS prod

COPY --from=build --chown=jboss:jboss /src/ingesta-tracking/target/ingesta-tracking.war /opt/jboss/wildfly/standalone/deployments/
