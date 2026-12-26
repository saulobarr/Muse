# Saulo Songs Visualizer (Android nativo)

Aplicativo Android nativo (Kotlin + Canvas + MediaCodec) com os efeitos do visualizer da nuvem — sem travar como a web e sem depender do Avee Player.

## Efeitos
- Fundo de caveiras escuro com tingimento vermelho e liquify no grave
- Logo SS centralizado com respiro (sem recorte), pulsando no beat
- 72 barras circulares reagindo ao FFT real, espelhadas, pontas vermelhas nos picos
- **Shake de tela no beat** (blum blum: direção aleatória, força e momento da batida) + punch zoom
- RGB split no kick, anéis de onda, partículas, mirror nas bordas, grão, vinheta
- Exposição equilibrada: nada de branco estourado

## Como usar
1. Instala o APK (ver abaixo).
2. Abre o app, toca **🎵 Áudio** e escolhe a faixa. **Usa `.m4a`/`.aac`** para o MP4 sair com som (a faixa AAC é copiada sem perda). Com `.mp3` o vídeo exporta sem áudio nesta versão.
3. Ajusta o título, toca **Play** para ver a prévia ao vivo.
4. **Exportar 1080×1920** (Shorts) ou **1920×1080** (vídeo normal). O MP4 fica em `Filmes/SauloSongs` na galeria.

A exportação é offline (não é gravação de tela): cada frame é renderizado e codificado em H.264 a 30 fps. Uma faixa de 3 minutos demora alguns minutos — não feches o app.

## Como obter o APK (GitHub Actions)
Este repositório já traz `.github/workflows/build-apk.yml`. Ao fazer push para o GitHub:
1. Abre o separador **Actions** do repositório e espera o workflow **Build APK** terminar.
2. No fim da página da execução, descarrega o artefacto **saulo-songs-visualizer-apk**.
3. Passa o `app-debug.apk` para o telemóvel e instala (permite "instalar apps desconhecidas" se o Android pedir).

## Compilar localmente (opcional)
Precisa de JDK 17 + Android SDK 34:
```bash
gradle assembleDebug
# APK em app/build/outputs/apk/debug/app-debug.apk
```

## Estrutura
- `SceneRenderer.kt` — a cena (prévia e exportação desenham o mesmo frame)
- `Fft.kt` — FFT + barras logarítmicas
- `Exporter.kt` — decode PCM, render por frame, MediaCodec H.264 + mux AAC
- `MainActivity.kt` — UI, prévia com `android.media.audiofx.Visualizer`

## Estado
Versão 1.0. Código completo, mas ainda não testado num telemóvel real — se algo falhar na instalação/exportação, manda o erro que corrijo.

## Compilar o APK no GitHub (1 passo manual)
A integração não tem permissão para criar ficheiros em `.github/workflows/`.
1. No repositório: **Actions** → **New workflow** → **set up a workflow yourself**
2. Apaga o conteúdo, cola o conteúdo do ficheiro `workflow-build-apk.yml` deste repo
3. **Commit changes** → a compilação arranca sozinha
4. **Actions** → corrida **Build APK** → descarrega o artefacto `saulo-songs-visualizer-apk` → instala `app-debug.apk`
