# Galeria Android 0.9.30

Visualizador com a barra e o Menu das outras telas, OCR no lugar dos três pontos e linha do tempo mais simples.

- **Sem os três pontos:** dentro de uma mídia, o canto superior direito agora tem o botão de reconhecer o texto da foto.
- **Barra do visualizador:** embaixo fica a mesma barra das outras telas, com quatro atalhos e o botão Menu. O Menu abre o painel com todas as opções que ficavam nos três pontos, como ícones, e qualquer uma pode ser arrastada para a barra. Fotos, vídeos e a Lixeira guardam arrumações separadas.
  - Foto: Editar, Informações, Compartilhar e Excluir na barra; no Menu, Renomear, Abrir com, Copiar para, Mover para, Ocultar, Definir como, Alterar orientação, Exportar como PDF, Redimensionar, Exibir no mapa (quando há localização) e Apresentação.
  - Vídeo: Som, Modo cinema, Compartilhar e Excluir na barra; no Menu, Editar, Separar (em vídeos mesclados), Abrir com, Copiar para, Mover para, Ocultar, Informações, Repetir e, no modo cinema, Trilha de áudio e Legenda.
  - Lixeira: Restaurar e Excluir definitivamente na barra; no Menu, Informações e Abrir com.
- **Linha do tempo:** tocar na barra de progresso só leva o vídeo ao ponto tocado, sem abrir a linha do tempo. Ela aparece pelo seu botão ou, para quem preferir, sempre, com a nova opção "Mostrar linha do tempo nos vídeos" em Configurações › Vídeos (desligada por padrão). Vale também para as fotos em movimento.
- **Zoom da linha do tempo:** dois níveis, a visão geral e um segundo por quadro. O botão abre, aproxima e fecha; tocar na faixa aproxima uma vez e, já aproximada, leva ao ponto tocado.

## APK

Versão 0.9.30, código Android 9030. O APK de distribuição usa a chave permanente das versões anteriores.

- Arquivo: `Galeria-Android-versao-0.9.30.apk`
- Tamanho: 45746455 bytes
- SHA-256: `5542b6e0bd626cbf9d1118625a05420eb48f3f7192e1a184e28b6530f00a895f`
- SHA-256 do certificado: `1795e4918be4f3d0f9d7da2d16fd961658a27ce731f0343b9b357501fb6b63ce`

## Validação

A execução completa `20261201-171535-052-062cc8ab` (`-Delivery`) aprovou **395 testes unitários** e **203 testes de interface**, sem falhas ou ignorados. Lint sem erros (204 avisos). O recibo foi aprovado por `assert-delivery-validation.ps1`.

Os smokes de OCR nos fundos claro e escuro passaram em uma cópia assinada para testes, com as 634 entradas de conteúdo idênticas ao APK de distribuição. Essa cópia não é distribuída.

Pendente de conferência em aparelho real: a barra do visualizador em telas de diferentes tamanhos e o arrasto de ícones entre a barra e o Menu dentro de uma mídia. A validação automatizada usa o emulador padrão e arquivos de teste.