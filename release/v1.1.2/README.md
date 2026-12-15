# ONVIFLocalCam 1.1.2 — APK de produção

Pasta com os binários da versão final, assinados com a **chave de produção** do
projeto. É o artefato pronto para distribuição e para envio ao Google Play.

- `versionCode` **4** · `versionName` **1.1.2** · `applicationId`
  `br.com.psdurco.onviflocalcam`
- Assinatura: APK Signature Scheme v2, RSA 4096
- Certificado SHA-256:
  `0CA2FC92C7F2F0E708F4B1502C3F79337CC3450B88A2518CCFEBE0A94D13D26A`
- Requisitos: Android 8.0+ (API 26)

## Arquivos

| Arquivo | ABI | Tamanho | Onde está |
|---------|-----|--------:|-----------|
| `ONVIFLocalCam-1.1.2-arm64-v8a.apk` | arm64-v8a | 44 MiB | neste repositório |
| `ONVIFLocalCam-1.1.2-universal.apk` | todas as 4 ABIs | 176 MiB | neste repositório, via **Git LFS** |
| `ONVIFLocalCam-1.1.2-armeabi-v7a.apk` | armeabi-v7a | 40 MiB | [Release v1.1.2](../../../releases/tag/v1.1.2) |
| `ONVIFLocalCam-1.1.2-x86.apk` | x86 | 48 MiB | [Release v1.1.2](../../../releases/tag/v1.1.2) |
| `ONVIFLocalCam-1.1.2-x86_64.apk` | x86_64 | 50 MiB | [Release v1.1.2](../../../releases/tag/v1.1.2) |
| `ONVIFLocalCam-1.1.2.aab` | bundle universal | 82 MiB | [Release v1.1.2](../../../releases/tag/v1.1.2) |

O APK universal é distribuído por Git LFS porque o GitHub recusa arquivos acima
de 100 MiB no histórico do git. Ao clonar sem `git lfs`, o arquivo aparece como
ponteiro de texto; rode `git lfs pull` (ou baixe pela página do Release) para
obter o binário.

## Novidades da 1.1.2

- **Barra de botões com auto-ocultação** no mosaico/grade e na tela cheia:
  desaparece após alguns segundos e reaparece com qualquer tecla do controle
  remoto; o foco sobe e desce entre o vídeo e os botões pelo D-Pad.
- **Menor latência** em transmissões ao vivo: cache de rede padrão reduzido de
  1000 ms para 300 ms e clock-jitter do VLC em 0.
- A câmera de exemplo (`EKASA`) continua sendo apenas um modelo com dados
  ilustrativos — nenhum IP, usuário ou senha reais são distribuídos no APK.

## Instalação

```bash
# escolha a ABI do aparelho (arm64-v8a cobre praticamente todos os celulares atuais)
adb install -r ONVIFLocalCam-1.1.2-arm64-v8a.apk
```

Ou copie o APK para o aparelho e abra-o (é preciso permitir "instalar apps
desconhecidos" para o gerenciador de arquivos).

> A 1.1.1 mudou a chave de assinatura em relação à 1.1.0 (que era assinada com a
> chave de debug). A 1.1.2 mantém a mesma chave da 1.1.1 e instala por cima
> normalmente; se a 1.1.0 estiver instalada, desinstale antes:
> `adb uninstall br.com.psdurco.onviflocalcam`.

## Verificação de integridade

```bash
sha256sum -c SHA256SUMS.txt
```

Conteúdo de `SHA256SUMS.txt` desta pasta (os demais APKs têm checksum no arquivo
`SHA256SUMS-1.1.2.txt` do [Release v1.1.2](../../../releases/tag/v1.1.2)):

```text
fe3f33d008d6c950b4f229395ef243ba8113c6d2136328a2aca08b3f0e44937e  ONVIFLocalCam-1.1.2-arm64-v8a.apk
ffc954fda0198fcaa8079c2349bfa83fcce418b9e5f1007c7a1d5f3cd158c086  ONVIFLocalCam-1.1.2-universal.apk
```

Para conferir a assinatura do APK:

```bash
apksigner verify --print-certs ONVIFLocalCam-1.1.2-arm64-v8a.apk
```

## Como gerar novamente

```bash
export JAVA_HOME=<JDK 17>
export ANDROID_HOME=<Android SDK>
./gradlew assembleRelease bundleRelease
```

Com `keystore.properties` presente (não versionado), os artefatos saem assinados;
o build gera um APK por ABI e o universal. Detalhes em
[`docs/BUILD.md`](../../docs/BUILD.md).

## Autor

Paulo S. Durco (PSDurco)

- GitHub: <https://github.com/psdurco>
- LinkedIn: <https://www.linkedin.com/in/psdurco/>
- E-mail: <psdurco@gmail.com>

Licença: GPL-3.0-or-later — ver [`LICENSE`](../../LICENSE).
