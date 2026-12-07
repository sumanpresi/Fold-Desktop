#!/bin/sh
##############################################################################
# Gradle start up script for POSIX generated for Gradle 8.7
##############################################################################

APP_HOME=$( cd "${APP_HOME:-./}" && pwd -P ) || exit
CLASSPATH=$APP_HOME/gradle/wrapper/gradle-wrapper.jar

if [ ! -f "$CLASSPATH" ]; then
  echo "ERROR: gradle/wrapper/gradle-wrapper.jar is not present in this offline archive." >&2
  echo "Run 'gradle wrapper --gradle-version 8.7' once with Gradle installed, or open the project in Android Studio / GitHub Actions." >&2
  exit 1
fi

if [ -n "$JAVA_HOME" ] ; then
  JAVACMD=$JAVA_HOME/bin/java
else
  JAVACMD=java
fi

exec "$JAVACMD" $DEFAULT_JVM_OPTS $JAVA_OPTS $GRADLE_OPTS \
  "-Dorg.gradle.appname=gradlew" \
  -classpath "$CLASSPATH" \
  org.gradle.wrapper.GradleWrapperMain "$@"
