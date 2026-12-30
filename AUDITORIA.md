# Auditoria do Sintonia IPTV

A revisão partiu de `upstream/main` no commit `8058e1a` de `Lucosec/sintonia-iptv`. As alterações ficam na branch `fix/auditoria-sintonia`. O banco continua na versão 4. As correções usam os campos existentes.

## Resultado da execução local

- **92 testes passaram**, sem falhas nem testes ignorados. O teste de interrupção importou um lote de 6 mil filmes, simulou uma resposta truncada e confirmou que o filme original permaneceu disponível. Depois, uma resposta completa publicou os 6 mil itens.
- **Cinco testes do player** simularam a seleção de HD quando o vídeo 4K fica sem imagem e sem formato identificado em retrato, paisagem e TV, o cancelamento da troca ao mudar a fonte ou receber imagem e o limite de carregamento inicial.
- **Seis testes de interface** exercitaram os diálogos de PIN e atualização em retrato, paisagem e modo TV, incluindo ação por D-pad. As outras telas foram verificadas por leitura do código e testes das regras associadas.
- **Lint** passou de 2 erros e 179 avisos para 0 erros e 80 avisos. Restaram 75 sugestões de versões de dependências, 3 do Android Gradle Plugin, 1 de PiP e 1 de tamanho do vetor do banner da TV. A revisão manteve as versões atuais para evitar uma migração conjunta de Kotlin, Compose e Gradle. O PiP continua manual e o banner mantém suas dimensões.
- **APK de depuração** gerado com a versão 1.1.1, build 3. O `apksigner` confirmou a assinatura v2. O `aapt` identificou a atividade de entrada no celular e na TV. Nenhum pacote foi publicado.
- **Validação física pendente.** O ADB não detectou aparelhos. O emulador local ficou sem aceleração de hardware e a inicialização por software falhou. Não houve instalação em aparelho real, teste com provedor real nem medição de desempenho.

## Prioridade crítica

| Risco | Correção | Evidência |
| --- | --- | --- |
| Uma resposta de erro do Xtream ou uma página HTML no lugar da lista M3U podia remover conteúdo local. | Validar autorização, formato dos catálogos e presença de itens M3U antes de calcular exclusões. Um erro de uma seção do Xtream preserva os itens anteriores dessa seção e gera um aviso. | `XtreamStreamingParserTest` e `XtreamSyncIntegrationTest` simulam erros, sincronizações sucessivas, remoções legítimas e busca. |
| URLs da lista, de reprodução e do guia podiam expor credenciais em campos do banco, no estado salvo e nos ajustes. | Usar o cifrador do projeto, retirar os endereços dos ajustes e limitar as mensagens gravadas na sincronização. Manter a identificação do provedor entre aparelhos com chaves diferentes. | O teste de integração usa um cifrador simulado para verificar a gravação e a leitura. O Android Keystore real precisa de validação física. |
| Era possível trocar ou remover o PIN sem saber o anterior. O player aceitava entradas que não passavam pelo bloqueio da lista. | Exigir o PIN atual para administrar o bloqueio e conferir canais e categorias no player, incluindo filmes, séries e troca automática de variante. | `ParentalLockAndCurationTest` cobre as regras de PIN e categorias. `PinDialogTest` cobre os controles. Verificar os caminhos completos nos aparelhos. |

## Prioridade alta

| Risco | Correção | Evidência |
| --- | --- | --- |
| Um arquivo de atualização podia ir para o instalador sem uma soma de verificação disponível. | Interromper a instalação se o SHA-256 estiver ausente ou não conferir. Usar o arquivo de verificação do APK escolhido. | `AppUpdateManagerTest` simula ausência, divergência e sucesso. |
| Uma atualização antiga do histórico podia desfazer uma exclusão. Toques rápidos podiam alternar favoritos de forma inconsistente. | Comparar o horário da última alteração, priorizar exclusões em caso de empate e alternar o favorito em uma transação por perfil. | `LanSyncMergeEngineTest`, `LanSyncServerLoopbackTest` e `XtreamSyncIntegrationTest`. |
| Duas sincronizações ou a remoção de um provedor podiam disputar gravações. Uma falha persistente aparecia como sucesso. | Coordenar a gravação do catálogo e a exclusão do provedor. Informar falha após as tentativas do serviço de sincronização. | `CatalogSyncCoordinatorTest` e revisão do fluxo do WorkManager. |
| A troca rápida de canais podia exibir a prévia ou a programação da seleção anterior. | Cancelar carregamentos anteriores, conferir a identidade do canal e pausar a reprodução quando a tela deixa de estar ativa. | Revisão do player e testes das políticas de reprodução. O comportamento do decodificador depende do hardware. |
| O player podia reproduzir áudio sem mostrar imagem e sem trocar a qualidade quando o formato de vídeo era desconhecido. | Após 4,5 segundos em estado pronto sem o primeiro quadro, tentar outra variante ao vivo. Quando há alternativas, também limitar o carregamento inicial contínuo a 15 segundos. | `FirstFrameWatchdogTest` simula a ausência de formato de vídeo, a troca de fonte, a chegada do primeiro quadro e o carregamento prolongado. |

