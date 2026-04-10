package ru.olga.gof.pattern.common.events;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Событие: платёж исполнен успешно.
 * Публикуется Payment Service.
 *
 * Слушает: Notification Service ("Перевод выполнен").
 * НЕ слушает: Account Service — перевод уже завершён, откатывать нечего.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PaymentExecutedEvent {

    private String transferId;
    private String paymentId;
    private String customerId;
    private BigDecimal amount;
    private String currency;
    private String fromAccountId;
    private String toAccountId;
    private Instant timestamp;
}
