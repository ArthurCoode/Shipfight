# Imagem da API. Build a partir de backend/ (o Compose já faz isso):
#   docker build -f arena-api/Dockerfile -t arena-api backend
#
# Multi-stage: o JDK e o Maven ficam só no estágio de build; a imagem final tem só o JRE e o jar.
FROM eclipse-temurin:21-jdk AS build
WORKDIR /src
COPY . .
RUN sh mvnw -B -q -pl arena-api -am package -DskipTests

FROM eclipse-temurin:21-jre
RUN useradd --system --uid 10010 --no-create-home --shell /usr/sbin/nologin arena
COPY --from=build /src/arena-api/target/arena-api.jar /app/arena-api.jar
USER arena
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/arena-api.jar"]
