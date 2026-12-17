#!/usr/bin/env bash
set -Eeuo pipefail

# Publica o APK assinado como Release do GitHub, de onde o Obtainium puxa as
# atualizações no celular.
#
# O build é local de propósito: a chave de assinatura nunca sai desta máquina.
# Fazer no GitHub Actions exigiria guardar o keystore nos Secrets.
#
#   ./scripts/release.sh "o que mudou nesta versão"
#
# Antes: suba appVersionName em app/build.gradle.kts, faça o commit e o push.

cd "$(dirname "$0")/.."

# O Java do sistema é novo demais para o Gradle; o do toolchain é o testado.
export JAVA_HOME="${JAVA_HOME:-$HOME/android-toolchain/jdk21}"
export ANDROID_HOME="${ANDROID_HOME:-$HOME/android-toolchain/sdk}"
# apksigner é um script que chama `java`; sem isto ele sai em silêncio.
export PATH="$JAVA_HOME/bin:$PATH"

die() { echo "ERRO: $*" >&2; exit 1; }

[ -x "$JAVA_HOME/bin/java" ] || die "JDK não encontrado em $JAVA_HOME."
[ -f keystore.properties ] || die "keystore.properties não existe: o APK sairia sem assinatura."
[ $# -ge 1 ] || die "informe as notas da versão: ./scripts/release.sh \"o que mudou\""
NOTES="$1"

VERSION_NAME=$(grep -oP 'val appVersionName = "\K[^"]+' app/build.gradle.kts)
TAG="v$VERSION_NAME"
echo "==> Versão $VERSION_NAME, tag $TAG"

# A release aponta para um commit do GitHub: se o que for compilado aqui não
# estiver lá, o código publicado não é o do APK.
[ -z "$(git status --porcelain)" ] || die "há alterações sem commit."
git fetch --quiet origin
[ "$(git rev-parse HEAD)" = "$(git rev-parse '@{u}')" ] || die "HEAD não está igual ao remoto: faça o push."
if gh release view "$TAG" >/dev/null 2>&1; then
  die "a release $TAG já existe. Suba appVersionName em app/build.gradle.kts."
fi

echo "==> Testes e compilação"
# O AGP 9 só cria testes de unidade para a variante de debug.
./gradlew --quiet testDebugUnitTest assembleRelease

APK="app/build/outputs/apk/release/app-release.apk"
OUT_DIR=$(mktemp -d)
trap 'rm -rf "$OUT_DIR"' EXIT
NAMED="$OUT_DIR/carlog-$VERSION_NAME.apk"
cp "$APK" "$NAMED"

# Um APK sem assinatura instala uma vez e nunca mais atualiza: o Android exige
# a mesma chave em todas as versões.
APKSIGNER=$(find "$ANDROID_HOME/build-tools" -maxdepth 2 -name apksigner -type f | sort -V | tail -1)
FINGERPRINT=$("$APKSIGNER" verify --print-certs "$NAMED" | grep -i "SHA-256 digest" | head -1 | awk '{print $NF}')
[ -n "$FINGERPRINT" ] || die "o APK não está assinado."
echo "==> Assinado por $FINGERPRINT"

echo "==> Publicando release"
gh release create "$TAG" "$NAMED" \
  --target "$(git rev-parse HEAD)" \
  --title "CarLog $VERSION_NAME" \
  --notes "$NOTES

Instale pelo Obtainium ou baixe o APK direto. Assinatura SHA-256: \`$FINGERPRINT\`."

echo "==> Pronto: $(gh release view "$TAG" --json url --jq .url)"
