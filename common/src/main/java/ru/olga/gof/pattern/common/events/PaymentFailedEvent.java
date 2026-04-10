package ru.olga.gof.pattern.common.events;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Событие: платёж не исполнен.
 * Публикуется Payment Service.
 *
 * ХОРЕОГРАФИЯ — компенсация без оркестратора:
 * Account Service слушает и самостоятельно делает кредит (возврат средств).
 * Notification Service слушает и уведомляет клиента об отказе.
 *
 * Никто не командует "сделай возврат" — Account Service реагирует на факт провала.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PaymentFailedEvent {

    private String transferId;
    private String customerId;
    private String fromAccountId;
    private BigDecimal amount;
    private String currency;
    private String reason;
    private Instant timestamp;
}
