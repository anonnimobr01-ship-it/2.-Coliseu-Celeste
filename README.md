# Coliseu Celeste 1.4.0 (candidato a testes)
Paper 26.3 / Java 25. Compile com mvn --batch-mode clean package.
Mantenha plugins/ColiseuCeleste/config.yml e as cinco arenas. Não instale dois JARs.
Antes de instalar: backup integral do servidor; teste em cópia isolada. Não ativar em produção até validar recuperação, crash e integração com plugins de túmulos, inventários e itens personalizados.
## Jogadores
/duel Nick → arena → /duelaccept → itens próprios ou catálogo → kit → contagem. /duel sair desiste; /duelcancel cancela.
## Administração
Permissão coliseu.kits.admin (OP por padrão). /arenakit admin, criar <id>, editar <id>, salvar <id>, excluir <id>, lista, ativar <id>, desativar <id>, nome <id> <texto>, descricao <id> <texto>, icone <id> <material>, backups, recuperar <nick>, reload.
GUI editor: selecione item no próprio inventário, clique no slot da GUI para copiar, clique direito para remover; slots 36-39 armaduras (botas a capacete), 40 mão secundária. Salve no botão verde. Itens perigosos para a integridade do inventário (containers, blocos, baldes etc.) não são aceitos no catálogo. Use equipamentos já encantados para copiar. Kits novos começam desativados.
## Dados
kits.yml e duel-inventories/<uuid>.yml. Não exclua backups pendentes. A restauração substitui o inventário, não soma itens. Efeitos anteriores têm sua duração pausada. saveData não constitui garantia de fsync do armazenamento do host; testar interrupção abrupta antes de publicar.
## Testes manuais pendentes
Dois jogadores com inventários distintos e itens nomeados, modos próprios e todos os kits, morte, desistência, desconexão, parada e crash, tentativa de descarte/coleta/baú/crafting/comandos, seleção cancelada/expirada, duelos simultâneos, permissões, falha de gravação e teleporte. Testar também Geyser, GravesX e ExecutableItems. Não considerar build Maven equivalente a teste funcional.
