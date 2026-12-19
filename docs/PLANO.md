# Plano do CarLog

## Decisões

| Tema | Decisão | Por quê |
|---|---|---|
| Plataforma | Android nativo, Kotlin + Compose | Só Android; melhor integração com notificações e banco local |
| Dados | Room (SQLite) no celular | Uso pessoal, funciona offline |
| Proteção dos dados | Nextcloud do próprio usuário, por WebDAV (v0.6.0): backup diário e cópia legível dos documentos. Backup em pasta do celular continua como opção | Se o celular se perder, os documentos estão no servidor dele; nada passa por Google ou outro terceiro |
| Backup do Android | Desligado (`allowBackup=false`, nada no backup em nuvem) | Documentos e CNH não vão para o Google |
| Distribuição | APK assinado → GitHub Release → Obtainium | Mesmo fluxo de outros apps pessoais; sem enviar APK à mão |
| Build | Local, nunca no CI | A chave de assinatura não sai da máquina |
| Injeção de dependência | Manual (um `AppContainer`) | Poucas classes; evita Hilt e o processamento de anotações dele |
| Veículos | Cadastrados e editados no app | Nada de veículo fixo no código |

## Modelo de dados

```
Vehicle ──┬── OdometerReading   (km ao longo do tempo)
          ├── ServiceRecord ──┬── PartItem   (manutenção e peças trocadas)
          │                   └── ServicePlanRef ──┐
          ├── MaintenancePlan ─────────────────────┘ (regras de lembrete)
          ├── FuelEntry         (abastecimentos)
          └── Attachment ── ServiceRecord?  (foto ou PDF; sem manutenção = documento do veículo)

DriverLicense   (CNH; de uma pessoa, não de um veículo)
```

| Entidade | Campos principais |
|---|---|
| **Vehicle** | tipo (carro/moto), apelido, marca, modelo, ano de fabricação e ano modelo, placa, cor, RENAVAM, chassi, combustível, km e data da compra, observações |
| **OdometerReading** | veículo, data, km, observação de onde veio (ex.: "Vistoria do DETRAN") |
| **ServiceRecord** | veículo, data, km, categoria, título, oficina, mão de obra, observações |
| **PartItem** | serviço, nome, marca, código, quantidade, preço unitário, posição (ex.: pneu traseiro) |
| **FuelEntry** | veículo, data, km, litros, preço/litro, total, combustível, tanque cheio, posto |
| **MaintenancePlan** | veículo, categoria, título, intervalo em km, intervalo em meses, antecedência do aviso |
| **ServicePlanRef** | quais planos cada manutenção cumpriu (uma troca de óleo pode cumprir "óleo" e "filtro de óleo") |
| **Attachment** | veículo, manutenção (opcional), arquivo em `filesDir/attachments` (`.jpg` ou `.pdf`), título, data |
| **DriverLicense** | titular, nº de registro, categoria, validade, um arquivo (PDF da CNH-e ou foto, na pasta dos anexos), observações |

Regras:

- **Km atual** = maior leitura entre todas as origens. Cada abastecimento e cada
  serviço também registra uma leitura, então o km se atualiza sozinho.
- **Km rodados** = km atual − km na compra; com a data da compra, também a média
  por mês. Leituras de antes da compra (do dono anterior) ficam no histórico,
  mas não contam nos relatórios: lá a própria compra é o primeiro ponto.
- **Consumo** = km rodados ÷ litros, calculado só entre dois abastecimentos de
  **tanque cheio** (somando os parciais do meio).
- **Próximo vencimento** = última manutenção marcada para o plano + intervalo, em km
  **ou** em meses, o que vier primeiro. Com a média de km/dia do histórico dá para
  prever a data em que o vencimento por km chega.
- **Dinheiro** em centavos (`Long`), nunca `Double`. **Datas** em `LocalDate`.
- Os planos vêm com valores padrão por tipo de veículo e são **editáveis**; o
  intervalo certo é o do manual de cada veículo.

## Telas

- **Garagem**: um cartão por veículo, com o km atual e o próximo item a vencer; embaixo,
  a seção Habilitação, com a validade de cada CNH. O aviso de CNH vem 60 dias antes.
- **Veículo**: km atual, km rodados desde a compra e três abas: Manutenção (planos e histórico), Combustível
  (consumo e abastecimentos) e Documentos (dados do CRLV, como RENAVAM e chassi, e os
  arquivos: contrato, CRLV, manual).
