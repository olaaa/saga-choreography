package ru.olga.gof.pattern.payment;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Payment Service — исполнение переводов.
 *
 * РОЛЬ В ХОРЕОГРАФИИ:
 * Слушает ТОЛЬКО transfer-initiated.
 * Публикует payment-executed или payment-failed.
 * Не знает ни об Account Service, ни о Notification Service.
 *
 * DECOUPLING В ДЕЙСТВИИ:
 * Если добавится AntiFraudService который тоже слушает transfer-initiated —
 * Payment Service не изменится вообще.
 */
@SpringBootApplication
public class PaymentServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(PaymentServiceApplication.class, args);
    }
}
