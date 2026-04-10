# Saga Choreography Demo

Учебный проект, демонстрирующий **Saga Choreography** на примере банковских переводов.
Сравнительный проект к [saga-orchestration](../saga-orchestration/).

## Стек

| Компонент      | Версия  |
|----------------|---------|
| Java           | 25      |
| Spring Boot    | 4.0.5   |
| Apache Pulsar  | 4.2.0   |
| Lombok         | 1.18.44 |

## Что демонстрирует проект

| Тезис                                          | Где смотреть                                  |
|------------------------------------------------|-----------------------------------------------|
| Decoupling — добавить сервис без изменений     | `notification-service` — нулевое влияние      |
| Компенсация без оркестратора                   | `AccountService.handlePaymentFailed()`        |
| Сложность понимания flow                       | Попробуй понять топологию без `TOPOLOGY.md`   |
| Риск цикличности                               | Комментарий в `AccountService` — раздельные sets |

## Модули

| Модуль                 | Порт | Роль                                                    |
|------------------------|------|---------------------------------------------------------|
| `common`               | —    | Только события (TransferInitiated, PaymentExecuted, ...) |
| `account-service`      | 8081 | Дебет/кредит счёта, инициирование переводов             |
| `payment-service`      | 8082 | Исполнение платежей через внешний шлюз                  |
| `notification-service` | 8083 | Уведомления клиента — добавлен без изменений в других   |

Полная карта подписок → [TOPOLOGY.md](TOPOLOGY.md)
Архитектурные решения и сравнение с оркестрацией → [ARCHITECTURE.md](ARCHITECTURE.md)

## Быстрый старт

### 1. Запустить Pulsar

```bash
docker compose up pulsar -d
docker compose logs -f pulsar | grep "messaging service is ready"
```

### 2. Собрать

```bash
mvn clean install -DskipTests
```

### 3. Запустить сервисы (в разных терминалах)

```bash
java -jar account-service/target/account-service-1.0-SNAPSHOT.jar
java -jar payment-service/target/payment-service-1.0-SNAPSHOT.jar
java -jar notification-service/target/notification-service-1.0-SNAPSHOT.jar
```

### 4. Тестировать

HTTP-запросы в папке `api/` — открывай в IntelliJ IDEA и запускай кнопкой ▶.

**Успешный перевод** → `api/transfer-success.http`

```http
POST http://localhost:8081/api/transfers
Content-Type: application/json

{
  "customerId": "CUST-001",
  "fromAccountId": "ACC-001",
  "toAccountId": "ACC-002",
  "amount": 1000.00,
  "currency": "RUB"
}
```

**Компенсация** → `api/transfer-compensation.http`

Два сценария:
- Недостаточно средств — ACC-003 (баланс 1000) запрашивает 9999, отклоняется сразу
- Payment Service отказывает (15% вероятность) — счёт дебетуется, затем компенсируется

**Проверить балансы:**

```http
GET http://localhost:8081/api/accounts/balances
```

### 5. Что смотреть в логах

Удобнее всего следить за `notification-service` — он агрегирует все события:

```
📬 NOTIFICATION → customer=CUST-001: 🔄 Перевод принят: 1000.00 RUB ...
📬 NOTIFICATION → customer=CUST-001: ✅ Перевод выполнен: 1000.00 RUB ...
```

При компенсации:
```
📬 NOTIFICATION → customer=CUST-001: ❌ Платёж отклонён ...
📬 NOTIFICATION → customer=CUST-001: ↩️ Средства возвращены ...
```

## Инициальные балансы

| Счёт    | Баланс       |
|---------|--------------|
| ACC-001 | 50 000,00 ₽  |
| ACC-002 | 10 000,00 ₽  |
| ACC-003 | 1 000,00 ₽   |

> Payment Service симулирует внешний шлюз: 85% успех, 15% отказ.
> Если перевод провалился по вине шлюза — запусти ещё раз.

## Вопросы на собеседовании

**Senior:**
Где в этом проекте живёт компенсирующая логика?
Почему это сложнее, чем в оркестрации?

**Lead/Principal:**
Как добавить AntiFraudService, который должен проверять каждый перевод
до исполнения платежа? Что изменится в Payment Service? В Account Service?
