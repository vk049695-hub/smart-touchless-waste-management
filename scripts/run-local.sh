#!/usr/bin/env bash
# Starts the backend with the in-memory H2 database (no Neon needed).
# Works from any directory; uses a local JDK/Maven from ../.tools when
# they are not on the PATH.
set -e

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
TOOLS="$ROOT/../.tools"

if command -v java >/dev/null 2>&1; then
  JAVA_HOME_DEFAULT="$(dirname "$(dirname "$(command -v java)")")"
else
  JAVA_HOME_DEFAULT="$(ls -d "$TOOLS"/zulu* 2>/dev/null | head -1)"
fi

if [ -z "${JAVA_HOME_DEFAULT:-}" ]; then
  echo "No JDK found. Install JDK 21 or place one in $TOOLS." >&2
  exit 1
fi
export JAVA_HOME="$JAVA_HOME_DEFAULT"
export PATH="$JAVA_HOME/bin:$PATH"

if command -v mvn >/dev/null 2>&1; then
  MVN="mvn"
else
  MVN="$TOOLS/apache-maven-3.9.9/bin/mvn"
fi

echo "Using JDK: $JAVA_HOME"
cd "$ROOT/backend"
exec "$MVN" spring-boot:run -Dspring-boot.run.profiles=local
