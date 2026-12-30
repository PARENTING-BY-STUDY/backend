# 1. jar 빌드
FROM eclipse-temurin:21-jdk AS build
WORKDIR /workspace

# 의존성 먼저 설치 (빌드 캐시)
COPY gradlew settings.gradle build.gradle ./
COPY gradle ./gradle
RUN chmod +x gradlew && ./gradlew dependencies --no-daemon --quiet > /dev/null

COPY src ./src
RUN ./gradlew bootJar --no-daemon --quiet

# 2. jar 실행
FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /workspace/build/libs/*.jar app.jar
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]