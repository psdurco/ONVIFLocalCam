# ONVIFLocalCam — Contexto do projeto

Este arquivo é lido automaticamente por agentes (Hermes, Claude Code etc.) ao
trabalhar neste diretório. Trabalhe EXCLUSIVAMENTE neste projeto quando estiver
nesta pasta. Leia `LOCAL_SECRETS.md` para credenciais e ambiente local — NUNCA
envie esse conteúdo para a nuvem nem o inclua em commits.

## O que é
Visualizador de câmeras IP locais (ONVIF e RTSP) para Android nativo (Kotlin),
destinado a smartphones, tablets, Android TV e TV Box. Funciona integralmente
na rede local, sem nuvem, telemetria, analytics ou backend remoto.

## Identificação
- Package: br.com.psdurco.onviflocalcam
- minSdk 26 (Android 8.0) / targetSdk 36 / compileSdk 36
- APK universal: arm64-v8a, armeabi-v7a, x86, x86_64
- LibVLC 3.6.5 · kotlinx-coroutines 1.10.2 · AGP 8.9.2 · Kotlin 2.1.20 · Gradle 8.11.1

## Publicação (GitHub)
- Repositório público: https://github.com/psdurco/ONVIFLocalCam (branch `main`).
- Este diretório É o repositório git: `git add -A && git commit && git push origin main`.
- CI em `.github/workflows/build.yml` roda `assembleDebug assembleRelease
  testDebugUnitTest lintDebug` a cada push (usa o SDK Android pré-instalado do
  runner; não reintroduza `android-actions/setup-android`, que falha ao instalar o
  pacote `tools` removido).
- Releases publicam o APK assinado em debug + `SHA256SUMS.txt`:
  `gh release create vX.Y.Z dist/ONVIFLocalCam.apk#ONVIFLocalCam-X.Y.Z.apk`.
- Docs técnicos (CHANGELOG, ARCHITECTURE, BUILD, INSTALL, THIRD_PARTY_NOTICES)
  são publicados em inglês; o README é em português com resumo em inglês.
- Nunca publique `dist/`, `LOCAL_SECRETS.md`, `local.properties` ou keystores
  (todos no `.gitignore`).

## Ambiente de build (local)
Ver `LOCAL_SECRETS.md` para os caminhos exatos de JDK/SDK.
- JDK 17 (Temurin) e Android SDK estão em ~/Android/ (ver LOCAL_SECRETS.md).
- O sistema tem apenas JRE (sem javac); use o JDK local via JAVA_HOME.

## Comandos de build/validação
```
export JAVA_HOME=<jdK17> ; export ANDROID_HOME=<sdk> ; export PATH="$JAVA_HOME/bin:$PATH"
./gradlew clean assembleDebug assembleRelease testDebugUnitTest lintDebug
```
- APK debug assinado: dist/ONVIFLocalCam.apk
- Testes: 17 unitários (Validation, Xml/XXE, DigestAuth).
- Pendrive de entrega: /media/psdurco/TWIST 16GB (copiar APK + SHA-256 + ejetar).

## Arquivos principais (app/src/main/java/br/com/psdurco/onviflocalcam/)
- MainActivity.kt — UI, navegação (back stack), reprodução LibVLC (Session),
  watchdog de travamento por câmera, zoom CH+/CH-, controles em ícones com
  auto-ocultação, settings com Switch, câmera de exemplo (`DEFAULT_CAMERA` =
  "EKASA", `rtsp://usuario:*****@10.10.10.10:8554/stream1` — apenas modelo;
  nenhum IP ou senha real fica no código).
- Textos de interface SOMENTE em recursos de string: `values/` (inglês, padrão),
  `values-pt/` e `values-es/`. Paridade de chaves é obrigatória; texto novo deve
  entrar nos três arquivos e em `res/xml/locales_config.xml` quando o idioma for
  novo.
- Rótulos de descoberta são montados na UI (`labelOf()` em MainActivity) a partir
  de `Onvif.FoundDevice.kind` — não colocar texto em Onvif.kt.
- Onvif.kt — WS-Discovery, SOAP (WS-Security + HTTP Digest), GetCapabilities/
  GetProfiles/GetStreamUri (Media1 + fallback Media2), varredura de sub-rede,
  probe RTSP (detecta câmeras Tuya na porta 8554 e pré-preenche /stream1).
- Store.kt — persistência criptografada AES-GCM (Keystore), PIN, import/export.
- Camera.kt — modelo de dados + validação (IP/URL/porta/hostname).
- Xml.kt — parsing XML seguro (proteção XXE/DTD).
- Db.kt — SQLite de eventos (erro/travamento/reconexão) com expurgo automático.
- BootReceiver.kt — auto-start após boot (opcional).

## Decisões arquiteturais (resumo; detalhes em docs/ARCHITECTURE.md)
- LibVLC como engine; APK universal.
- WS-Security (PasswordDigest) + HTTP Basic/Digest como fallback.
- WS-Discovery primeiro; varredura de sub-rede como fallback (concorrência 64).
- Stream secundário em mosaicos, principal em tela cheia.
- Reconexão com backoff progressivo; watchdog detecta travamento por quadros.
- Credenciais: AES-GCM via Android Keystore; exportação sem credenciais por padrão.
- Android TV: LEANBACK_LAUNCHER, sem exigência de touchscreen, navegação DPAD.

## Pitfalls / lições (não repetir)
- JAVA_HOME DEVE apontar para o JDK 17 local; sem isso o build falha
  ("Toolchain does not provide JAVA_COMPILER").
- `local.properties` fica na RAIZ (sdk.dir); `gradle.properties` na RAIZ com
  android.useAndroidX=true.
- Após criar a `Session`, chamar `start()` (bug já corrigido — ficava "aguardando…").
- Forçar `:rtsp-tcp` no nível do media para reproduzir através de NAT.
- Câmeras Tuya são RTSP puro (sem ONVIF): "Consultar ONVIF" não funciona nelas.
- O emulador usa NAT (10.0.2.x) e não alcança a LAN; ver ponte em LOCAL_SECRETS.md.
- O uiautomator mascara senhas em URLs como "***" (não é valor literal).

## Documentação
- dist/BUILD_REPORT.md (relatório + SHA-256)
- docs/BUILD.md, docs/INSTALL.md, docs/ARCHITECTURE.md
- THIRD_PARTY_NOTICES.md, CHANGELOG.md, LICENSE (GPL-3.0-or-later)
- LOCAL_SECRETS.md (sensível, gitignored — NÃO commitar/enviar)

## Importante
O código está limpo para publicação: nenhum IP, porta ou senha da rede local do
desenvolvedor permanece no fonte nem no APK. Dados reais de ambiente ficam
somente em LOCAL_SECRETS.md (gitignored). Antes de publicar, confira
`git status` e o resultado de `git grep -n "192\.168\|MiniCam"`.
Idioma padrão (fallback) é inglês em `values/`; o português vive em `values-pt/`.
