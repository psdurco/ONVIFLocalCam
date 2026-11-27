# ONVIFLocalCam 1.1.1 — APK de produção

Pasta com os binários da versão final, assinados com a **chave de produção** do
projeto. É o artefato pronto para distribuição e para envio ao Google Play.

- `versionCode` **3** · `versionName` **1.1.1** · `applicationId`
  `br.com.psdurco.onviflocalcam`
- Assinatura: APK Signature Scheme v2, RSA 4096
- Certificado SHA-256:
  `0CA2FC92C7F2F0E708F4B1502C3F79337CC3450B88A2518CCFEBE0A94D13D26A`
- Requisitos: Android 8.0+ (API 26)

## Arquivos

| Arquivo | ABI | Tamanho | Onde está |
|---------|-----|--------:|-----------|
| `ONVIFLocalCam-1.1.1-arm64-v8a.apk` | arm64-v8a | 52 MiB | neste repositório |
| `ONVIFLocalCam-1.1.1-universal.apk` | todas as 4 ABIs | 191 MiB | neste repositório, via **Git LFS** |
| `ONVIFLocalCam-1.1.1-armeabi-v7a.apk` | armeabi-v7a | 40 MiB | [Release v1.1.1](../../../releases/tag/v1.1.1) |
| `ONVIFLocalCam-1.1.1-x86.apk` | x86 | 48 MiB | [Release v1.1.1](../../../releases/tag/v1.1.1) |
| `ONVIFLocalCam-1.1.1-x86_64.apk` | x86_64 | 57 MiB | [Release v1.1.1](../../../releases/tag/v1.1.1) |
| `ONVIFLocalCam-1.1.1.aab` | bundle universal | 85 MiB | [Release v1.1.1](../../../releases/tag/v1.1.1) |

O APK universal é distribuído por Git LFS porque o GitHub recusa arquivos acima
de 100 MiB no histórico do git. Ao clonar sem `git lfs`, o arquivo aparece como
ponteiro de texto; rode `git lfs pull` (ou baixe pela página do Release) para
obter o binário.

## Instalação

```bash
# escolha a ABI do aparelho (arm64-v8a cobre praticamente todos os celulares atuais)
adb install -r ONVIFLocalCam-1.1.1-arm64-v8a.apk
```

Ou copie o APK para o aparelho e abra-o (é preciso permitir "instalar apps
desconhecidos" para o gerenciador de arquivos).

> A 1.1.1 mudou a chave de assinatura em relação à 1.1.0 (que era assinada com a
> chave de debug). Se a 1.1.0 estiver instalada, desinstale antes:
> `adb uninstall br.com.psdurco.onviflocalcam`.

## Verificação de integridade

```bash
sha256sum -c SHA256SUMS.txt
```

Conteúdo de `SHA256SUMS.txt` desta pasta (os demais APKs têm checksum no arquivo
`SHA256SUMS-1.1.1.txt` do [Release v1.1.1](../../../releases/tag/v1.1.1)):

```text
69472b1b7990ce11febd9ea2888a3d674cbb118a5c40a4e0953df88f1b7cc30c  ONVIFLocalCam-1.1.1-arm64-v8a.apk
7a77a93a9ed5a467337de50c7964f15a48fa61760077d4a9c4fa01ce7d2aeb7e  ONVIFLocalCam-1.1.1-universal.apk
```

Para conferir a assinatura do APK:

```bash
apksigner verify --print-certs ONVIFLocalCam-1.1.1-arm64-v8a.apk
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
