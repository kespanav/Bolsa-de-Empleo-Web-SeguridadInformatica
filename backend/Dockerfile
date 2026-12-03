# ==========================================
# ETAPA 1: Compilación (Build Stage)
# ==========================================
FROM maven:3.9.6-eclipse-temurin-17 AS build
WORKDIR /app

# Copiar archivos de dependencias para aprovechar la caché de Docker
COPY pom.xml ./
RUN mvn dependency:go-offline -B

# Copiar el código fuente y compilar el paquete JAR omitiendo tests
COPY src ./src
RUN mvn clean package -DskipTests -B

# ==========================================
# ETAPA 2: Ejecución (Runtime Stage)
# ==========================================
FROM eclipse-temurin:17-jre-alpine
WORKDIR /app

# Crear usuario sin privilegios por seguridad
RUN addgroup -S appgroup && adduser -S appuser -G appgroup

# Copiar el JAR generado desde la etapa de compilación
COPY --from=build /app/target/*.jar app.jar
RUN chown -R appuser:appgroup /app

USER appuser

# Exponer el puerto del Backend
EXPOSE 8080

# Parámetros JVM optimizados para contenedores
ENTRYPOINT ["java", "-XX:+UseContainerSupport", "-XX:MaxRAMPercentage=75.0", "-Djava.security.egd=file:/dev/./urandom", "-jar", "app.jar"]
