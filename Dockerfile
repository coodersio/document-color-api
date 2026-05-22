ARG GS_VERSION=10.03.1
ARG GS_BASE_IMAGE=gs-base

FROM ubuntu:24.04 AS gs-builder

ARG GS_VERSION
ENV DEBIAN_FRONTEND=noninteractive

RUN apt-get update && apt-get install -y \
    wget \
    build-essential \
    libxext-dev \
    libx11-dev \
    libpng-dev \
    libjpeg-dev \
    libtiff-dev \
    libfreetype6-dev \
    liblcms2-dev \
    fonts-liberation \
    ca-certificates \
    && rm -rf /var/lib/apt/lists/*

WORKDIR /tmp/gs_build
RUN wget https://github.com/ArtifexSoftware/ghostpdl-downloads/releases/download/gs10031/ghostscript-${GS_VERSION}.tar.gz \
    && tar -xzf ghostscript-${GS_VERSION}.tar.gz \
    && cd ghostscript-${GS_VERSION} \
    && ./configure --prefix=/usr --with-drivers=ALL \
    && make -j"$(nproc)" \
    && make install DESTDIR=/gs \
    && cd / \
    && rm -rf /tmp/gs_build

FROM ubuntu:24.04 AS gs-base

ENV DEBIAN_FRONTEND=noninteractive

RUN apt-get update && apt-get install -y \
    libpng16-16 \
    libjpeg-turbo8 \
    libtiff6 \
    libfreetype6 \
    liblcms2-2 \
    libxext6 \
    libx11-6 \
    fonts-liberation \
    ca-certificates \
    && rm -rf /var/lib/apt/lists/*

COPY --from=gs-builder /gs/usr/ /usr/

RUN gs --version

FROM ubuntu:24.04 AS builder

ENV DEBIAN_FRONTEND=noninteractive

RUN apt-get update && apt-get install -y \
    curl \
    ca-certificates \
    openjdk-17-jdk \
    maven \
    && rm -rf /var/lib/apt/lists/*

WORKDIR /app

COPY pom.xml .

RUN mvn dependency:go-offline -B

COPY src/ src/

RUN mvn clean package -DskipTests -B

FROM ${GS_BASE_IMAGE}

ENV DEBIAN_FRONTEND=noninteractive

RUN apt-get update && apt-get install -y \
    openjdk-17-jre \
    curl \
    ca-certificates \
    && rm -rf /var/lib/apt/lists/*

WORKDIR /app

COPY --from=builder /app/target/*.jar app.jar

COPY icc/ /app/icc/

COPY src/main/resources/application.yml /app/config/application.yml

RUN mkdir -p /app/temp /app/icc/custom && chmod 777 /app/temp /app/icc/custom

ENV JAVA_OPTS="-Xms2g -Xmx12g -XX:+UseG1GC -XX:MaxGCPauseMillis=200 -Djava.awt.headless=true"
ENV SPRING_PROFILES_ACTIVE=prod
ENV ICC_PROFILES_DIR=/app/icc
ENV CUSTOM_ICC_DIR=/app/icc/custom
ENV DOCUMENT_COLOR_TEMP_DIR=/app/temp
ENV DOCUMENT_SOURCE=https://github.com/coodersio/document-color-api
ENV DOCUMENT_LICENSE=AGPL-3.0

EXPOSE 8080

HEALTHCHECK --interval=30s --timeout=10s --start-period=60s --retries=3 \
    CMD curl -f http://localhost:8080/api/pdf/health || exit 1

ENTRYPOINT ["sh", "-c", "java $JAVA_OPTS -jar app.jar --spring.config.location=classpath:/application.yml,file:/app/config/application.yml"]
