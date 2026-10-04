# TODO: Dockerfile del backend (Java + Maven, corre sobre WildFly).
# Build multi-stage sugerido: stage de build con maven:<version>-eclipse-temurin-<jdk>
# (mvn package) y stage runtime con una imagen oficial de WildFly, copiando
# el .war generado a standalone/deployments/.
