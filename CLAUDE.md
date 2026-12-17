# CarLog

App Android pessoal de manutenção de veículos. Kotlin + Compose, dados só no
celular (Room). Plano e modelo de dados: `docs/PLANO.md`. Textos do app e da
documentação em português.

## Comandos

```bash
export JAVA_HOME=~/android-toolchain/jdk21 ANDROID_HOME=~/android-toolchain/sdk
./gradlew assembleDebug testDebugUnitTest
./scripts/release.sh "notas"     # só quando o usuário pedir uma release
```

## Armadilhas

- **JDK**: o Java do sistema é o 27; o Gradle precisa do 21 do toolchain.
- **AGP 9 compila Kotlin sozinho**: não aplique `org.jetbrains.kotlin.android`
  (dá erro). A versão do Kotlin é fixada pelo plugin do Compose no catálogo.
- **Versão**: só `appVersionName` em `app/build.gradle.kts`; o versionCode é derivado.
- **Chave**: `carlog.keystore` e `keystore.properties` não vão para o Git, nem
  para log ou saída de comando. Perder a chave obriga a desinstalar, e isso
  apaga os dados do usuário.
- **Schema do Room**: com dados reais no celular, qualquer mudança de entidade
  precisa de migração e de teste de migração. Nunca `fallbackToDestructiveMigration`.
- **Repo público**: nada de placa, nome de pessoa ou dado que identifique alguém
  no código, nos testes ou nos commits. A única exceção para dado real é
  `data/InitialData.kt` (modelo, ano e km dos veículos da casa), gravado uma vez
  na primeira abertura.
- **Entidades = formato do backup**: renomear campo ou constante de enum quebra a
  restauração de backups antigos. Adicione campo com valor padrão.
- **AGP 9**: testes de unidade só existem na variante debug (`testDebugUnitTest`).
