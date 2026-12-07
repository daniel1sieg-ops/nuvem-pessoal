# Nuvem Android — backup de fotos da câmera

A branch `android-apk` contém um app Android nativo (sem WebView para OAuth) para enviar, mediante opt-in, somente fotos novas em `DCIM/Camera/` para a pasta `Nuvem - Fotos da camera` no Drive do usuário. Não inclui mídia antiga, vídeos, screenshots ou outras pastas por padrão.

## Privacidade e escopo

- O app pede `READ_MEDIA_IMAGES` (Android 13+) ou `READ_EXTERNAL_STORAGE` (Android 6–12); Android 14+ declara também acesso a fotos selecionadas, mas o backup exige permissão completa.
- A ativação registra a data inicial após permissão e autorização. A seleção consulta `DCIM/Camera/` e filtra pela data em que a mídia foi adicionada ao MediaStore. A data EXIF não é um critério confiável (pode estar ausente ou desatualizada); portanto fotos antigas importadas depois da ativação para essa pasta podem ser incluídas.
- As fotos originais são enviadas sem alterar metadados EXIF (que podem conter localização). O nome remoto é determinístico e há consulta prévia ao Drive para reduzir duplicações após resposta de rede ambígua.
- O envio inicia uma sessão resumível do Drive, mas transfere cada foto em uma única requisição. Se a transferência for interrompida, a sessão não é persistida nem retomada por byte: o worker inicia outra e verifica o nome no Drive para evitar duplicação se a anterior tiver concluído.
- WorkManager agenda um envio inicial e verificações horárias, em lotes de até 2 fotos para manter folga no limite de execução em segundo plano. Por padrão requer rede não tarifada e o worker confirma Wi‑Fi; o Android pode adiar tarefas em segundo plano.
- O app não persiste tokens OAuth; tokens de acesso temporários são obtidos via Google Play Services e ficam em memória.

## OAuth e pré-requisitos

A implementação usa `AuthorizationClient` e o escopo `drive.file`, com cliente OAuth Android associado ao `applicationId` `br.com.danielsieg.nuvem` e ao SHA‑1 do certificado de assinatura. Não há segredo OAuth no código nem no workflow. **Ainda não há credencial Android registrada nem chave estável de distribuição configurada.** O build de CI usa a assinatura debug temporária do runner, cuja identidade muda; não cadastre esse certificado como identidade de distribuição.

Para teste real, configure um cliente OAuth Android com package e SHA‑1 da chave estável que será usada. A integração Google e o fluxo completo devem ser testados em dispositivo Android após isso. Este protótipo usa a API nativa recomendada pelo Google; não implementa authorization-code + PKCE literal nem persiste refresh tokens. Se PKCE literal for requisito, é necessária uma arquitetura suportada e revisada antes de ativar.

## Build e testes

`.github/workflows/android-apk.yml` continua executando `testDebugUnitTest`, montando `assembleDebug` e verificando a assinatura debug localmente. `.github/workflows/android-release-apk.yml` repete esses testes como pré-requisito, monta `assembleRelease` **sem assinar** e guarda o `app-release-unsigned.apk` e seu SHA-256 como artifact do GitHub Actions por 30 dias. O download exige login no GitHub e acesso ao repositório; não há APK commitado, segredo/chave de assinatura usado, nem release publicado. A branch `main` não é modificada.

Um build verde não demonstra OAuth funcional nem substitui teste em dispositivo Android. O APK release é unsigned e precisa ser assinado localmente antes da instalação.
