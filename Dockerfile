FROM node:24.21.0-bookworm-slim AS client
WORKDIR /build/client
COPY client/package.json client/package-lock.json ./
RUN npm ci --no-audit --no-fund
COPY client/ ./
RUN npm run build

FROM azul/zulu-openjdk:25.0.4.1-jdk AS server
WORKDIR /build/server
COPY server/gradlew server/build.gradle server/settings.gradle server/gradle.properties ./
COPY server/gradle ./gradle
RUN chmod +x gradlew && ./gradlew dependencies --no-daemon --quiet > /dev/null
COPY server/src ./src
COPY --from=client /build/client/dist ./src/main/resources/static
RUN ./gradlew bootJar --no-daemon --quiet

FROM azul/zulu-openjdk:25.0.4.1-jre
RUN apt-get update && apt-get install -y --no-install-recommends python3 python3-venv \
    && rm -rf /var/lib/apt/lists/*
COPY bridge/requirements.txt /app/bridge/requirements.txt
RUN python3 -m venv /opt/bridge && /opt/bridge/bin/pip install --no-cache-dir -r /app/bridge/requirements.txt
COPY bridge/*.py /app/bridge/
COPY scoring/ /app/scoring/
COPY --from=server /build/server/build/libs/sjm-reviewer-1.0.0.jar /app/server.jar
RUN useradd --system --uid 10001 --home-dir /app app && mkdir -p /data && chown app /data
ENV APP_PYTHON=/opt/bridge/bin/python APP_BRIDGE_DIR=/app/bridge APP_SCORING_DIR=/app/scoring APP_DATA_DIR=/data \
    SERVER_ADDRESS=0.0.0.0 PYTHONDONTWRITEBYTECODE=1 TZ=Europe/Berlin
USER 10001
WORKDIR /app
VOLUME /data
EXPOSE 8080
HEALTHCHECK --interval=30s --timeout=5s --start-period=90s --retries=3 CMD ["/opt/bridge/bin/python", "-c", \
  "import urllib.request; urllib.request.urlopen('http://localhost:8080/actuator/health', timeout=4)"]
ENTRYPOINT ["java", "-jar", "/app/server.jar"]
