<p align="center">
  <img src="docs/assets/eclipse-icon.png" alt="Eclipse" width="128" height="128" />
</p>

<h1 align="center">Eclipse</h1>

<p align="center">
  <strong>Cliente Android e Android TV estilo console para streaming de jogos do PC via Apollo ou Sunshine</strong>
</p>

<p align="center">
  <a href="https://github.com/shad0w77-code/eclipse/releases/latest">
    <img src="https://img.shields.io/github/v/release/shad0w77-code/eclipse?color=22D3EE&label=release&style=flat-square" alt="Release" />
  </a>
  <a href="https://github.com/shad0w77-code/eclipse/releases">
    <img src="https://img.shields.io/github/downloads/shad0w77-code/eclipse/total?color=0891B2&label=downloads&style=flat-square" alt="Downloads" />
  </a>
  <img src="https://img.shields.io/badge/plataforma-Android%205.0%2B%20%7C%20Android%20TV%20%7C%20Fire%20TV-0F172A?style=flat-square" alt="Plataforma" />
  <a href="LICENSE.txt">
    <img src="https://img.shields.io/badge/licen%C3%A7a-GPL--3.0-97C459?style=flat-square" alt="Licença GPL-3.0" />
  </a>
</p>

---

## Sobre o Eclipse

O **Eclipse** é um fork customizado do [Artemis](https://github.com/ClassicOldSong/moonlight-android) (Moonlight Android), pensado para transformar o streaming de jogos do seu PC Windows em uma experiência **plug-and-play**, direta e com cara de console tanto no celular quanto na TV.

Em vez de menus longos cheios de opções técnicas, o Eclipse entrega uma tela inicial em tela cheia, perfis simples de qualidade, um teste real de rede com velocímetro, overlay de desempenho próprio em 3 níveis e tradução completa das telas principais para **Português (pt-BR)**.

- **Versão atual:** `1.0` (`versionCode 58`, tag `v1.0`) — veja todas as mudanças em [CHANGELOG.md](CHANGELOG.md)
- **Identificador do pacote (`applicationId`):** `com.limelight.eclipse` (release) / `com.limelight.eclipse.debug` (debug) — pode ser instalado junto com o Artemis e o Moonlight oficiais sem conflito
- **Visual e idiomas:** tema escuro com destaque em ciano, empacotado com suporte a **Português (pt-BR)** e **Inglês**

## Capturas de tela

### Tela inicial estilo console

<p align="center">
  <img src="docs/screenshots/01-home.jpg" alt="Tela inicial do Eclipse" width="760" />
</p>

### Teste real de streaming e configurações

| Teste real de streaming (velocímetro) | Configurações simplificadas |
| :---: | :---: |
| <img src="docs/screenshots/02-streaming-test.jpg" alt="Teste real de streaming" /> | <img src="docs/screenshots/03-settings.jpg" alt="Configurações do Eclipse" /> |

<details>
<summary>Ver mais opções de configuração (controle, áudio e integração)</summary>

<p align="center">
  <img src="docs/screenshots/04-settings-more.jpg" alt="Mais opções de configuração" width="680" />
</p>

</details>

### Overlay de desempenho em 3 níveis

| Mínimo | Compacto | Detalhado (gráfico 30 s) |
| :---: | :---: | :---: |
| <img src="docs/screenshots/05-overlay-minimal.jpg" alt="Overlay mínimo" /> | <img src="docs/screenshots/06-overlay-compact.jpg" alt="Overlay compacto" /> | <img src="docs/screenshots/07-overlay-detailed.jpg" alt="Overlay detalhado" /> |

## Principais recursos

- **Tela inicial estilo console (TV e celular):** abre diretamente quando há apenas um PC pareado, roda em modo tela cheia imersivo em paisagem, exibe a biblioteca de jogos, status da rede, cartões rápidos (*Qualidade*, *Overlay*, *Latência*, *Testar rede*) e barra de dicas de botões do controle (também tocáveis no celular).
- **Configurações simplificadas:** tela única com perfis de qualidade, chips de resolução (incluindo `1440p`), FPS, bitrate, modo de latência simplificado (*Equilibrado* / *Responsivo*), áudio e controle. Opções extras ficam recolhidas em *Avançado* e opções não utilizadas (como HDR) ficam ocultas.
- **Teste real de streaming (velocímetro):** verifica tela e decodificadores de hardware (`HEVC` / `H.264` / `AV1`) e dispara tráfego UDP real a partir do *Eclipse Helper* no Windows para medir latência e banda, recomendando e aplicando resolução, FPS e bitrate ideais.
- **Overlay de desempenho em 3 níveis:** *Mínimo*, *Compacto* e *Detalhado* (com gráfico de 30 s de *frame pacing*, engasgos/min, rede, temperatura e bateria do aparelho).
- **Consultor de bitrate e estabilidade:** analisa cada sessão (a partir de 2 minutos) e sugere ajustes conservadores de bitrate na próxima abertura caso haja perda de pacotes, engasgos ou folga de banda, além de contar com recuperação automática do decodificador.
- **Mini-apps por jogo:** permite marcar jogos no app (*Criar app na gaveta*) e gerar APKs leves individuais com capa e banner para aparecerem como apps próprios na gaveta do celular ou na biblioteca da Android TV.

## Compatibilidade

| Componente | Suporte | Observações |
| :--- | :--- | :--- |
| **Servidor no PC** | [Apollo](https://github.com/ClassicOldSong/Apollo) *(recomendado)* e [Sunshine](https://github.com/LizardByte/Sunshine) | O Apollo habilita criação automática de tela virtual no PC |
| **Sistema Android** | Android `5.0+` (API 21+) | Celulares, tablets, Android TV / Google TV e Fire TV |
| **Dispositivos testados** | Celulares Android (`arm64-v8a`), Realme 4K Google TV Stick (`armeabi-v7a`), Amazon Fire TV Stick (`armeabi-v7a`) | Navegação completa por toque, controle Bluetooth/USB ou controle remoto da TV |

## Como começar (Guia rápido)

1. **No PC Windows:** instale e deixe rodando o [Apollo](https://github.com/ClassicOldSong/Apollo) (recomendado) ou [Sunshine](https://github.com/LizardByte/Sunshine) com seus jogos configurados.
2. **No Android / TV:** baixe o APK compatível na [página de Releases](https://github.com/shad0w77-code/eclipse/releases/latest) e instale no aparelho.
3. **Opcional (recomendado para o teste de rede):** no PC Windows, execute uma vez o instalador do *Eclipse Helper* para liberar o teste real de streaming com velocímetro:
   ```powershell
   .\tools\host\install-helper.ps1
   ```
4. **Pareie e teste:** abra o **Eclipse**, faça o pareamento com o seu PC digitando o PIN, entre em **Testar rede** para medir sua conexão Wi-Fi/cabo e clique em **Aplicar** na recomendação ideal.

## Atalhos de controle e gestos

### Na tela inicial

| Botão / Toque | Ação |
| :---: | :--- |
| `A` *(ou toque no jogo)* | Abrir o jogo selecionado |
| `B` | Voltar |
| `Y` *(ou toque longo)* | Abrir opções do jogo (ex.: criar app na gaveta / encerrar sessão) |
| `Start` *(ou barra de dicas)* | Abrir **Configurações** |

### Durante o jogo

| Atalho / Gesto | Ação |
| :---: | :--- |
| `Select + R3` *(pressionar analógico direito)* | Alternar nível do overlay (`Desligado → Mínimo → Compacto → Detalhado`) |
| Toque rápido no overlay | Alternar nível do overlay |
| Toque longo no overlay ou botão `Voltar` | Abrir o menu rápido do Eclipse |

## Instalação (APK)

Baixe o APK correspondente à arquitetura do seu aparelho na [última Release](https://github.com/shad0w77-code/eclipse/releases/latest):

| Arquivo | Arquitetura | Indicação |
| :--- | :--- | :--- |
| `Eclipse-1.0-arm64-v8a.apk` | `arm64-v8a` | Maioria dos celulares Android modernos e Android TVs 64-bit *(recomendado)* |
| `Eclipse-1.0-armeabi-v7a.apk` | `armeabi-v7a` | TV sticks (Realme Stick, Fire Stick, Mi Stick) e aparelhos Android 32-bit |
| `Eclipse-1.0-x86_64.apk` | `x86_64` | Emuladores e dispositivos x86 64-bit |
| `Eclipse-1.0-x86.apk` | `x86` | Emuladores e dispositivos x86 32-bit |

No Android / Android TV, habilite a instalação de apps de fontes desconhecidas para instalar o APK.

## Ferramentas auxiliares (`tools/`)

### 1. Instalar na TV / TV Stick pela rede

Ative *Opções do desenvolvedor > Depuração ADB* (e *Depuração pela rede*, se disponível) na TV e execute no PowerShell:

```powershell
.\tools\install-tv.ps1 -Ip 192.168.1.100
.\tools\install-tv.ps1 -Ip 192.168.1.100 -SemBuild   # instala apenas o último APK compilado
```

### 2. Eclipse Helper no Windows (para o teste real de streaming)

Instala uma tarefa agendada que inicia o `tools/host/eclipse-helper.ps1` ao fazer login no Windows (escutando na porta UDP `48100`) e libera essa porta no Firewall do Windows (pede elevação para administrador uma vez):

```powershell
.\tools\host\install-helper.ps1
.\tools\host\install-helper.ps1 -Remover   # remove a tarefa agendada e a regra de firewall
```

### 3. Gerar e instalar mini-apps por jogo

Após marcar os jogos desejados dentro do Eclipse com *Criar app na gaveta*, gere e instale os APKs stub via ADB:

```powershell
.\tools\make-game-apps.ps1                              # celular conectado via USB
.\tools\make-game-apps.ps1 -Serial 192.168.1.100:5555   # Android TV / TV stick via ADB
.\tools\make-game-apps.ps1 -ManterMarcados              # mantém as marcações no aparelho após instalar
```

## Perguntas frequentes (FAQ)

- **O teste de rede mostra *"sem resposta do PC"*:**
  Verifique se o PC e o celular/TV estão na mesma rede local e se o *Eclipse Helper* está instalado e rodando no Windows (`.\tools\host\install-helper.ps1`, porta UDP `48100`).
- **Posso manter o Eclipse instalado junto com o Artemis ou o Moonlight?**
  Sim. O Eclipse usa `applicationId` próprio (`com.limelight.eclipse`), então não substitui nem conflita com outros clientes instalados.
- **Qual APK devo baixar para TV Stick ou celular?**
  Para a maioria dos celulares Android atuais e TVs 64-bit, use `Eclipse-1.0-arm64-v8a.apk`. Para TV sticks 32-bit (como Fire TV Stick e Realme 4K Stick), use `Eclipse-1.0-armeabi-v7a.apk`.
- **Funciona com Sunshine ou só com Apollo?**
  Funciona com ambos. Usando o **Apollo**, você também aproveita recursos extras como a criação automática de tela virtual ajustada para a resolução do aparelho.

## Compilação (Build)

### Pré-requisitos

- **JDK 17**
- **Android SDK** (`compileSdk 36`, `targetSdk 34`, `minSdk 21`)
- **Android NDK** `27.0.12077973`

### Passos

1. Inicialize os submódulos:
   ```powershell
   git submodule update --init --recursive
   ```
2. Crie/ajuste o arquivo `local.properties` na raiz do repositório apontando para o Android SDK:
   ```properties
   sdk.dir=C:\\Users\\SeuUsuario\\AppData\\Local\\Android\\Sdk
   ```
3. **Atenção no Windows (caminhos com espaço):** o `ndk-build` não aceita espaços no caminho do projeto. Se o repositório estiver em uma pasta cujo caminho contenha espaços, compile através de uma junção (directory junction) sem espaços no mesmo drive (o script `tools/install-tv.ps1` cria essa junção automaticamente).
4. **Assinatura de release (opcional):** coloque o keystore `.jks` e o arquivo `keystore.properties` (com `storeFile`, `storePassword`, `keyAlias` e `keyPassword`) dentro da pasta `key/` (ambos ignorados pelo Git).
5. Compile os APKs de release:
   ```powershell
   .\gradlew.bat assembleNonRoot_gameRelease
   ```

Os APKs gerados por ABI (`arm64-v8a`, `armeabi-v7a`, `x86`, `x86_64`) ficam em `app/build/outputs/apk/nonRoot_game/release/`.

## Créditos e Licença

- Baseado no [Artemis](https://github.com/ClassicOldSong/moonlight-android) (ClassicOldSong) e no [Moonlight Android](https://github.com/moonlight-stream/moonlight-android) (Cameron Gutman, Diego Waxemberg, Aaron Neyer e Andrew Hennessy).
- Distribuído sob a licença descrita em [LICENSE.txt](LICENSE.txt) (GPLv3).
