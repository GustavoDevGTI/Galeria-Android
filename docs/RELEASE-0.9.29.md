# Galeria Android 0.9.29

Menu da seleção completo, menus que saem do ícone, Tema na própria tela, Separar em segundo plano e aba de álbuns mais estreita.

- **Menu da seleção no álbum:** além de Compartilhar, Favoritar, Excluir, Mover e Mesclar, o painel do Menu agora tem Separar, Copiar para, Girar, Propriedades, Renomear, Ocultar, Criar atalho, Abrir com, Definir como, Redimensionar, Editar, Corrigir data da foto e Selecionar tudo. Qualquer opção pode ser arrastada para a barra.
- **Corrigir data da foto:** usa a data gravada pela câmera ou a do nome do arquivo (por exemplo, `IMG-20261129-WA0026`) e passa a mostrar essa data na galeria. Uma foto que já está no dia certo não muda.
- **Menus centralizados:** o painel do Menu cresce a partir do botão Menu, e as janelas de Ordenar, Mover para, Copiar para, o menu do visualizador e as demais saem do ícone tocado e ficam no meio da tela, em vez de presas à borda direita.
- **Tema na própria tela:** a opção Tema abre a roda de cores ali mesmo, na tela inicial ou no álbum, com a tela acompanhando a cor escolhida. Não leva mais para Configurações.
- **Separar:** aparece como botão na barra de um vídeo mesclado, no Menu da seleção e no menu do visualizador. Começa na hora, sem pergunta e sem abrir o editor, mostrando só a barra de progresso com a opção "Segundo plano". A notificação acompanha o progresso, como na mesclagem, e as mídias originais voltam.
- **Aba de álbuns:** ocupa metade da tela, com linhas mais compactas. Nomes longos são cortados, e o álbum atrás continua visível.

## APK

Versão 0.9.29, código Android 9029. O APK de distribuição usa a chave permanente das versões anteriores.

- Arquivo: `Galeria-Android-versao-0.9.29.apk`
- Tamanho: 45740320 bytes
- SHA-256: `f737739c330f46ce564229f62b0f7c2095f86bfa75932e37c7398141d73b180a`
- SHA-256 do certificado: `1795e4918be4f3d0f9d7da2d16fd961658a27ce731f0343b9b357501fb6b63ce`

## Validação

A execução completa `20261130-114453-922-81f28c8a` (`-Delivery`) aprovou **395 testes unitários** e **202 testes de interface**, sem falhas ou ignorados. Lint sem erros (201 avisos). O recibo foi aprovado por `assert-delivery-validation.ps1`.

Os smokes de OCR nos fundos claro e escuro passaram em uma cópia assinada para testes, com as 628 entradas de conteúdo idênticas ao APK de distribuição. Essa cópia não é distribuída.

Pendente de conferência em aparelho real: atalhos na tela inicial de cada fabricante, "Definir como" com os apps instalados e a separação de mesclagens longas. A validação automatizada usa o emulador padrão e arquivos de teste.