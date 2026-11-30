# Data de nascimento e CPF no cadastro de perfil

Status: decisões aprovadas na conversa de 2026-11-11; implementação não iniciada.

## Intenção

O cadastro de perfil hoje tem nome, e-mail e telefone. Ele passa a ter também **data de nascimento** e **CPF**.

## Decisões da conversa

- Os dois campos são **opcionais**. Perfis que já existem continuam válidos e podem ser salvos sem preencher.
- O CPF **não precisa ser único** no escritório. Só a regra oficial dos dígitos é conferida.
- Os dois dados aparecem no formulário de cadastro e edição e na **página do perfil**, junto do e-mail e do telefone, só para as arquitetas. Não aparecem na tabela de perfis nem para o perfil logado.
- A data é digitada como **texto com máscara dd/mm/aaaa**, como o telefone. A data não pode ser futura.

## Comportamento

- Formulário do perfil: uma linha nova com "Data de nascimento (opcional)" e "CPF (opcional)". Nos dois a pessoa digita só números e a máscara põe a pontuação (`25/03/1985`, `529.982.247-25`).
- Apagar um dos campos na edição limpa o dado gravado.
- Página do perfil: "Nascimento: 25/03/1985" e "CPF: 529.982.247-25", cada um só quando preenchido.

## Regras

- CPF: 11 dígitos, aceita pontuação, dígitos verificadores pela regra oficial, sequências repetidas (`111.111.111-11`) recusadas, guardado só com dígitos. CNPJ não é aceito neste campo. Mensagem: "Digite um CPF válido."
- Data de nascimento: data real do calendário (31/02 é recusada), de 01/01/1900 até hoje no fuso America/Sao_Paulo. Mensagem: "Digite uma data de nascimento válida, como 25/03/1985."
- Mensagens iguais na UI (`ui/nextjs/lib/validation.js`) e na API (`ErrorMessages.java`).
- CPF e data de nascimento são dados pessoais: nunca em logs, nunca nas respostas para a conta `CLIENT` (`/api/client/**`).

## Contrato da API (aprovado com este documento)

- `POST /api/clients` e `PUT /api/clients/{id}` aceitam `birthDate` (`yyyy-mm-dd` ou `null`) e `cpf` (texto ou `null`).
- A resposta de criar/editar e `GET /api/clients/{id}` devolvem `birthDate` e `cpf` (`null` quando vazios). `GET /api/clients` (tabela) não muda.
- Data em formato inválido no JSON responde 400 "Revise os dados enviados.", como qualquer JSON inválido hoje.

## Minhas decisões (para conferir)

- Limite inferior 01/01/1900, para pegar erro de digitação como "0198".
- Uma só mensagem para data impossível, futura ou anterior a 1900.
- A API confere o intervalo da data no serviço, com o `Clock` injetado. Por isso esse erro só aparece depois que os outros campos passam na validação. A UI confere tudo junto antes de enviar.
- Ordem de deploy: API (com a migração) antes da UI.

## Fora do escopo

- CPF único, busca ou filtro por CPF, idade calculada, CNPJ no perfil.
- Os campos no convite, na tela do perfil logado ou na tabela de perfis.
- `ui/html/`.
