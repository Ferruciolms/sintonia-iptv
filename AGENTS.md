# AGENTS.md — Sintonia IPTV

Diretrizes obrigatórias para qualquer agente ou contribuidor trabalhando neste repositório.

## 1. Regra de Ouro: As 3 Visões (Obrigatório)
Toda alteração de UI, navegação, diálogo, overlay ou fluxo interativo **DEVE** ser pensada e verificada nas **3 visões** suportadas pelo app:

1. **Celular Vertical (Portrait — touch)**
   - TopBar + BottomBar (`NavigationBar`).
   - Overlays e banners sempre respeitam `WindowInsets.safeDrawing` (nunca sobrepor barra de status / relógio / gestos).
   - Usar `MobileCategoryDropdown` para preservar área útil.
2. **Celular Horizontal (Landscape — touch)**
   - Rail lateral compacto (`PhoneLandscapeTouchRail`) com `WindowInsets.safeDrawing`.
   - Evitar sidebars fixas largas em telas de toque quando comprimem o conteúdo (ex.: grade do guia).
3. **Android TV / Fire TV Stick (10-foot — D-pad)**
   - **Nunca** deixar um componente só no modo mobile e esquecer o espelho da TV (ou vice-versa).
   - Componentes espelhados que exigem checagem dupla:
     - `LiveScreen.kt`: `LiveChannelList` é a mesma nas 3 visões; o que muda é a moldura (`CategorySidebar` na TV e no celular deitado, `MobileCategoryDropdown` em pé). Ações do canal ficam no `ChannelOptionsDialog` (segurar OK ou toque longo).
     - O Guia do player é a própria `LiveScreen` (parâmetro `playerGuide`), translúcida sobre o vídeo; não há tela de guia separada no menu.
     - `SintoniaNavHost.kt`: overlays globais (ex.: `EpgReminderBannerHost`, `UpdateDialog`) **precisam** receber foco automaticamente na TV (`FocusRequester`) e aceitar `BackHandler` para dispensar.

## 1.5. Regra de Alcance Global (Onde mais isso aparece?)
Ao implementar ou corrigir qualquer ação sobre um dado/entidade (ex.: excluir do histórico, favoritar, bloquear canal, lembrar programa):
- **Nunca** altere apenas a tela citada no print/pedido sem antes **buscar em todo o repositório** todos os outros lugares onde aquele mesmo dado é exibido ou acionado:
  - `HomeScreen.kt` (*Continuar assistindo*, *Seus canais*, etc.)
  - `LiveScreen.kt` (linhas de canal e `ChannelOptionsDialog`)
  - `MoviesScreen.kt` e `SeriesScreen.kt`
  - `FavoritesScreen.kt` (**Biblioteca** — abas Favoritos, Assistir mais tarde, Coleções, Histórico)
  - `SearchScreen.kt`
  - `PlayerScreen.kt` (zapping / guia sobre o vídeo)
- Se a mesma ação fizer sentido nessas outras telas (ex.: remover um item individual do histórico também na **Biblioteca** ou via **segurar OK / long-press**), aplique de forma consistente ou avise o usuário explicitamente antes de finalizar.
- **Vale também para carregamento de dados e desempenho:** ao corrigir como uma lista é carregada (limite, paginação, filtro, ordenação, consulta pesada), procure **todas** as telas e ViewModels que carregam a mesma entidade e corrija ou avise. Para canais: `LiveViewModel`, `PlayerViewModel`, `HomeScreen.kt`, `FavoritesScreen.kt` e `SearchScreen.kt`.
- **Nenhuma lista cortada em silêncio:** onde o usuário navega por "Todos os canais", todos precisam estar acessíveis. Para poupar memória, carregue os detalhes (ex.: programação do EPG) por blocos conforme a rolagem, em vez de limitar a lista.

