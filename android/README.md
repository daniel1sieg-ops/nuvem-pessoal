# Nuvem Android launcher

Este diretório contém um lançador Android independente do site publicado. Ao tocar no ícone, o app envia uma URL HTTPS por `ACTION_VIEW` e abre o navegador externo; não contém WebView nem credenciais OAuth.

O workflow `.github/workflows/android-apk.yml` é executado somente na branch `android-apk` (ou manualmente). Ele baixa o ícone atual do site, gera uma chave de assinatura temporária apenas no runner, compila e verifica o APK assinado e guarda o artefato por 14 dias. A chave privada não é versionada nem incluída no APK.
