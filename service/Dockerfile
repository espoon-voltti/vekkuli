FROM eclipse-temurin:25-noble AS base
ARG CACHE_BUST

LABEL maintainer="https://github.com/espoon-voltti/vekkuli"

ENV LC_ALL=C.UTF-8
ENV LANG=C.UTF-8
ENV LANGUAGE=C.UTF-8

ARG S3_DOWNLOADER_VERSION=v1.6.0
ARG S3_DOWNLOADER_SHA256="f69116f2e2eeb78fa6297e053ed7f311a1bf120c0ff0ea3c966335223f94a5e9"

RUN apt-get update \
 && apt-get -y dist-upgrade \
 && DEBIAN_FRONTEND=noninteractive apt-get install -y --no-install-recommends \
      tzdata \
      ca-certificates \
      curl \
      unzip \
 && ln -fs /usr/share/zoneinfo/Europe/Helsinki /etc/localtime \
 && dpkg-reconfigure --frontend noninteractive tzdata \
 && rm -rf /var/lib/apt/lists/* \
 && curl -sSfL https://github.com/espoon-voltti/s3-downloader/releases/download/${S3_DOWNLOADER_VERSION}/s3downloader-linux-amd64 \
       -o /bin/s3download \
 && echo "${S3_DOWNLOADER_SHA256}  /bin/s3download" | sha256sum -c - \
 && chmod +x /bin/s3download

FROM base AS builder

# libatomic1 is needed by the Node binary bundled in the Playwright driver (>= 1.65),
# which must be runnable before `playwright install-deps` can install anything.
RUN apt-get update \
 && DEBIAN_FRONTEND=noninteractive apt-get install -y --no-install-recommends \
      libatomic1 \
 && rm -rf /var/lib/apt/lists/*

WORKDIR /app

COPY ./gradle/ ./gradle/
COPY ./gradlew ./build.gradle.kts ./gradle.properties ./settings.gradle.kts ./webpack.config.js ./index.js ./htmx.js ./

RUN ./gradlew resolveDependencies \
 && ./gradlew e2eTestDeps \
 && ./gradlew copyDownloadOnlyDeps

COPY . .

RUN ./gradlew compileSass \
 && ./gradlew bundleJs

# --offline is used to be sure that all dependencies are installed in previous steps
RUN ./gradlew --offline --no-daemon ktlintCheck
RUN ./gradlew --offline --no-daemon assemble  \
 && unzip -oq build/libs/vekkuli-service-boot.jar -d target

FROM base

WORKDIR /app

COPY ./entrypoint.sh entrypoint.sh
ENTRYPOINT ["./entrypoint.sh"]

ENV USERNAME=vekkuli
ENV HOME_DIR=/home/${USERNAME}
ENV USER_ID=1000
ENV GROUP_ID=1000

# Remove ubuntu user that exists in noble base image with GID 1000
RUN userdel -r ubuntu || true \
 && addgroup --gid ${GROUP_ID} ${USERNAME} \
 && adduser --uid ${USER_ID} --gid ${GROUP_ID} --gecos "" -q --home ${HOME_DIR} --disabled-password ${USERNAME} \
 && mkdir -p /config \
 && chown ${USERNAME}:${USERNAME} /config

VOLUME /config
VOLUME /tmp

COPY --from=builder /app/build/download-only/dd-java-agent.jar /opt/dd-java-agent.jar
COPY ./dd-jmxfetch/ /etc/jmxfetch/
COPY --from=builder /app/target/ .

USER ${USERNAME}

ARG build=none
ARG commit=none
ENV APP_BUILD="$build"
ENV APP_COMMIT="$commit"
LABEL fi.espoo.build="$build" \
      fi.espoo.commit="$commit"
