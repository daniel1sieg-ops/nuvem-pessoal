# Nuvem Android — fotos e vídeos

O app Android nativo permite fazer backup, com autorização explícita, das fotos e vídeos antigos e novos disponíveis em todas as pastas acessíveis pelo MediaStore (incluindo câmera, screenshots e mídias baixadas) para a pasta `Nuvem - Fotos da camera` no Google Drive. Os arquivos originais não são alterados nem apagados.

## Privacidade, escopo e execução

- No Android 13+ são solicitadas permissões separadas de leitura de imagens e vídeos. No Android 14+ o acesso selecionado/parcial pode ser oferecido pelo sistema; o backup só prossegue quando há permissão completa para ambos os tipos, e a interface explica isso. Android 6–12 usa `READ_EXTERNAL_STORAGE`.
- A descoberta usa paginação keyset ordenada por `DATE_ADDED` (segundos) e `_ID`, sem usar data EXIF como fronteira. Cada tipo tem cursor persistido separadamente; os cursores avançam apenas após conferência no Drive ou upload bem-sucedido. Páginas são limitadas a 100 registros e cada execução envia até 2 itens, enfileirando continuação.
- Nomes remotos determinísticos derivados da identidade do registro MediaStore e uma consulta prévia no Drive evitam duplicação depois de interrupção ou resultado de rede ambíguo; o estado local não guarda uma lista ilimitada de mídias.
- Upload envia mídia original, incluindo metadados (que podem conter localização), sem apagar nem editar a origem. Sessões resumíveis de Drive não são retomadas por byte após interrupção; uma execução futura verifica o nome antes de enviar novamente.
- WorkManager agenda execução inicial e verificações horárias; a rede é Wi-Fi por padrão. O Android pode adiar execução em segundo plano. Tokens OAuth não são persistidos; Google Play Services fornece token temporário em memória.
- O escopo Google Drive permanece `drive.file`, limitado aos arquivos criados ou selecionados pelo app; não é acesso geral aos arquivos pessoais do Drive.

## OAuth e pré-requisitos

A implementação usa `AuthorizationClient` e `drive.file`, com cliente OAuth Android associado ao `applicationId` `br.com.danielsieg.nuvem` e SHA-1 do certificado de assinatura. Não há segredo OAuth no código/workflow. Ainda não há credencial Android registrada nem chave estável de distribuição configurada.

O fluxo Google e o backup ponta a ponta exigem cliente OAuth corretamente configurado e teste em dispositivo Android. Um build verde não prova OAuth nem acesso MediaStore em aparelhos reais.

## Build e testes

O workflow Android executa `testDebugUnitTest`, monta APKs de teste e verifica assinatura debug; release CI é unsigned e não é publicada automaticamente. Testes unitários não demonstram permissões reais, uploads, continuidade pós-interrupção, ou comportamento OEM.
