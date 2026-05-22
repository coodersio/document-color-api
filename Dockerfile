ARG GS_VERSION=10.03.1
ARG GS_BASE_IMAGE=gs-base

# ================================
# Stage 0: Ghostscript Build (Ubuntu 24.04)
# ================================
FROM ubuntu:24.04 AS gs-builder

ARG GS_VERSION
ENV DEBIAN_FRONTEND=noninteractive

# 安装编译依赖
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

# 编译并安装指定版本 Ghostscript
WORKDIR /tmp/gs_build
RUN wget https://github.com/ArtifexSoftware/ghostpdl-downloads/releases/download/gs10031/ghostscript-${GS_VERSION}.tar.gz \
    && tar -xzf ghostscript-${GS_VERSION}.tar.gz \
    && cd ghostscript-${GS_VERSION} \
    && ./configure --prefix=/usr --with-drivers=ALL \
    && make -j"$(nproc)" \
    && make install DESTDIR=/gs \
    && cd / \
    && rm -rf /tmp/gs_build

# ================================
# Stage 0b: Ghostscript Base (Ubuntu 24.04)
# ================================
FROM ubuntu:24.04 AS gs-base

ENV DEBIAN_FRONTEND=noninteractive

# 运行时依赖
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

# 验证 Ghostscript 安装
RUN gs --version

# ================================
# Stage 1: Build Stage (Ubuntu 24.04)
# ================================
FROM ubuntu:24.04 AS builder

ENV DEBIAN_FRONTEND=noninteractive

# 安装构建依赖 + JDK/Maven
RUN apt-get update && apt-get install -y \
    curl \
    ca-certificates \
    openjdk-17-jdk \
    maven \
    && rm -rf /var/lib/apt/lists/*

WORKDIR /app

# 复制 pom.xml 和依赖（利用 Docker 缓存）
COPY pom.xml .

# 下载依赖（单独一层，提高缓存效率）
RUN mvn dependency:go-offline -B

# 复制源代码
COPY src/ src/

# 构建项目（跳过测试以加快构建速度）
RUN mvn clean package -DskipTests -B

# ================================
# Stage 2: Runtime Stage (Ubuntu 24.04 + GS Base)
# ================================
FROM ${GS_BASE_IMAGE}

ENV DEBIAN_FRONTEND=noninteractive

# 安装运行时依赖 + JRE
RUN apt-get update && apt-get install -y \
    openjdk-17-jre \
    curl \
    ca-certificates \
    && rm -rf /var/lib/apt/lists/*

WORKDIR /app

# 从构建阶段复制 JAR 文件
COPY --from=builder /app/target/*.jar app.jar

# 复制 ICC Profile 文件
COPY icc/ /app/icc/

# 复制配置文件（如果有）
COPY src/main/resources/application.yml /app/config/application.yml

# Runtime workspaces and uploaded custom ICC profiles are mutable runtime data.
RUN mkdir -p /app/temp /app/icc/custom && chmod 777 /app/temp /app/icc/custom

# 设置环境变量
ENV JAVA_OPTS="-Xms2g -Xmx12g -XX:+UseG1GC -XX:MaxGCPauseMillis=200 -Djava.awt.headless=true"
ENV SPRING_PROFILES_ACTIVE=prod
ENV ICC_PROFILES_DIR=/app/icc
ENV CUSTOM_ICC_DIR=/app/icc/custom
ENV DOCUMENT_COLOR_TEMP_DIR=/app/temp
ENV DOCUMENT_SOURCE=https://github.com/coodersio/document-color-api
ENV DOCUMENT_LICENSE=AGPL-3.0

# 暴露端口
EXPOSE 8080

# 健康检查
HEALTHCHECK --interval=30s --timeout=10s --start-period=60s --retries=3 \
    CMD curl -f http://localhost:8080/api/pdf/health || exit 1

# 启动应用
ENTRYPOINT ["sh", "-c", "java $JAVA_OPTS -jar app.jar --spring.config.location=classpath:/application.yml,file:/app/config/application.yml"]
