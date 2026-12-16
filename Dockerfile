# ===== BUILD STAGE =====
FROM maven:3.9-eclipse-temurin-25-noble AS build

WORKDIR /app

# Cache Maven dependencies
COPY pom.xml .
RUN mvn -B dependency:go-offline

# Build application
COPY src ./src
RUN mvn -B clean package -DskipTests


# ===== RUNTIME STAGE =====
FROM eclipse-temurin:25-jre-noble

# Install Tesseract OCR and native libraries
RUN apt-get update && apt-get install -y --no-install-recommends \
    tesseract-ocr \
    tesseract-ocr-eng \
    tesseract-ocr-hun \
    libtesseract-dev \
    libleptonica-dev \
    && rm -rf /var/lib/apt/lists/*

WORKDIR /app

# Copy executable Spring Boot JAR
COPY --from=build /app/target/*.jar app.jar

# Tesseract 5 language data
ENV TESSDATA_PREFIX=/usr/share/tesseract-ocr/5/tessdata

# Create application directories
RUN mkdir -p /storage/documents /app/logs

EXPOSE 8080

ENTRYPOINT ["java", "--enable-native-access=ALL-UNNAMED", "-jar", "app.jar"]