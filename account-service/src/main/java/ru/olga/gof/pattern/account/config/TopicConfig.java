package ru.olga.gof.pattern.account.config;

/**
 * Топики Pulsar.
 *
 * ВАЖНО ДЛЯ ХОРЕОГРАФИИ:
 * Этот файл — единственное место где видна полная топология системы.
 * В оркестрации топология была понятна из кода SagaOrchestrator.
 * Здесь без TOPOLOGY.md понять кто что слушает невозможно.
 *
 * Топология подписок:
 *   transfer-initiated   → Payment Service, Notification Service
 *   payment-executed     → Notification Service
 *   payment-failed       → Account Service (КОМПЕНСАЦИЯ!), Notification Service
 *   transfer-compensated → Notification Service
 */
public final class TopicConfig {

    private TopicConfig() {}

    private static final String PREFIX = "persistent://public/default/";

    public static final String TRANSFER_INITIATED   = PREFIX + "transfer-initiated";
    public static final String PAYMENT_EXECUTED     = PREFIX + "payment-executed";
    public static final String PAYMENT_FAILED       = PREFIX + "payment-failed";
    public static final String TRANSFER_COMPENSATED = PREFIX + "transfer-compensated";

    public static final String ACCOUNT_SERVICE_SUB      = "account-service-sub";
    public static final String PAYMENT_SERVICE_SUB      = "payment-service-sub";
    public static final String NOTIFICATION_SERVICE_SUB = "notification-service-sub";
}
