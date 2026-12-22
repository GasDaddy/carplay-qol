# Build environment for the head unit app (Android 4.4 = API 19, 32-bit ARM).
# Everything here is open source with no license click-through:
#  - Debian: JDK 17, aapt, zipalign, apksigner, framework-res.apk (for aapt -I), smali, mksh
#  - Maven Central: Robolectric android-all 4.4_r1 = the real KitKat framework jar (compile classpath)
#  - Google Maven: R8 jar, which contains d8 (Java bytecode -> dex)
# build.sh builds this image on its first run.
FROM debian:bookworm-slim
RUN apt-get update -qq && DEBIAN_FRONTEND=noninteractive apt-get install -y -qq --no-install-recommends \
      openjdk-17-jdk-headless aapt zipalign apksigner android-framework-res libsmali-java \
      mksh zip unzip make python3 file curl ca-certificates >/dev/null && apt-get clean
RUN mkdir -p /opt/android && cd /opt/android && \
    curl -fsSL -o android-19.jar https://repo1.maven.org/maven2/org/robolectric/android-all/4.4_r1-robolectric-r2/android-all-4.4_r1-robolectric-r2.jar && \
    curl -fsSL -o r8.jar https://dl.google.com/android/maven2/com/android/tools/r8/8.5.35/r8-8.5.35.jar && \
    sha256sum android-19.jar r8.jar > SHA256SUMS
ENV ANDROID_JAR=/opt/android/android-19.jar \
    FRAMEWORK_RES=/usr/share/android-framework-res/framework-res.apk \
    R8_JAR=/opt/android/r8.jar
WORKDIR /w
