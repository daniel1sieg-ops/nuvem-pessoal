# Nuvem Android — backup de fotos da câmera

A branch `android-apk` contém agora um app Android nativo (sem WebView para OAuth) para enviar, mediante opt-in, somente fotos novas em `DCIM/Camera/` para a pasta `Nuvem - Fotos da camera` no Drive do usuário. Não inclui mídia antiga, vídeos, screenshots ou outras pastas por padrão.

## Fluxo e privacidade

- O app solicita `READ_MEDIA_IMAGES` (Android 13+) ou `READ_EXTERNAL_STORAGE` (Android 6–12). Android 14+ também declara acesso a fotos selecionadas, mas o backup exige a permissão de imagens completa; acesso parcial não é tratado como backup completo.
- A data de ativação é registrada somente depois da permissão e autorização. O scanner filtra pela pasta Camera, data de adição e data de captura, ignorando mídias antigas/importadas.
- O escopo Drive usado é `drive.file`; as fotos originais são enviadas sem alterar metadados EXIF (que podem conter localização), com nomes determinísticos e verificação prévia no Drive para evitar duplicatas após uma resposta de rede ambígua.
- WorkManager agenda um envio inicial e verificações a cada 6 horas. Por padrão requer rede não tarifada e o worker confirma Wi‑Fi; há opção de usar qualquer conexão. O sistema Android pode adiar trabalhos em segundo plano.
- O usuário controla ativação, opção Wi‑Fi e sincronização manual, e vê o estado/última execução. Desativar cancela os trabalhos agendados. Nenhum token de acesso ou segredo OAuth é persistido pelo app: o Google Play Services fornece tokens curtos em memória e pode exigir reconexão. A autorização Google pode ser removida nas configurações da Conta Google.

## OAuth e pré-requisitos de configuração

A implementação segue o caminho nativo recomendado pelo Google: `AuthorizationClient` (Google Play Services), com um cliente OAuth Android vinculado ao `applicationId` `br.com.danielsieg.nuvem` e ao SHA‑1 do certificado de assinatura. Não há client secret no código, workflow, artefato ou repositório.

**Não há credencial Android registrada nem chave estável configurada neste branch.** O APK de CI é um debug APK assinado pelo debug keystore efêmero do runner; seu certificado muda e não deve ser cadastrado como se fosse uma identidade de distribuição estável. Para teste real, primeiro escolha e proteja uma chave estável e configure o cliente Android para o package acima e SHA‑1 daquela chave; se a chave mudar, o OAuth deixa de reconhecer o app.

### Observação sobre PKCE / authorization code

A solicitação mencionava authorization code + PKCE. Para Android, a documentação atual do Google recomenda `AuthorizationClient` com cliente Android (package + SHA‑1), que retorna token de acesso curto ao app; ela reserva auth code/refresh token para troca no backend e orienta não guardar refresh tokens no dispositivo. A documentação de OAuth nativo também marca custom URI schemes como não suportados para Android e loopback como descontinuado em clientes móveis. Por isso este protótipo **não finge** implementar um redirect PKCE móvel que o Google não recomenda; usa a API nativa do Google e não embute segredo. Se PKCE literal for requisito inegociável, será preciso desenhar e revisar uma arquitetura de backend/redirect suportada antes de ativar a sincronização.

## Build

`.github/workflows/android-apk.yml` executa somente na branch `android-apk` (ou manualmente), roda testes unitários e `assembleDebug`, verifica assinatura/checksum e salva um artifact temporário por 14 dias. Não publica GitHub Release, não altera `main` e não requer secrets para compilar. O artifact é para avaliação; não demonstra OAuth funcional sem a configuração acima e não garante atualização in-place com uma chave estável.
