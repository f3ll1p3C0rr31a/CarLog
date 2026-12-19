# CarLog

App Android pessoal para controlar a manutenção de carros e motos: trocas de
óleo, pneus, revisões, peças trocadas, abastecimentos e gastos.

- Os dados ficam no celular, sem conta e sem serviço de terceiros. A cópia de
  segurança vai para o **seu** Nextcloud (WebDAV, de preferência pela rede de
  casa ou pelo Tailscale): um backup `.zip` por dia, e cada documento como
  arquivo comum, para abrir mesmo sem o celular. Também dá para gravar o
  backup diário numa pasta do celular.
- Nada vai para o backup do Android no Google.
- Manutenções com peças, notas e recibos anexados (foto ou PDF); documentos do
  veículo; km rodados desde a compra; lembretes por km ou data, com
  notificação; abastecimentos e consumo; relatórios de gastos e exportação
  para planilha.
- Kotlin + Jetpack Compose (Material 3).
- Plano e modelo de dados: [`docs/PLANO.md`](docs/PLANO.md).

## Instalar e atualizar pelo Obtainium

1. No Obtainium: **Adicionar app** → cole `https://github.com/f3ll1p3C0rr31a/CarLog`.
2. Instale. As próximas versões aparecem como atualização no próprio Obtainium.

Cada versão é uma [Release](https://github.com/f3ll1p3C0rr31a/CarLog/releases)
com o APK assinado e a impressão digital da chave nas notas.

## Compilar

Requer o JDK 21 e o Android SDK. O Java do sistema (27) é novo demais para o
Gradle, então aponte para o toolchain:

```bash
export JAVA_HOME=~/android-toolchain/jdk21 ANDROID_HOME=~/android-toolchain/sdk
./gradlew assembleDebug          # APK de teste (instala como "CarLog" com id .debug)
./gradlew testDebugUnitTest      # testes
./gradlew connectedDebugAndroidTest   # teste de migração do banco (emulador ou celular ligado)
```

A build de debug tem outro `applicationId` (`com.fellipecorreia.carlog.debug`),
então instala **ao lado** do app de verdade e nunca toca nos dados reais.

## Publicar uma versão

1. Suba `appVersionName` em [`app/build.gradle.kts`](app/build.gradle.kts).
   O `versionCode` é derivado dela (`1.2.3` → `10203`).
2. Commit e push.
3. `./scripts/release.sh "o que mudou"`

O script recusa publicar com alteração sem commit, com commit sem push, com
versão repetida ou com APK sem assinatura.

## A chave de assinatura

`carlog.keystore` e `keystore.properties` ficam na raiz do projeto e **não são
versionados**. O Android só aceita atualizar um app assinado pela mesma chave:
**sem ela, a única saída é desinstalar, e desinstalar apaga todos os dados do
app.** Mantenha uma cópia dos dois arquivos fora desta máquina.

Impressão digital (SHA-256) do certificado:

```
1E:46:57:BE:B7:85:6F:10:BC:59:91:47:0B:A3:8E:07:43:57:F9:C0:D6:B8:27:08:4D:55:BD:20:FD:A1:DF:8C
```
