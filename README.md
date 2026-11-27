# ONVIFLocalCam

<p align="center">
  <img src="docs/brand/icon-192.png" width="128" height="128" alt="Ícone do ONVIFLocalCam">
</p>

<p align="center">
  <strong>Visualizador de câmeras IP locais — ONVIF e RTSP — para Android</strong><br>
  smartphones, tablets, Android TV e TV Box
</p>

[![Licença: GPL-3.0-or-later](https://img.shields.io/badge/licen%C3%A7a-GPL--3.0--or--later-blue.svg)](LICENSE)
[![Android 8.0+](https://img.shields.io/badge/Android-8.0%2B%20(API%2026)-green.svg)](https://developer.android.com/about/versions/oreo)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.1-7F52FF.svg)](https://kotlinlang.org)
[![LibVLC](https://img.shields.io/badge/LibVLC-3.6.5-orange.svg)](https://www.videolan.org/vlc/libvlc.html)
[![Idiomas](https://img.shields.io/badge/idiomas-pt--BR%20%7C%20en%20%7C%20es-lightgrey.svg)](#idiomas)
[![Android build](https://github.com/psdurco/ONVIFLocalCam/actions/workflows/build.yml/badge.svg)](https://github.com/psdurco/ONVIFLocalCam/actions/workflows/build.yml)
[![Release](https://img.shields.io/github/v/release/psdurco/ONVIFLocalCam)](https://github.com/psdurco/ONVIFLocalCam/releases/latest)

O aplicativo funciona integralmente na rede local, **sem servidores externos,
nuvem, contas de fabricante, assinaturas ou telemetria**. Ele continua
funcionando quando a rede não tem acesso à Internet — cenário comum em
televisões conectadas a TV Box exibindo câmeras 24 horas por dia.

---

## Download

APK **assinado com a chave de produção** do projeto — versão 1.1.1, `versionCode`
3 — para Android 8.0+ (API 26):

- **arm64-v8a (recomendado, 52 MiB)** —
  [`release/v1.1.1/ONVIFLocalCam-1.1.1-arm64-v8a.apk`](release/v1.1.1/ONVIFLocalCam-1.1.1-arm64-v8a.apk)
- **universal, todas as ABIs (191 MiB, via Git LFS)** —
  [`release/v1.1.1/ONVIFLocalCam-1.1.1-universal.apk`](release/v1.1.1/ONVIFLocalCam-1.1.1-universal.apk)
- **demais ABIs** (armeabi-v7a, x86, x86_64), o bundle `.aab` e
  `SHA256SUMS` — [Release v1.1.1](https://github.com/psdurco/ONVIFLocalCam/releases/tag/v1.1.1)

Os binários ficam na pasta [`release/`](release/). O APK universal é versionado
por Git LFS: rode `git lfs install && git lfs pull` após clonar. Confira com
`sha256sum -c SHA256SUMS.txt`. Instalação e uso em [Instalação](#instalação).

---

## Capturas

| Menu (pt-BR) | Menu (es) | Configurações | Reprodução |
|:---:|:---:|:---:|:---:|
| ![Menu em português](docs/screenshots/home-pt-br.png) | ![Menu em espanhol](docs/screenshots/home-es.png) | ![Configurações](docs/screenshots/settings.png) | ![Reprodução](docs/screenshots/playback.png) |

---

## Índice

- [Download](#download)
- [Capturas](#capturas)
- [Funcionalidades](#funcionalidades)
- [Tipos de câmera suportados](#tipos-de-câmera-suportados)
  - [Câmeras EKASA (RTSP puro)](#câmeras-ekasa-rtsp-puro)
- [Idiomas](#idiomas)
- [Requisitos](#requisitos)
- [Compilação](#compilação)
- [Instalação](#instalação)
- [Como usar](#como-usar)
- [Configurações](#configurações)
- [Segurança e privacidade](#segurança-e-privacidade)
- [Estrutura do projeto](#estrutura-do-projeto)
- [Limitações conhecidas](#limitações-conhecidas)
- [Contribuindo](#contribuindo)
- [Licença](#licença)
- [English summary](#english-summary)

---

## Funcionalidades

### Descoberta e cadastro

- **Descoberta automática** de câmeras ONVIF por WS-Discovery (UDP multicast).
- **Varredura controlada da sub-rede** local como alternativa, com timeout por
  porta, limite de concorrência, cancelamento e indicador de progresso.
- Detecção de **câmeras somente RTSP** (sem ONVIF) durante a varredura, com
  pré-preenchimento da URL RTSP.
- **Cadastro manual** por IP/hostname, porta ONVIF, usuário, senha e URLs RTSP
  principal e secundária.
- Consulta de informações do dispositivo: fabricante, modelo, número de série,
  firmware e endereço dos serviços (`GetDeviceInformation`, `GetCapabilities`,
  `GetProfiles`, `GetStreamUri`).
- Autenticação ONVIF com **WS-Security UsernameToken (PasswordDigest)** e
  HTTP **Basic/Digest** como alternativa.

### Reprodução

- Engine **LibVLC**: RTSP, H.264, H.265/HEVC, MJPEG.
- Streams **principal** e **secundário**; transporte TCP ou UDP; decodificação
  por hardware; buffer de rede configurável.
- **Mosaicos** de 1, 2, 4, 6, 9 e 16 câmeras, seleção por posição, expansão
  para tela cheia e retorno ao mosaico.
- **Reconexão automática** com intervalos progressivos e watchdog que detecta
  stream congelado e reinicia apenas a exibição afetada.
- Registro de eventos (erro, travamento, reconexão) em banco local, visível no
  Diagnóstico, com expurgo automático.

### Uso contínuo e controle remoto

- Tela sempre ligada, modo imersivo e reprodução automática ao abrir.
- **Favoritos** e recuperação automática do último layout.
- Navegação completa por **controle remoto** (DPAD/OK/Voltar), com destaque de
  foco; compatível com o launcher da Android TV (`LEANBACK_LAUNCHER`).
- Modo **launcher** opcional (o app abre no lugar da tela inicial) e
  inicialização automática após o boot.

### Privacidade e segurança

- Sem telemetria, analytics, anúncios, Firebase ou backend remoto.
- Credenciais armazenadas com **AES-GCM** e chave do **Android Keystore**.
- Proteção opcional das configurações por **PIN**.
- Importação/exportação de configurações **sem credenciais por padrão**.
- Nenhum dado de rede real é distribuído no APK: a câmera de exemplo traz
  endereço e senha meramente ilustrativos.

---

## Tipos de câmera suportados

| Tipo | Descoberta | Como cadastrar |
|------|------------|----------------|
| ONVIF (perfis Media1/Media2) | WS-Discovery ou varredura | Automática ou manual, com "Consultar ONVIF" para obter as URLs |
| RTSP puro (sem ONVIF) | Varredura da sub-rede (probe RTSP) | Manual, informando a URL RTSP |
| **EKASA** (RTSP puro) | Varredura (quando responde a RTSP) | **Manual**, seguindo a string de conexão |

> Dica: em câmeras RTSP puras o botão **"Consultar ONVIF"** não funciona — elas
> não falam o protocolo ONVIF. Informe a URL RTSP diretamente.

### Câmeras EKASA (RTSP puro)

Para câmeras da linha **EKASA** o aplicativo usa **RTSP** — essas câmeras não
expõem serviço ONVIF, portanto não há descoberta de perfis nem consulta de
capacidades. O cadastro é **manual**, preenchendo a URL RTSP no formato:

```text
rtsp://usuario:senha@IP_DA_CAMERA:PORTA/CAMINHO_DO_STREAM
```

Modelo usado como exemplo dentro do aplicativo (câmera semeada na primeira
execução, com nome **EKASA**):

```text
rtsp://usuario:*****@10.10.10.10:8554/stream1
```

Substitua cada parte pelos dados reais da sua câmera:

| Parte | Significado | Observação |
|-------|-------------|------------|
| `usuario` | usuário do RTSP | definido no app do fabricante |
| `*****` | senha do RTSP | aparece mascarada no exemplo; use a senha real |
| `10.10.10.10` | IP da câmera | endereço reservado apenas para documentação |
| `8554` | porta RTSP | típica das câmeras dessa linha (algumas usam `554`) |
| `/stream1` | caminho do stream | em muitos modelos `/stream2` é o sub-stream |

Passo a passo:

1. Abra **Adicionar câmera**.
2. Em **Nome**, informe algo como `EKASA`.
3. Deixe **Endereço/Porta ONVIF** em branco (a câmera não tem ONVIF).
4. Em **URL RTSP principal**, cole a string acima com usuário, senha, IP, porta
   e caminho reais.
5. (Opcional) Preencha **URL RTSP secundária** para usar o sub-stream nos
   mosaicos.
6. Salve e abra a câmera. Se a autenticação falhar, confira usuário/senha e se
   a câmera aceita `Digest`/`Basic` no RTSP.

A câmera de exemplo **EKASA** já vem cadastrada na primeira execução apenas
como modelo: ela não conecta até que você edite a URL com os dados reais.

---

## Idiomas

O aplicativo segue o **idioma configurado no Android**, sem seleção manual
obrigatória:

- Português (Brasil) — `values-pt`
- Inglês — `values` (padrão)
- Espanhol — `values-es`

A tradução é feita por recursos de string (`res/values*/strings.xml`), e todos
os textos de interface — menus, diálogos, mensagens de erro, rótulos da
descoberta e registros de evento — estão nesses arquivos. Para adicionar um
idioma, crie `app/src/main/res/values-<código>/strings.xml` com as mesmas
chaves e inclua o código em `app/src/main/res/xml/locales_config.xml`.

Em **Android 13+** o idioma também pode ser escolhido por aplicativo, em
**Configurações do sistema → Apps → ONVIFLocalCam → Idioma** (o arquivo
`locales_config.xml` e o atributo `android:localeConfig` já habilitam essa
tela). Em versões anteriores vale o idioma global do sistema; se o idioma não
for suportado, o app usa o inglês.

---

## Requisitos

- Android 8.0 (API 26) ou superior.
- Câmera IP acessível pela mesma rede local do dispositivo.
- Para compilar: JDK 17, Android SDK (compileSdk 36, build-tools 36.0.0) e
  Gradle 8.11.1 (o projeto inclui o wrapper).

---

## Compilação

```bash
git clone https://github.com/psdurco/ONVIFLocalCam.git
cd ONVIFLocalCam

# Aponte o SDK (ou exporte ANDROID_HOME)
echo "sdk.dir=$HOME/Android/Sdk" > local.properties

./gradlew clean assembleDebug
```

APK gerado em `app/build/outputs/apk/debug/app-debug.apk`.

Testes, lint e APK de release:

```bash
./gradlew testDebugUnitTest lintDebug
./gradlew assembleRelease   # release sem assinatura
```

Ou use o script que executa tudo:

```bash
./build.sh
```

Instruções detalhadas em [docs/BUILD.md](docs/BUILD.md).

---

## Instalação

1. Copie o APK para o dispositivo (USB, cartão SD ou ADB).
2. Instale:

   ```bash
   adb install -r ONVIFLocalCam.apk
   ```

3. Autorize a instalação de fontes externas, se solicitado.

Em Android TV / TV Box, instale por ADB (`adb connect <IP-da-TV> &&
adb install -r ONVIFLocalCam.apk`) ou por um gerenciador de arquivos do
dispositivo. O app aparece no launcher de TV e é navegável por controle remoto.
Detalhes em [docs/INSTALL.md](docs/INSTALL.md).

> O APK universal é grande (~200 MB) porque inclui a LibVLC completa para as
> quatro ABIs (arm64-v8a, armeabi-v7a, x86, x86_64).

---

## Como usar

1. **Descobrir câmeras** — busca por WS-Discovery e, se necessário, varredura da
   sub-rede. Selecione um dispositivo encontrado para abrir o cadastro já
   preenchido.
2. **Adicionar câmera** — informe nome, endereço, porta ONVIF, usuário, senha e
   URL RTSP. Use "Consultar ONVIF" apenas em câmeras ONVIF.
3. **Visualizar câmeras** — escolha o layout (1 a 16 câmeras) e as câmeras de
   cada posição. Toque (ou OK no controle) para expandir em tela cheia; Voltar
   retorna ao mosaico.
4. **Favoritos** — salve o layout atual como favorito nas Configurações; ele é
   restaurado na próxima abertura.

Nos mosaicos o app prefere o stream **secundário** (menor carga de
decodificação); na tela cheia usa o **principal**.

---

## Configurações

| Opção | Descrição |
|-------|-----------|
| Salvar reprodução atual como favorita | Guarda o layout e as câmeras em uso |
| Limpar favorito | Remove o favorito salvo |
| Ativar/desativar modo launcher | Registra o app como tela inicial |
| Buffer de rede (ms) | Latência x estabilidade do RTSP |
| Transporte RTSP | TCP (recomendado) ou UDP |
| Decodificação por hardware | Acelera H.264/H.265 quando suportado |
| Áudio | Liga/desliga a reprodução de áudio |
| Definir/remover PIN | Protege alterações nas configurações |
| Exportar/importar configurações | Backup em arquivo, sem credenciais por padrão |
| Iniciar após o boot | Inicialização automática (`BootReceiver`) |

O menu **Diagnóstico** mostra o IP local e os eventos recentes de reprodução
(erro, travamento, reconexão).

---

## Segurança e privacidade

- Comunicação **exclusivamente** com as câmeras da rede local; nenhum pacote é
  enviado a servidores de terceiros.
- Senhas cifradas em repouso com AES-GCM e chave do Android Keystore.
- O APK publicado **não contém** endereços de rede, credenciais ou dados de
  instalação de desenvolvimento. A câmera de exemplo (`EKASA`) usa endereço
  reservado para documentação e senha mascarada.
- Exportação de configurações omitindo credenciais por padrão.
- Nenhuma biblioteca de analytics, anúncios ou rastreamento.

Política completa em [PRIVACY.md](PRIVACY.md).

---

## Estrutura do projeto

```text
ONVIFLocalCam/
├── app/
│   ├── build.gradle.kts
│   └── src/
│       ├── main/
│       │   ├── AndroidManifest.xml
│       │   ├── java/br/com/psdurco/onviflocalcam/
│       │   │   ├── MainActivity.kt   UI, navegação, reprodução LibVLC
│       │   │   ├── Onvif.kt          WS-Discovery, SOAP, varredura, probe RTSP
│       │   │   ├── Camera.kt         modelo e validações puras
│       │   │   ├── Store.kt          persistência AES-GCM, PIN, import/export
│       │   │   ├── Db.kt             eventos em SQLite com expurgo
│       │   │   ├── Xml.kt            parsing XML seguro (XXE off)
│       │   │   └── BootReceiver.kt   auto-start após boot
│       │   └── res/
│       │       ├── values/           inglês (padrão)
│       │       ├── values-pt/        português (Brasil)
│       │       ├── values-es/        espanhol
│       │       ├── xml/locales_config.xml
│       │       └── drawable/, layout/
│       └── test/java/...             testes unitários (JUnit)
├── docs/                             BUILD, INSTALL, ARCHITECTURE
├── dist/                             artefatos de build (APK, relatório)
├── build.sh                          build + testes + lint
├── CHANGELOG.md
├── LICENSE (GPL-3.0-or-later)
└── README.md
```

Decisões de arquitetura em [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md).

---

## Limitações conhecidas

- A LibVLC é empacotada em todas as ABIs, o que deixa o APK grande (~200 MB).
- Câmeras RTSP puras, como as da linha **EKASA**, exigem cadastro manual e não
  têm informações de dispositivo (fabricante/modelo) disponíveis.
- A troca de launcher e o auto-start dependem do fabricante do dispositivo.
- O número de streams simultâneos decodificáveis depende do hardware.
- Android 16 pode solicitar confirmação de acesso à rede local.
- A descoberta WS-Discovery depende de a rede permitir multicast; quando
  bloqueada, a varredura da sub-rede é usada como alternativa.

---

## Contribuindo

1. Abra uma issue descrevendo o problema ou a proposta.
2. Faça um fork, crie um branch (`feat/minha-melhoria`) e envie um pull request.
3. Antes de enviar, rode:

   ```bash
   ./gradlew testDebugUnitTest lintDebug
   ```

Boas práticas do projeto: Kotlin sem AndroidX além do necessário, textos de
interface sempre em recursos de string (nunca literais no código), sem novas
dependências sem justificativa e sem qualquer telemetria.

---

## Licença

Distribuído sob **GPL-3.0-or-later** — veja [LICENSE](LICENSE).
Atribuições de terceiros em [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)
(LibVLC 3.6.5, kotlinx-coroutines, AndroidX).

---

## English summary

ONVIFLocalCam is a native Android viewer for local IP cameras supporting
**ONVIF** and **RTSP**, designed for phones, tablets, Android TV and TV boxes.
It runs entirely on the local network — no cloud, accounts, telemetry or ads.

- ONVIF discovery via WS-Discovery and a controlled subnet scan; manual setup
  by URL as well.
- Playback through LibVLC: H.264/H.265/MJPEG, main and sub streams, TCP/UDP,
  hardware decoding, 1–16 camera grids, automatic reconnection.
- **EKASA cameras are RTSP-only** (no ONVIF): add them manually using
  `rtsp://usuario:senha@IP:PORTA/CAMINHO` (example shipped in the app:
  `rtsp://usuario:*****@10.10.10.10:8554/stream1`).
- UI translated into **Portuguese, English and Spanish**, following the Android
  system language (Android 13+ also allows per-app language selection).
- Credentials encrypted with AES-GCM/Android Keystore; no real network data is
  bundled in the APK.

Build with JDK 17 and the Android SDK: `./gradlew assembleDebug`. Licensed under
GPL-3.0-or-later.
