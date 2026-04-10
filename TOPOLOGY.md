# Топология системы

## Карта топиков и подписок

```
                    ┌──────────────────────────────────────────────┐
                    │               Apache Pulsar                  │
                    │                                              │
                    │  transfer-initiated  ──────────────────────► │──► Payment Service
                    │                      ──────────────────────► │──► Notification Service
                    │                                              │
                    │  payment-executed    ──────────────────────► │──► Notification Service
                    │                                              │
                    │  payment-failed      ──────────────────────► │──► Account Service ← КОМПЕНСАЦИЯ
                    │                      ──────────────────────► │──► Notification Service
                    │                                              │
                    │  transfer-compensated ─────────────────────► │──► Notification Service
                    └──────────────────────────────────────────────┘
         ▲                    ▲                    ▲                    ▲
         │                    │                    │                    │
  Account Service      Payment Service      Account Service      Account Service
  (публикует)          (публикует)          (публикует)          (публикует)
```

## Кто что публикует

| Сервис          | Публикует в топик       | Когда                              |
|-----------------|-------------------------|------------------------------------|
| Account Service | `transfer-initiated`    | после дебета счёта-источника       |
| Payment Service | `payment-executed`      | при успешном исполнении платежа    |
| Payment Service | `payment-failed`        | при отказе платёжного шлюза        |
| Account Service | `transfer-compensated`  | после кредита (возврата) средств   |

## Кто что слушает

| Сервис               | Подписан на              | Действие                                  |
|----------------------|--------------------------|-------------------------------------------|
| Payment Service      | `transfer-initiated`     | исполняет платёж                          |
| Account Service      | `payment-failed`         | делает кредит (возврат) → **компенсация** |
| Notification Service | `transfer-initiated`     | "Перевод принят"                          |
| Notification Service | `payment-executed`       | "Перевод выполнен"                        |
| Notification Service | `payment-failed`         | "Платёж отклонён, возвращаем средства"    |
| Notification Service | `transfer-compensated`   | "Средства возвращены"                     |

## Потоки данных

### Успешный сценарий (Happy Path)

```
Client
  │ POST /api/transfers
  ▼
Account Service
  │ дебетует ACC-001
  │ → transfer-initiated
  ├──────────────────► Payment Service
  │                      исполняет платёж
  │                      → payment-executed
  │                            │
  └──────────────────────────► Notification Service
     "Перевод принят"           "Перевод выполнен"
```

### Сценарий с компенсацией

```
Client
  │ POST /api/transfers
  ▼
Account Service
  │ дебетует ACC-001
  │ → transfer-initiated
  ├──────────────────► Payment Service
  │                      платёж отклонён
  │                      → payment-failed
  │◄─────────────────────────────────────
  │  Account Service слушает payment-failed
  │  кредитует ACC-001
  │  → transfer-compensated
  │
  └──────────────────────────► Notification Service
     "Перевод принят"           "Отклонён" + "Средства возвращены"
```

## Ключевое наблюдение

В оркестрации топология была видна в одном файле — `SagaOrchestrator.java`.
Здесь без этого документа понять кто реагирует на `payment-failed` невозможно
без чтения кода каждого сервиса.

**Это фундаментальный trade-off хореографии**: высокий decoupling ценой
сложности понимания общего flow.
