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
          └── FuelEntry         (abastecimentos — etapa 4)
Attachment → qualquer registro (fotos — etapa 5)
```

| Entidade | Campos principais |
|---|---|
| **Vehicle** | tipo (carro/moto), apelido, marca, modelo, ano, placa, combustível, km na compra, observações |
| **OdometerReading** | veículo, data, km, origem (manual, abastecimento, serviço) |
| **ServiceRecord** | veículo, data, km, categoria, título, oficina, mão de obra, observações |
| **PartItem** | serviço, nome, marca, código, quantidade, preço unitário, posição (ex.: pneu traseiro) |
| **FuelEntry** | veículo, data, km, litros, preço/litro, total, combustível, tanque cheio, posto |
| **MaintenancePlan** | veículo, categoria, título, intervalo em km, intervalo em meses, antecedência do aviso |
| **ServicePlanRef** | quais planos cada manutenção cumpriu (uma troca de óleo pode cumprir "óleo" e "filtro de óleo") |
| **Attachment** | dono (tipo + id), arquivo no armazenamento interno, data |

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

- **Garagem**: um cartão por veículo, com o km atual e o próximo item a vencer.
- **Veículo**: abas Histórico, Lembretes, Abastecimentos e Gastos.
- **Formulários**: manutenção (com lista de peças e fotos), abastecimento, atualizar km, veículo.
- **Relatórios**: gasto por mês, por categoria e por veículo; custo por km; consumo médio.
- **Configurações**: backup e restauração, exportar para CSV, planos padrão.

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
| 3 | Notificações dos planos e backup automático (WorkManager) | |
| 4 | Abastecimentos e consumo | |
| 5 | Fotos de notas e recibos | |
| 6 | Relatórios e gráficos | |

O backup entra na etapa 2, junto com o primeiro dado real, e não no fim.
