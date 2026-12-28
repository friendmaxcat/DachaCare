#!/bin/sh
# Gradle start up script for UN*X (Gradle 8.7 wrapper)
set -e
APP_HOME=$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)
APP_BASE_NAME=$(basename -- "$0")
CLASSPATH="$APP_HOME/gradle/wrapper/gradle-wrapper.jar"

if [ -n "$JAVA_HOME" ] && [ -x "$JAVA_HOME/bin/java" ]; then
    JAVA="$JAVA_HOME/bin/java"
else
    JAVA=java
fi

if ! "$JAVA" -version >/dev/null 2>&1; then
    echo "ERROR: Java 17 is required. Set JAVA_HOME or add java to PATH." >&2
    exit 1
fi

exec "$JAVA" -Xmx64m -Xms64m $JAVA_OPTS $GRADLE_OPTS \
    "-Dorg.gradle.appname=$APP_BASE_NAME" \
    -classpath "$CLASSPATH" \
    org.gradle.wrapper.GradleWrapperMain "$@"
