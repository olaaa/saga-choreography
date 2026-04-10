package ru.olga.gof.pattern.account;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Account Service — управление счетами и инициирование переводов.
 *
 * РОЛЬ В ХОРЕОГРАФИИ:
 * 1. Принимает REST-запрос на перевод
 * 2. Дебетует счёт-источник
 * 3. Публикует TransferInitiatedEvent — и не знает кто его слушает
 * 4. Самостоятельно подписан на PaymentFailedEvent
 * 5. При получении PaymentFailedEvent — кредитует счёт и публикует TransferCompensatedEvent
 *
 * КЛЮЧЕВОЕ ОТЛИЧИЕ ОТ ОРКЕСТРАЦИИ:
 * Нет SagaOrchestrator который говорит "сделай возврат".
 * Account Service сам реагирует на факт провала — это и есть хореография.
 */
@SpringBootApplication
public class AccountServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(AccountServiceApplication.class, args);
    }
}
