# Changelog

Todas as mudanças notáveis do **Eclipse** estão documentadas neste arquivo.

O formato segue a recomendação [Keep a Changelog](https://keepachangelog.com/pt-BR/1.1.0/).

## [Não lançado]

### Removido

- Removidos os atalhos (`Select+L3`), as opções do menu rápido, as strings e o script `tools/host/rtss-toggle.ps1` de controle do RivaTuner (RTSS), mantendo intacto o overlay de desempenho integrado do Eclipse (`Select+R3`).

## [1.0] - 2026-11-24

Primeira versão estável do **Eclipse**, baseada no [Artemis](https://github.com/ClassicOldSong/moonlight-android) (Moonlight Android), com experiência simplificada para celular e Android TV.

### Adicionado

- **Tela inicial estilo console (TV e celular):**
  - Layout em tela cheia imersiva e paisagem que se ajusta a qualquer tela sem rolagem e respeita margens seguras na TV.
  - Abertura automática da biblioteca quando há apenas um PC pareado.
  - Barra de status de rede, cartões de acesso rápido (*Qualidade*, *Overlay*, *Latência*, *Testar rede*) e barra de dicas de controle também clicáveis no celular.
- **Nova tela de configurações simplificadas:**
  - Tema escuro com paleta ciano, valores atuais visíveis em cada cartão e opção *Avançado* para ajustes extras.
  - Perfis de qualidade prontos, chip para `1440p` e suporte a perfil personalizado.
  - Teste de dispositivo local (tela, decodificador de hardware e qualidade do link).
- **Teste real de streaming com velocímetro animado:**
  - Verificação de tela, decodificadores (`HEVC`, `H.264`, `AV1`), medição de latência e rajada de tráfego UDP real contra o *Eclipse Helper*, tolerante a oscilações de Wi-Fi.
  - Recomendação automática e aplicação direta de resolução, FPS e bitrate.
- **Overlay de desempenho em 3 níveis e menu rápido:**
  - Níveis *Mínimo*, *Compacto* e *Detalhado* (com gráfico de 30 s de *frame pacing*, engasgos por minuto, rede e dispositivo) com atalho rápido também na TV.
  - Atalho no menu rápido para alternar o OSD do RivaTuner Statistics Server (RTSS) no PC via comando do servidor no Apollo.
- **Consultor de bitrate e estabilidade:**
  - Análise automática ao final de sessões (a partir de 2 minutos) sugerindo ajustes conservadores de bitrate quando há perda/engasgos ou folga de banda.
  - Recuperação automática de decodificador e padrões automáticos baseados no dispositivo.
- **Mini-apps por jogo:**
  - Opção *Criar app na gaveta* para exportar jogos marcados e gerar APKs stub individuais com ícone e banner para a gaveta do celular e biblioteca da Android TV.
- **Ferramentas auxiliares (`tools/`):**
  - `tools/install-tv.ps1` para compilar em release e instalar na TV/TV stick via ADB pela rede.
  - `tools/make-game-apps.ps1` e projeto `tools/gamestub/` para gerar e instalar mini-apps por jogo.
  - `tools/host/install-helper.ps1` e `tools/host/eclipse-helper.ps1` para responder ao teste real de streaming no Windows (UDP `48100`).
  - `tools/host/rtss-toggle.ps1` para alternar o RivaTuner no PC host.

### Alterado

- Identidade visual completa para **Eclipse** (`com.limelight.eclipse` / `com.limelight.eclipse.debug`), incluindo novo ícone adaptativo/monocromático, banner de Android TV, cores e strings traduzidas para Português (`pt-BR`).
- Modo de latência simplificado substituindo as antigas opções de *frame pacing* e LFR, além de remoção do modo *Warp*.
- Empacotamento de recursos enxugado para Português (`pt`, `pt-rBR`) e Inglês (`en`).
- Configuração de assinatura de release via `key/keystore.properties` e `key/*.jks` (ignorados pelo Git).

### Removido

- Suporte e opções de HDR desativados e ocultados da interface.
- Opções sem uso, botões de ajuda/perfis legados, substituições de tela e feed do Obtainium do Artemis removidos da interface principal.

### Corrigido

- Crash ao fixar atalho de jogo na tela inicial.
- Crash na tela de configurações causado por grupos recolhíveis aninhados.
