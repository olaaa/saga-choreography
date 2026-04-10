package ru.olga.gof.pattern.notification;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Notification Service — уведомления клиента о статусе перевода.
 *
 * ДЕМОНСТРАЦИЯ DECOUPLING В ХОРЕОГРАФИИ:
 * Этот сервис добавлен в систему без единого изменения
 * в Account Service или Payment Service.
 * Они не знают о его существовании.
 *
 * Сервис просто подписывается на все интересующие его события:
 *   transfer-initiated   → "Ваш перевод принят в обработку"
 *   payment-executed     → "Перевод выполнен успешно"
 *   payment-failed       → "Платёж отклонён, возвращаем средства"
 *   transfer-compensated → "Средства возвращены на ваш счёт"
 *
 * В оркестрации добавление такого сервиса потребовало бы изменения
 * SagaOrchestrator — добавления новых команд и шагов.
 * Здесь — только новый Maven-модуль с подпиской на топики.
 */
@SpringBootApplication
public class NotificationServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(NotificationServiceApplication.class, args);
    }
}