## Outras correções

- O guia mantém vínculos anteriores quando o provedor omite o identificador. A importação só registra dados de cache após concluir o processamento do XMLTV.
- A notificação e o aviso interno disputam o mesmo lembrete com uma atualização atômica. O app consulta o lembrete gravado para abrir o canal no provedor correto. Lembretes excluídos deixam de disparar.
- O catálogo Xtream de filmes usa lotes temporários isolados do catálogo visível. A troca ocorre numa transação depois que o último item é validado. Em caso de falha, a versão publicada permanece intacta. Essa garantia requer espaço temporário para os dois catálogos.
- A lista M3U remove episódios obsoletos no mesmo processamento que atualiza as séries. O Xtream remove os episódios das séries excluídas.
- A ação de favorito em um grupo de canais considera a variante marcada, tanto na lista do celular quanto no painel da TV.
- Os diálogos de PIN e atualização aceitam rolagem em telas baixas e foco automático na TV. Os botões compartilhados evitam paradas duplicadas de foco.
- O lint passa a bloquear erros. Foram removidas 92 strings sem referência e corrigidas declarações de recursos e visibilidade de aplicativos no Android.

## Como reproduzir a validação local

No Windows, com o ambiente indicado em `scripts/env.ps1`, execute na raiz do projeto.

```powershell
. .\scripts\env.ps1
.\gradlew.bat assembleDebug testDebugUnitTest lintDebug --no-daemon
```

O Gradle grava o APK em `app/build/outputs/apk/debug/`, os testes em `app/build/reports/tests/testDebugUnitTest/index.html` e o lint em `app/build/reports/lint-results-debug.html`.

## Roteiro de validação física

Use um perfil de teste com conteúdo autorizado. O APK de depuração usa o mesmo identificador do app. Se a assinatura instalada for diferente, preserve a instalação com dados reais e use outro aparelho de teste.

| Aparelho | Ação | Resultado esperado |
| --- | --- | --- |
| Celular em pé | Entrar em Ao vivo, favoritar uma variante, abrir a Biblioteca e voltar. Abrir o guia e agendar um lembrete. | O favorito corresponde à variante escolhida. O alerta e os controles ficam dentro da área segura. |
| Celular deitado | Girar durante a reprodução, voltar ao guia, percorrer a grade e abrir o PIN e o aviso de atualização. | O vídeo mantém o conteúdo. A grade rola continuamente. O teclado e os botões podem ser alcançados. |
| Fire TV Stick HD | Navegar com setas e OK, alternar prévia e tela cheia, trocar entre canais HD e voltar à lista. Testar uma variante incompatível com alternativa HD. | O foco acompanha a seleção, a prévia para ao sair e o player tenta a variante compatível ou explica a falha. Registrar tempo até a imagem, travamentos e uso de memória. |
| Todas as visões | Definir PIN, bloquear uma categoria e abrir um item por Início, Busca, Biblioteca, guia e player. Tentar remover o PIN com código incorreto. | A reprodução protegida exige autorização e o PIN incorreto mantém o bloqueio. |
| Dois provedores | Agendar em um provedor, trocar para outro com o mesmo número de canal e abrir o lembrete. Repetir após excluir um provedor de teste. | A ação abre o canal do provedor de origem. Um lembrete excluído não deve abrir outro canal. |
| Celular e TV | Parear na LAN com o mesmo provedor e perfil. Excluir um favorito e um item do histórico. Sincronizar nos dois sentidos e reabrir o app. | Os itens permanecem removidos e os demais perfis não mudam. |

## Limites da revisão

O teste local usa serviços simulados, Room em memória, Compose e Robolectric. Os testes não medem o tempo de importação de listas grandes com o Android Keystore nem o consumo do decodificador em hardware. A sincronização LAN continua usando HTTP com mensagens autenticadas e deve ser usada em rede confiável.

Um catálogo Xtream que devolve uma lista JSON válida e vazia ainda representa uma seção vazia. Os links diretos antigos são substituídos ao atualizar cada seção com sucesso.
