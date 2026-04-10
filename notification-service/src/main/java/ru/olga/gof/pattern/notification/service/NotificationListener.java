package ru.olga.gof.pattern.notification.service;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.pulsar.client.api.*;
import org.springframework.stereotype.Service;
import ru.olga.gof.pattern.common.events.PaymentExecutedEvent;
import ru.olga.gof.pattern.common.events.PaymentFailedEvent;
import ru.olga.gof.pattern.common.events.TransferCompensatedEvent;
import ru.olga.gof.pattern.common.events.TransferInitiatedEvent;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

/**
 * Слушает все события переводов и формирует уведомления клиенту.
 *
 * DECOUPLING В ДЕЙСТВИИ:
 * Этот класс знает о событиях из common-модуля,
 * но ни Account Service, ни Payment Service не знают об этом классе.
 * Добавление сервиса — нулевое влияние на остальные сервисы.
 *
 * ИДЕМПОТЕНТНОСТЬ:
 * Ключ: transferId + "#" + тип события
 * Один set на все четыре топика — чтобы одно событие не дало два уведомления.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class NotificationListener {

    private static final String PREFIX = "persistent://public/default/";
    private static final String SUB    = "notification-service-sub";

    private final PulsarClient pulsarClient;

    // Ключ: transferId + "#" + eventType
    private final Set<String> processedEvents = ConcurrentHashMap.newKeySet();

    private Consumer<TransferInitiatedEvent>   transferInitiatedConsumer;
    private Consumer<PaymentExecutedEvent>     paymentExecutedConsumer;
    private Consumer<PaymentFailedEvent>       paymentFailedConsumer;
    private Consumer<TransferCompensatedEvent> transferCompensatedConsumer;

    @PostConstruct
    public void init() throws PulsarClientException {
        log.info("Initializing Notification Service — subscribing to all transfer events");

        transferInitiatedConsumer = pulsarClient.newConsumer(Schema.JSON(TransferInitiatedEvent.class))
                .topic(PREFIX + "transfer-initiated")
                .subscriptionName(SUB)
                .subscriptionType(SubscriptionType.Shared)
                .subscriptionInitialPosition(SubscriptionInitialPosition.Earliest)
                .ackTimeout(30, TimeUnit.SECONDS)
                .negativeAckRedeliveryDelay(5, TimeUnit.SECONDS)
                .subscribe();

        paymentExecutedConsumer = pulsarClient.newConsumer(Schema.JSON(PaymentExecutedEvent.class))
                .topic(PREFIX + "payment-executed")
                .subscriptionName(SUB)
                .subscriptionType(SubscriptionType.Shared)
                .subscriptionInitialPosition(SubscriptionInitialPosition.Earliest)
                .ackTimeout(30, TimeUnit.SECONDS)
                .negativeAckRedeliveryDelay(5, TimeUnit.SECONDS)
                .subscribe();

        paymentFailedConsumer = pulsarClient.newConsumer(Schema.JSON(PaymentFailedEvent.class))
                .topic(PREFIX + "payment-failed")
                .subscriptionName(SUB)
                .subscriptionType(SubscriptionType.Shared)
                .subscriptionInitialPosition(SubscriptionInitialPosition.Earliest)
                .ackTimeout(30, TimeUnit.SECONDS)
                .negativeAckRedeliveryDelay(5, TimeUnit.SECONDS)
                .subscribe();

        transferCompensatedConsumer = pulsarClient.newConsumer(Schema.JSON(TransferCompensatedEvent.class))
                .topic(PREFIX + "transfer-compensated")
                .subscriptionName(SUB)
                .subscriptionType(SubscriptionType.Shared)
                .subscriptionInitialPosition(SubscriptionInitialPosition.Earliest)
                .ackTimeout(30, TimeUnit.SECONDS)
                .negativeAckRedeliveryDelay(5, TimeUnit.SECONDS)
                .subscribe();

        startConsumer(transferInitiatedConsumer,   this::onTransferInitiated,   "notif-initiated");
        startConsumer(paymentExecutedConsumer,     this::onPaymentExecuted,     "notif-executed");
        startConsumer(paymentFailedConsumer,       this::onPaymentFailed,       "notif-failed");
        startConsumer(transferCompensatedConsumer, this::onTransferCompensated, "notif-compensated");

        log.info("✅ Notification Service initialized — listening to 4 topics");
    }

    private <T> void startConsumer(Consumer<T> consumer, MessageHandler<T> handler, String threadName) {
        Thread.ofVirtual().name(threadName).start(() -> {
            while (!Thread.currentThread().isInterrupted()) {
                try {
                    Message<T> message = consumer.receive();
                    try {
                        handler.handle(message);
                        consumer.acknowledge(message);
                    } catch (Exception e) {
                        log.error("Error processing message in {}", threadName, e);
                        consumer.negativeAcknowledge(message);
                    }
                } catch (Exception e) {
                    log.error("Error receiving message in {}", threadName, e);
                }
            }
        });
    }

    private void onTransferInitiated(Message<TransferInitiatedEvent> message) {
        TransferInitiatedEvent event = message.getValue();
        if (processedEvents.add(event.getTransferId() + "#INITIATED")) {
            sendNotification(event.getCustomerId(),
                    "🔄 Перевод принят: " + event.getAmount() + " " + event.getCurrency()
                    + " со счёта " + event.getFromAccountId()
                    + " на счёт " + event.getToAccountId()
                    + " [transferId=" + event.getTransferId() + "]");
        }
    }

    private void onPaymentExecuted(Message<PaymentExecutedEvent> message) {
        PaymentExecutedEvent event = message.getValue();
        if (processedEvents.add(event.getTransferId() + "#EXECUTED")) {
            sendNotification(event.getCustomerId(),
                    "✅ Перевод выполнен: " + event.getAmount() + " " + event.getCurrency()
                    + " → счёт " + event.getToAccountId()
                    + " [transferId=" + event.getTransferId() + "]");
        }
    }

    private void onPaymentFailed(Message<PaymentFailedEvent> message) {
        PaymentFailedEvent event = message.getValue();
        if (processedEvents.add(event.getTransferId() + "#FAILED")) {
            sendNotification(event.getCustomerId(),
                    "❌ Платёж отклонён: " + event.getReason()
                    + ". Возвращаем " + event.getAmount() + " " + event.getCurrency()
                    + " на счёт " + event.getFromAccountId()
                    + " [transferId=" + event.getTransferId() + "]");
        }
    }

    private void onTransferCompensated(Message<TransferCompensatedEvent> message) {
        TransferCompensatedEvent event = message.getValue();
        if (processedEvents.add(event.getTransferId() + "#COMPENSATED")) {
            sendNotification(event.getCustomerId(),
                    "↩️ Средства возвращены: " + event.getAmount() + " " + event.getCurrency()
                    + " на счёт " + event.getFromAccountId()
                    + " [transferId=" + event.getTransferId() + "]");
        }
    }

    /**
     * Mock-отправка уведомления.
     * В production: SMS, push, email через внешний gateway.
     */
    private void sendNotification(String customerId, String text) {
        log.info("📬 NOTIFICATION → customer={}: {}", customerId, text);
    }

    @PreDestroy
    public void cleanup() {
        log.info("Closing Notification Service resources");
        closeQuietly(transferInitiatedConsumer);
        closeQuietly(paymentExecutedConsumer);
        closeQuietly(paymentFailedConsumer);
        closeQuietly(transferCompensatedConsumer);
    }

    private void closeQuietly(AutoCloseable c) {
        try { if (c != null) c.close(); } catch (Exception e) { log.warn("Error closing resource", e); }
    }

    @FunctionalInterface
    interface MessageHandler<T> {
        void handle(Message<T> message) throws Exception;
    }
}
