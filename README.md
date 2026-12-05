# Server Core (Pixelmon 1.16.5 / Forge 36.2.x)

Mod Forge somente de servidor. Etapas implementadas: 1 (infraestrutura) e 2 (economia).

Comandos: /saldo, /pagar <jogador> <valor>, /topdinheiro,
/admin economia dar|remover|definir|ver <jogador> [valor], /admin recarregar, /admin modulos.

Arquivos gerados no servidor:
- config/servercore/config.json    (modulos on/off, moeda, saldo inicial, taxa de /pagar)
- config/servercore/messages.json  (todas as mensagens, cores com &)
- servercore/economy.json          (saldos - persistente; economy.json.bak = backup)
- servercore/logs/acoes.log        (registro de acoes)

Build: veja as instrucoes no chat (GitHub Actions) ou rode `gradle build` com JDK 8.
O .jar fica em build/libs/servercore-0.1.0.jar
