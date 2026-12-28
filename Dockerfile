FROM eclipse-temurin:21-jdk AS build
WORKDIR /build
COPY .mvn .mvn
COPY mvnw pom.xml ./
COPY src src
RUN sh mvnw -B -ntp verify && cp target/wallet-api-*.jar /wallet.jar

FROM eclipse-temurin:21-jre
WORKDIR /app
RUN mkdir data && chown 10001:10001 data
COPY --from=build /wallet.jar wallet.jar
USER 10001:10001
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "wallet.jar"]