## 2. Ergonomia D-pad (Fire Stick / Android TV)
- **Inputs de texto:** sempre usar `SintoniaTextField` (nunca `OutlinedTextField` direto). No Fire Stick, o teclado só abre no **OK/Enter/clique**, nunca ao ganhar foco.
- **Saída rápida de listas/grades longas:** usar `BackHandler` em 2 etapas na TV (1º `Back` retorna ao header/filtros/pílulas do topo; 2º `Back` abre a sidebar) + `focusRestorer()` em containers de foco.
- **Overlays / banners acionáveis:** qualquer alerta com botões que apareça sobre outra tela **deve** chamar `requestFocus()` no botão principal quando `LocalIsTv.current` for `true`, agrupar foco com `focusGroup()` e dispensar no `Back`.
- **Sem barreiras artificiais:** preferir rolagem contínua com *viewport culling* (`renderStartMs..renderEndMs`) e `.clipToBounds()` em vez de botões manuais (`-2h` / `+2h`) tanto no mobile quanto na TV.

## 3. Hardware de Referência
- Dispositivo mínimo real de teste: **Fire TV Stick HD (1ª geração, 1080p @ 60fps, ~1 GB RAM, Fire OS 7.7)**.
- **Limitações:**
  - Não suporta vídeo **4K** em tempo real e frequentemente rejeita **H.265/HEVC Main10 / HDR**.
  - Limite típico de **1 decoder de hardware HEVC simultâneo** — sempre reaproveitar/liberar instâncias de `ExoPlayer` (ex.: `PlayerScreen` para o player em `ON_STOP`).
  - Usar `DefaultRenderersFactory.setEnableDecoderFallback(true)` e *fast-fail* com mensagem clara (ou troca automática de variante compatível ao vivo) via `StreamResiliencePolicy` quando `onRenderedFirstFrame()` não disparar.

## 4. Design System (Sintonia OLED)
- Estética **monocromática glass OLED** (`SintoniaColors.Background`, `SurfaceElevated`, `Color(0xF5121216)` com borda sutil `1.dp` `SintoniaColors.Border`).
- **Evitar** bordas neon/coloridas chamativas (ex.: verde brilhante) em cards, banners ou alertas.
- Ícones e textos com alto contraste (`Color.White` / `SintoniaColors.TextSecondary`).

## 5. Dados, Segurança e Sync
- **Persistência (Room):** qualquer alteração de entidade exige incremento de versão, `Migration` explícita em `Migrations.kt`, exportação de schema (`app/schemas/.../*.json`) e teste unitário `MigrationXToYTest`.
- **Soft-delete obrigatório:** dados sincronizados via LAN P2P (favoritos, watchlist, coleções, histórico) devem usar `isDeleted = 1` + `updatedAt = now` para preservar *tombstones*.
- **Exclusão de provedor:** limpar todas as tabelas associadas ao `providerId` dentro da transação em `ProviderRepository.deleteProvider()`.
- **Credenciais:** nunca gravar senha em texto puro (inclusive em `epgUrl` Xtream); sempre usar `CredentialCipher` (sem fallback silencioso para Base64) e URL-encoding em segmentos de path no `StreamUrlBuilder`.
- **Notificações / Alarmes:** no Android 13+ solicitar `POST_NOTIFICATIONS` em runtime; para entregas exatas com o app fechado no Android 12+, considerar `SCHEDULE_EXACT_ALARM`; no Fire TV/Android TV sempre oferecer fallback *in-app* acionável por D-pad.

## 6. Fluxo de Desenvolvimento & Verificação
1. Trabalhar em branch criada a partir de `upstream/main`.
2. **Antes de commitar e pushar**, compilar o APK debug para teste:
   ```powershell
   .\gradlew.bat assembleDebug --no-daemon
   ```
3. Executar testes unitários antes do PR:
   ```powershell
   .\gradlew.bat testDebugUnitTest --no-daemon
   ```
4. **Commits atômicos** por responsabilidade lógica (sem misturar refactor com feature/fix).
5. Manter `README.md` e schemas Room atualizados e sem código/dependências mortas (*slop*).