- **Formulários**: manutenção (com lista de peças e anexos), abastecimento, atualizar km, veículo.
- **Relatórios**: gasto por mês, por categoria e por veículo; custo por km; exportar CSV.
- **Configurações**: servidor (Nextcloud), backup automático em pasta e manual, restaurar, importar e somar, lembretes.

## Estrutura do código

```
app/src/main/java/com/fellipecorreia/carlog/
├── data/        db (entidades, DAOs, migrações), repositórios
├── domain/      regras puras e testáveis: consumo, vencimentos, km/dia
├── ui/          theme, componentes e uma pasta por tela
├── work/        WorkManager: verificação de lembretes, backup automático, sincronia
├── backup/      exportar e importar o .zip
└── server/      WebDAV, sincronia com o Nextcloud e a cópia legível dos documentos
```

O schema do Room é exportado para `app/schemas/` e versionado: depois que houver
dados reais no celular, **toda mudança de schema precisa de migração**.

## Etapas

| # | Entrega | Estado |
|---|---|---|
| 1 | Projeto, chave, script de release, v0.1.0 instalada pelo Obtainium | feito (v0.1.0) |
| 2 | Veículos (cadastro e edição), manutenções com peças, km, histórico, planos com próximo vencimento, **backup e restauração manuais** | feito (v0.2.0) |
| 3 | Notificações dos planos e backup automático (WorkManager) | feito (v0.3.0) |
| 4 | Abastecimentos e consumo | feito (v0.3.0) |
| 5 | Fotos de notas e recibos, documentos do veículo (foto ou PDF) | feito (v0.3.0) |
| 6 | Relatórios e gráficos, exportação para planilha (CSV) | feito (v0.3.0) |
| 7 | Dados do documento no veículo: ano modelo, cor, RENAVAM, chassi (banco 3, backup formato 4) | feito (v0.4.0) |
| 8 | Habilitação (CNH): cadastro, arquivo e aviso de validade (banco 4, backup formato 5) | feito (v0.5.0) |
| 9 | Nextcloud (backup, cópia legível dos documentos, entrada de pacotes); data da compra e km rodados; observação na leitura de km; backup do Android desligado (banco 5, backup formato 6) | feito (v0.6.0) |

O backup entra na etapa 2, junto com o primeiro dado real, e não no fim.

## Backup e importação

- O arquivo é um `.zip` com `carlog.json` (as entidades) e `attachments/`. Os
  backups da v0.2.x, só JSON, continuam sendo aceitos.
- **Restaurar** troca tudo pelo que está no arquivo. **Importar e somar**
  acrescenta: veículo igual (placa, ou marca e modelo) é reaproveitado e só
  ganha os campos vazios; registro igual é pulado. CNH igual (nº de registro, ou
  titular) também só ganha o que está vazio, a não ser que a do arquivo tenha
  validade mais longa: aí é uma renovação, e validade, categoria e arquivo
  passam a ser os dela. É por ele que entram dados
  preparados fora do celular (ex.: documentos escaneados), sem passar pelo
  repositório público.
- O backup automático em pasta grava `carlog-auto-AAAA-MM-DD.zip` uma vez por
  dia, só se algo mudou, e guarda os 10 mais recentes.

## Servidor (Nextcloud)

O app fala WebDAV com o Nextcloud do usuário, numa pasta escolhida por ele
(`CarLog`, se não escolher). Sem HTTPS, só aceita endereço da rede de casa ou
do Tailscale. Uma vez por dia (e no botão "Sincronizar agora"), nesta ordem:

1. **Entrada/** — cada `.zip` no formato do backup entra pelo "Importar e
   somar" e vai para **Importados/**. É por aqui que chegam os pacotes com dado
   pessoal preparados fora do celular.
2. **Backups/** — `carlog-AAAA-MM-DD.zip`, se algo mudou. Ficam os 10 mais
   novos e o mais novo de cada um dos 12 últimos meses: um celular novo, ainda
   vazio, não apaga o histórico. "Restaurar do servidor" lista e restaura.
3. **Documentos/** — cada anexo como arquivo comum, com nome legível
   (`<veículo>/<título>.pdf`, `<veículo>/Manutenções/<data> <título>.jpg`,
   `Habilitação/CNH <titular>.pdf`), e um `Dados do veículo.txt` com placa,
   RENAVAM e chassi. O app só apaga dali o que ele mesmo enviou, então uma
   instalação nova não apaga a cópia anterior.

Servidor fora de alcance (fora de casa, Tailscale desligado) não é erro: o
trabalho tenta de novo mais tarde e só avisa depois de 3 dias sem conseguir.
