#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
ARTIFACTS_DIR="${ROOT_DIR}/docker/artifacts"

# Detect target Linux arch (default matches host arch: arm64 on Apple Silicon, amd64 on Intel)
HOST_ARCH="$(uname -m)"
if [ "${HOST_ARCH}" = "arm64" ] || [ "${HOST_ARCH}" = "aarch64" ]; then
  TARGET_GOARCH="${TARGETARCH:-arm64}"
else
  TARGET_GOARCH="${TARGETARCH:-amd64}"
fi

echo "==> Cleaning previous artifacts in ${ARTIFACTS_DIR}"
rm -rf "${ARTIFACTS_DIR}"
mkdir -p "${ARTIFACTS_DIR}/spring-boot-product" \
         "${ARTIFACTS_DIR}/asp-user" \
         "${ARTIFACTS_DIR}/asp-wallet" \

echo "==> [1/4] Building spring-boot-product (bootJar)"
(
  cd "${ROOT_DIR}/spring-boot-product"
  if command -v /usr/libexec/java_home >/dev/null 2>&1; then
    if JAVA_19_HOME="$(/usr/libexec/java_home -v 19 2>/dev/null)"; then
      export JAVA_HOME="${JAVA_19_HOME}"
    elif JAVA_21_HOME="$(/usr/libexec/java_home -v 21 2>/dev/null)"; then
      export JAVA_HOME="${JAVA_21_HOME}"
    elif JAVA_17_HOME="$(/usr/libexec/java_home -v 17 2>/dev/null)"; then
      export JAVA_HOME="${JAVA_17_HOME}"
    fi
  fi
  echo "    Using JAVA_HOME=${JAVA_HOME:-default}"
  chmod +x ./gradlew
  rm -rf build/libs
  ./gradlew bootJar -x test --no-daemon
  JAR_FILE="$(find build/libs -maxdepth 1 -name '*.jar' ! -name '*-plain.jar' | head -n 1)"
  cp "${JAR_FILE}" "${ARTIFACTS_DIR}/spring-boot-product/app.jar"
)

echo "==> [2/4] Publishing asp-user (.NET IL)"
dotnet publish "${ROOT_DIR}/asp-user/asp-user.csproj" \
  -c Release \
  -o "${ARTIFACTS_DIR}/asp-user" \
  /p:UseAppHost=false

echo "==> [3/4] Publishing asp-wallet (.NET IL, skipping Avro regen)"
dotnet publish "${ROOT_DIR}/asp-wallet/asp-wallet.csproj" \
  -c Release \
  -o "${ARTIFACTS_DIR}/asp-wallet" \
  /p:UseAppHost=false \
  -p:SkipAvroCodegen=true

echo "==> Done! Local artifacts ready in ${ARTIFACTS_DIR}"
