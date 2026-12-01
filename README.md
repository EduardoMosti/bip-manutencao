# BIP! - Chamados de Manutenção

Aplicativo Android (Java) para abertura, fila e atendimento de chamados de manutenção no chão de fábrica. Projeto 01 da atividade "TechInova: apps para o chão de fábrica", disciplina de Desenvolvimento de Aplicativos Móveis.

## Integrantes

| Nome | Responsabilidade principal | GitHub |
|------|----------------------------|--------|
| Eduardo Mosti | Login e sessão, abertura de chamado pelo QR, validações e rotação de tela, documentação | [@EduardoMosti](https://github.com/EduardoMosti) |
| Gabriel Hausmann | Fila em tempo real, assumir e encerrar chamado, perfis e regras de segurança | [@gabHausmann](https://github.com/gabHausmann) |
| Helio do Nascimento Filho | Histórico da máquina, estados vazios, previsão de chegada, habilidades exigidas e visual do app | [@Helinho7](https://github.com/Helinho7) |
| Robson Schram | Cadastro de máquina com QR, assinatura do encerramento pelo QR da matrícula, aviso de chamado aberto | [@robsonschram](https://github.com/robsonschram) |

A divisão completa, história por história, está no quadro do projeto (veja a seção Engenharia de software).

## O problema

Quando uma máquina para, o operador avisa o líder, o líder liga para a manutenção e alguém anota num caderno. No fim do mês ninguém sabe dizer quantas vezes a injetora 3 quebrou nem quanto tempo ela ficou parada.

O BIP! elimina esse intermediário: o operador lê o QR da máquina e abre o chamado em segundos, o técnico vê a fila em tempo real e assume o atendimento, e cada chamado fica registrado com data de abertura, data de fechamento e solução aplicada, formando o histórico da máquina.

## Perfis de usuário

| Perfil | O que faz |
|--------|-----------|
| Operador | Lê o QR da máquina, abre o chamado com descrição, prioridade e, se quiser, a área e as habilidades exigidas, acompanha a previsão de chegada do técnico e assina o encerramento lendo o QR da própria matrícula. |
| Técnico de manutenção | Recebe aviso de chamado aberto, vê a fila ordenada por prioridade, consulta habilidades e áreas exigidas, assume e encerra o chamado, consulta o histórico da máquina. |

O perfil é definido pelo grupo no console do Firebase (documento `usuarios/{uid}`, campo `perfil`). O usuário nunca escolhe o próprio perfil no app.

## Telas

Prints do app rodando no emulador (imagens em [`DOCS/prints/`](DOCS/prints/)).

| Perfil | Tela | Print |
|--------|------|-------|
| Todos | Login e cadastro | <img src="DOCS/prints/login.png" width="200" alt="Login e cadastro"> |
| Operador | Tela inicial | <img src="DOCS/prints/main-operador.png" width="200" alt="Tela inicial do operador"> |
| Operador | Leitura do QR da máquina | <img src="DOCS/prints/operador-scan.png" width="200" alt="Leitura de QR"> |
| Operador | Abertura de chamado | <img src="DOCS/prints/operador-abrir-chamado.png" width="200" alt="Abertura de chamado"> |
| Operador | Acompanhamento e previsão de chegada | <img src="DOCS/prints/operador-acompanhamento.png" width="200" alt="Acompanhamento dos chamados"> |
| Operador | Assinatura do encerramento (QR da matrícula) | <img src="DOCS/prints/operador-assinar-encerramento.png" width="200" alt="Assinatura do encerramento"> |
| Técnico | Tela inicial | <img src="DOCS/prints/main-tecnico.png" width="200" alt="Tela inicial do técnico"> |
| Técnico | Fila de chamados | <img src="DOCS/prints/tecnico-fila.png" width="200" alt="Fila de chamados"> |
| Técnico | Meus atendimentos | <img src="DOCS/prints/tecnico-meus-atendimentos.png" width="200" alt="Meus atendimentos"> |
| Técnico | Encerramento com a solução | <img src="DOCS/prints/tecnico-encerrar.png" width="200" alt="Encerramento do chamado"> |
| Técnico | Máquinas e QR | <img src="DOCS/prints/tecnico-maquinas.png" width="200" alt="Máquinas e QR"> |
| Técnico | Histórico da máquina | <img src="DOCS/prints/historico-maquina.png" width="200" alt="Histórico da máquina"> |

## Tecnologias

- Android nativo em Java (Android Studio), minSdk 26
- Firebase Authentication (e-mail e senha)
- Cloud Firestore (snapshot listeners e transações)
- ZXing Android Embedded (leitura de QR Code)
- RecyclerView e Material Components

## Identidade visual

- Amarelo de Alerta Industrial `#FFC107`: botões principais de leitura e ação
- Cinza Grafite Escuro `#212121`: estrutura das telas

## Como configurar o Firebase

O arquivo `google-services.json` NÃO está no repositório (está no `.gitignore`). Quem for rodar o app deve receber o arquivo do grupo por canal privado.

Se for criar um projeto Firebase novo:

1. Acesse o [console do Firebase](https://console.firebase.google.com) e crie o projeto.
2. Adicione um app Android com o `applicationId` definido em `app/build.gradle` (`com.bip.manutencao`).
3. Baixe o `google-services.json` e coloque em `app/google-services.json`.
4. Em **Authentication > Método de login**, ative **E-mail/senha**.
5. Em **Firestore Database**, crie o banco em modo produção.
6. Publique as regras do arquivo [`firestore.rules`](firestore.rules) (console, aba Regras). Publique de novo sempre que esse arquivo mudar.
7. Crie as contas de teste (seção abaixo) pela tela de cadastro do próprio app. O app já cria o documento `usuarios/{uid}` com `nome` e `email`. No console (Firestore Database), abra esse documento e adicione o campo `perfil`, igual a `operador` ou `tecnico`. Na conta do operador, adicione também o campo `matricula` (veja "Matrículas de teste"). O app nunca grava `perfil` nem `matricula`: as regras do Firestore impedem.
8. Com a conta de técnico, cadastre as máquinas de exemplo (seção abaixo) pelo botão **Máquinas**.

## Como executar

1. Clone o repositório e abra a pasta no Android Studio.
2. Coloque o `google-services.json` em `app/` (veja a seção "Como configurar o Firebase").
3. Aguarde a sincronização do Gradle.
4. Execute em um emulador ou aparelho com Android 8.0 (API 26) ou superior. A leitura de QR exige câmera. No emulador, use um dispositivo Pixel com imagem "Google Play" (API 34 ou superior).
5. O APK de debug da última versão está na aba **Releases**.

## Contas de teste

| Perfil | E-mail | Senha |
|--------|--------|-------|
| Operador | operador@example.com | Bip@2026 |
| Técnico de manutenção | tecnico@example.com | Bip@2026 |

Contas criadas só para demonstração, sem dados reais. Depois de criar cada conta, defina o `perfil` no console, como descrito no passo 7 do Firebase.

## Matrículas de teste

A assinatura do encerramento compara o texto do QR lido com o campo `matricula` do operador em `usuarios/{uid}`. O QR da matrícula é um QR Code comum cujo conteúdo é exatamente o texto da matrícula (gere em qualquer gerador de QR Code).

| Quem | Campo `matricula` | Uso no teste |
|------|-------------------|--------------|
| Operador (`operador@example.com`) | MAT-1001 | QR que deve ser aceito |
| Outra pessoa (não cadastrada) | MAT-9999 | QR que deve ser recusado |

## Máquinas de exemplo

O QR Code de cada máquina guarda o código dela, que é o ID do documento em `maquinas`.

| Código (conteúdo do QR) | Nome | Setor |
|-------------------------|------|-------|
| MAQ-001 | Injetora 3 | Moldagem |
| MAQ-002 | Prensa Hidráulica 1 | Estamparia |
| MAQ-003 | Esteira de Embalagem | Embalagem |

## Roteiro de teste

1. **Operador:** entre com a conta de operador, toque em **Abrir chamado**, leia o QR de `MAQ-001` (ou digite o código), escolha a prioridade, descreva o problema e toque em **Abrir chamado**.
2. **Técnico:** entre com a conta de técnico. A fila mostra o chamado; toque em **Assumir** e escolha a previsão de chegada.
3. **Operador:** em **Acompanhar meus chamados**, veja o nome do técnico e a previsão de chegada.
4. **Técnico:** em **Meus atendimentos**, toque em **Encerrar** e escreva a solução aplicada.
5. **Operador:** em **Assinar encerramentos**, toque em **Assinar** e leia o QR `MAT-1001`. O chamado é assinado. Com outro chamado, o QR `MAT-9999` é recusado.
6. **Técnico:** em **Máquinas**, toque em `MAQ-001` e em **Ver histórico**: o chamado aparece com a duração do reparo.

## Modelo de dados (Firestore)

```
usuarios/{uid}        nome, email, perfil, matricula (perfil e matricula: so pelo console)
maquinas/{codigo}     nome, setor
chamados/{id}         maquinaId, maquinaNome, descricao, prioridade, status,
                      abertoPor, abertoPorNome, abertoEm,
                      area, habilidades,
                      tecnicoUid, tecnicoNome, assumidoEm, previsaoChegada,
                      fechadoEm, solucao,
                      assinaturaMatricula, assinadoEm
```

Status do chamado: `aberto`, `em_atendimento`, `encerrado`. Prioridade: `baixa`, `media`, `alta`.

## Engenharia de software

- Histórias de usuário com critérios de aceite: [`DOCS/historias-de-usuario.md`](DOCS/historias-de-usuario.md)
- Quadro do GitHub Projects: [BIP! no GitHub Projects](https://github.com/users/EduardoMosti/projects/2)
- Fluxo de trabalho (branch, pull request e revisão): [`CONTRIBUTING.md`](CONTRIBUTING.md)
- Checklist CORE: pasta `DOCS/`

## Entregáveis

| Item | Onde |
|------|------|
| Código e README | Este repositório |
| APK de debug | Aba Releases |
| Slides em PDF | `DOCS/` |
| Checklist CORE (Word) | `DOCS/` |
| Vídeo da demonstração | [Assistir no YouTube (link não listado)](https://youtu.be/tjteaR6XLqE) |
