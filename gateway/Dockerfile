FROM maven:3.9-eclipse-temurin-17 AS builder
WORKDIR /app
COPY settings.xml /root/.m2/settings.xml
COPY . .

RUN mvn clean package -DskipTests -B
# RUN mvn clean package -pl gateway -am -DskipTests -B

FROM eclipse-temurin:17-jre
WORKDIR /app
COPY --from=builder /app/gateway/target/gateway-1.0.0.jar app.jar
EXPOSE 7573
ENTRYPOINT ["java", "-jar", "app.jar"]
