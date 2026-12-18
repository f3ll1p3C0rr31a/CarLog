# Plano do CarLog

## Decisões

| Tema | Decisão | Por quê |
|---|---|---|
| Plataforma | Android nativo, Kotlin + Compose | Só Android; melhor integração com notificações e banco local |
| Dados | Room (SQLite) no celular, sem servidor | Uso pessoal, funciona offline, nada para manter no ar |
| Proteção dos dados | Backup automático em arquivo (.zip) numa pasta escolhida pelo usuário | Sem servidor, o celular é o único lugar dos dados |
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
| **Vehicle** | tipo (carro/moto), apelido, marca, modelo, ano de fabricação e ano modelo, placa, cor, RENAVAM, chassi, combustível, km na compra, observações |
| **OdometerReading** | veículo, data, km, origem (manual, abastecimento, serviço) |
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
- **Veículo**: km atual e três abas: Manutenção (planos e histórico), Combustível
  (consumo e abastecimentos) e Documentos (dados do CRLV, como RENAVAM e chassi, e os
  arquivos: contrato, CRLV, manual).
- **Formulários**: manutenção (com lista de peças e anexos), abastecimento, atualizar km, veículo.
- **Relatórios**: gasto por mês, por categoria e por veículo; custo por km; exportar CSV.
- **Configurações**: backup automático e manual, restaurar, importar e somar, lembretes.

## Estrutura do código

```
app/src/main/java/com/fellipecorreia/carlog/
├── data/        db (entidades, DAOs, migrações), repositórios
├── domain/      regras puras e testáveis: consumo, vencimentos, km/dia
├── ui/          theme, componentes e uma pasta por tela
├── work/        WorkManager: verificação de lembretes, backup automático
└── backup/      exportar e importar o .zip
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
- O backup automático grava `carlog-auto-AAAA-MM-DD.zip` uma vez por dia, só se
  algo mudou, e guarda os 10 mais recentes.
