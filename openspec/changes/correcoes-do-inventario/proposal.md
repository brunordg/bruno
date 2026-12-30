## Why

O inventário do repositório apontou perda de credenciais e de edições na regeneração, colisão de nomes de arquivo, escrita fora da pasta de saída, falta de escape no `.bru` e no `bruno.json`, falhas de scanner e documentação defasada.

## What Changes

1. Dados: ambientes mesclados; Add-only não toca em `collection.bru`/`bruno.json`; Overwrite apaga só o que o plugin gerou (registro `.bruno-generator`); sufixo apenas em colisão; `vars:secret`; escapes; nomes seguros; recusa de symlink; preview com "alterado".
2. Geração: multipart, listas, valores dinâmicos, validações, herança/interfaces, constantes, sem corpo falso.
3. Interface: textos no bundle, validações, erros, atalho, diff em background, cancelamento, smart mode, acessibilidade, ícone escuro.
4. Testes e documentação.

Fora de escopo: auth por endpoint, anotações Jackson de classe, anotações novas de Bean Validation, `@SortDefault`, `@PageableDefault(n)`, CI, verificação de dependências, versão do estado persistido.
