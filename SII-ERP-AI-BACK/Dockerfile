# Etapa 1: Build
FROM eclipse-temurin:21-jdk-alpine AS builder
WORKDIR /app
# Copiar wrappers y configuración
COPY gradlew .
COPY gradle gradle
COPY build.gradle .
COPY settings.gradle .
COPY gradle.properties .
# Otorgar permisos al wrapper y descargar dependencias
RUN chmod +x gradlew
RUN ./gradlew dependencies --no-daemon

# Copiar el código fuente y compilar
COPY src src
RUN ./gradlew bootJar -x test --no-daemon

# Etapa 2: Runtime
FROM eclipse-temurin:21-jre-alpine
WORKDIR /app
# Usuario sin privilegios: el proceso no corre como root dentro del contenedor.
RUN addgroup -S app && adduser -S app -G app
COPY --from=builder --chown=app:app /app/build/libs/*.jar app.jar
USER app

EXPOSE 8080

HEALTHCHECK --interval=30s --timeout=5s --start-period=60s --retries=3 \
  CMD wget -q --spider http://localhost:8080/actuator/health || exit 1

# --enable-preview es obligatorio: el código usa ScopedValue y StructuredTaskScope (Java 21 preview).
# Sin él la aplicación no arranca.
ENTRYPOINT ["java", "--enable-preview", "-XX:+UseContainerSupport", "-XX:MaxRAMPercentage=75.0", "-jar", "app.jar"]
