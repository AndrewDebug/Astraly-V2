<p align="center">
  <img src="docs/astraly-banner.svg" alt="Astraly: Your music, your universe" width="920">
</p>

<h1 align="center">Astraly</h1>

<p align="center">
  <strong>Um player de música para Android, com áudio em primeiro lugar e um universo roxinho em volta.</strong>
</p>

<p align="center">
  <img alt="Android 8.0 ou superior" src="https://img.shields.io/badge/Android-8.0%2B-302546?style=flat-square&amp;logo=android&amp;logoColor=C5A3FF">
  <img alt="Kotlin e Jetpack Compose" src="https://img.shields.io/badge/Kotlin-Jetpack%20Compose-47326A?style=flat-square&amp;logo=kotlin&amp;logoColor=E7D6FF">
  <img alt="Reprodução com Media3" src="https://img.shields.io/badge/Player-Media3-5A3B7F?style=flat-square">
  <img alt="Criado com vibe coding" src="https://img.shields.io/badge/feito%20com-vibe%20coding-6F46A0?style=flat-square">
</p>

<p align="center">
  <a href="#instalação">Testar o app</a> ·
  <a href="#o-que-dá-pra-fazer">Recursos</a> ·
  <a href="#genesis-e-nebula">Genesis e Nebula</a> ·
  <a href="#feito-com-vibe-coding">A história</a>
</p>

---

## O que dá pra fazer

| | |
| --- | --- |
| **Descobrir** | Explorar faixas em alta e recomendações, ou pesquisar músicas, álbuns e artistas. |
| **Ouvir** | Usar o miniplayer ou o player completo, pular trechos, trocar de faixa, embaralhar e repetir. A sessão Media3 mantém a reprodução em segundo plano e oferece controles na notificação. |
| **Organizar** | Montar a fila e guardar favoritos, playlists e histórico na biblioteca do app. |
| **Levar offline** | Salvar faixas disponíveis para download quando você tiver autorização, acompanhar o progresso e ouvir o que já foi baixado. |
| **Ajustar** | Escolher a qualidade do áudio, ativar recomendações ao fim da fila, configurar o temporizador de sono e limpar o cache de capas. |

A opção **Máxima** prioriza Opus de **até 160 kbps** quando disponível. Não é uma taxa fixa: depende da faixa e do stream oferecido.

## Genesis e Nebula

### ✦ Genesis · o motor

A primeira etapa priorizou o que interessa num player: encontrar a faixa, tocar e manter a fila funcionando. A `main` traz a base de áudio, a biblioteca e a reprodução offline. O [checkpoint Genesis](https://github.com/AndrewDebug/Astraly-V2/tree/v0.0.1-genesis-final) guarda uma versão de referência antes da evolução visual.

### ✧ Nebula · a personalidade

Na [branch `nebula`](https://github.com/AndrewDebug/Astraly-V2/tree/nebula), a mesma ideia ganha uma interface mais imersiva: cores puxadas da capa, barra de progresso ondulada, gestos no player, Liquid Glass em dispositivos compatíveis e páginas de artistas com álbuns e faixas. Em **Ajustes → Aparência**, dá pra trocar a paleta, escolher AMOLED, regular a transparência e reduzir ou desligar as animações. A Nebula ainda está em desenvolvimento.

## Instalação

| Quero testar… | Onde baixar |
| --- | --- |
| **Genesis**, a base de referência | [Build do checkpoint Genesis](https://github.com/AndrewDebug/Astraly-V2/actions/runs/49169307712) |
| **Nebula**, a interface em desenvolvimento | [Build Nebula com ajustes de aparência](https://github.com/AndrewDebug/Astraly-V2/actions/runs/49181628260) |

1. Entre no GitHub, abra o build escolhido e baixe **Astraly-Debug-APK** em **Artifacts**.
2. Extraia o ZIP e instale o **`app-debug.apk`** num Android **8.0 ou superior**.

> São APKs de depuração, não releases de loja. Os artefatos podem expirar. Se o link não estiver disponível, procure uma execução bem-sucedida da branch desejada em [GitHub Actions](https://github.com/AndrewDebug/Astraly-V2/actions/workflows/android.yml).

<details>
<summary><strong>Como compilar</strong></summary>

O [workflow Android](.github/workflows/android.yml) usa **JDK 17**, **Gradle 8.10.2** e **Android SDK 35**. Em uma máquina com essas ferramentas e o SDK configurado, rode na raiz do projeto:

```sh
gradle assembleDebug
```

Saída: `app/build/outputs/apk/debug/app-debug.apk`. A interface é feita em **Kotlin, Jetpack Compose e Material 3**; a reprodução usa **Media3/ExoPlayer**, os downloads usam **WorkManager** e as preferências ficam no **DataStore**.

</details>

## Feito com vibe coding

O nome **Astraly** nasceu de **Astra**. A ideia foi recomeçar com uma base simples: primeiro fazer a música tocar, depois dar identidade ao app. O projeto foi tomando forma com **prompts, agentes de código e testes no Android**: construir, ouvir, ajustar e testar de novo. O **Genesis** guardou a base; a **Nebula** é a fase de mexer na interface sem perder o que já funcionava.

## Créditos e serviços

O catálogo usa [NewPipe Extractor](https://github.com/TeamNewPipe/NewPipeExtractor), do Team NewPipe e de seus colaboradores. O Astraly é um projeto independente, sem afiliação com YouTube ou Google. A busca e o streaming dependem do serviço externo e podem mudar. Use conteúdo que você tenha autorização para ouvir ou baixar.

<p align="center"><strong>✦ Your music, your universe. ✦</strong></p>
