package ru.olga.gof.pattern.payment.service;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.pulsar.client.api.*;
import org.springframework.stereotype.Service;
import ru.olga.gof.pattern.common.events.PaymentExecutedEvent;
import ru.olga.gof.pattern.common.events.PaymentFailedEvent;
import ru.olga.gof.pattern.common.events.TransferInitiatedEvent;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

/**
 * Payment Service — исполнение переводов.
 *
 * ХОРЕОГРАФИЯ: сервис подписан только на transfer-initiated.
 * Не знает об Account Service или Notification Service.
 * Публикует payment-executed или payment-failed — и на этом его роль заканчивается.
 *
 * КТО РЕАГИРУЕТ НА СОБЫТИЯ ЭТОГО СЕРВИСА:
 *   payment-executed  → Notification Service
 *   payment-failed    → Account Service (компенсация), Notification Service
 *
 * Payment Service не знает об этих подписчиках и не должен знать.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PaymentProcessor {

    private static final String PREFIX = "persistent://public/default/";
    private static final String SUB    = "payment-service-sub";

    private final PulsarClient pulsarClient;

    private final Set<String> processedTransfers = ConcurrentHashMap.newKeySet();

    private Producer<PaymentExecutedEvent> paymentExecutedProducer;
    private Producer<PaymentFailedEvent>   paymentFailedProducer;
    private Consumer<TransferInitiatedEvent> transferInitiatedConsumer;

    @PostConstruct
    public void init() throws PulsarClientException {
        log.info("Initializing Payment Service");

        paymentExecutedProducer = pulsarClient.newProducer(Schema.JSON(PaymentExecutedEvent.class))
                .topic(PREFIX + "payment-executed")
                .producerName("payment-executed-producer")
                .enableBatching(false)
                .sendTimeout(10, TimeUnit.SECONDS)
                .create();

        paymentFailedProducer = pulsarClient.newProducer(Schema.JSON(PaymentFailedEvent.class))
                .topic(PREFIX + "payment-failed")
                .producerName("payment-failed-producer")
                .enableBatching(false)
                .sendTimeout(10, TimeUnit.SECONDS)
                .create();

        transferInitiatedConsumer = pulsarClient.newConsumer(Schema.JSON(TransferInitiatedEvent.class))
                .topic(PREFIX + "transfer-initiated")
                .subscriptionName(SUB)
                .subscriptionType(SubscriptionType.Shared)
                .subscriptionInitialPosition(SubscriptionInitialPosition.Earliest)
                .ackTimeout(30, TimeUnit.SECONDS)
                .negativeAckRedeliveryDelay(5, TimeUnit.SECONDS)
                .subscribe();

        startConsumer();
        log.info("✅ Payment Service initialized");
    }

    private void startConsumer() {
        Thread.ofVirtual().name("payment-transfer-initiated-consumer").start(() -> {
            while (!Thread.currentThread().isInterrupted()) {
                try {
                    Message<TransferInitiatedEvent> message = transferInitiatedConsumer.receive();
                    handleTransferInitiated(message);
                } catch (Exception e) {
                    log.error("Error in transfer-initiated consumer", e);
                }
            }
        });
    }

    private void handleTransferInitiated(Message<TransferInitiatedEvent> message) {
        try {
            TransferInitiatedEvent event = message.getValue();

            log.info("📨 TransferInitiatedEvent received: transferId={}, amount={} {}",
                    event.getTransferId(), event.getAmount(), event.getCurrency());

            // Идемпотентность
            if (processedTransfers.contains(event.getTransferId())) {
                log.warn("⚠️ Transfer already processed: {}", event.getTransferId());
                transferInitiatedConsumer.acknowledge(message);
                return;
            }

            boolean success = executePayment(event);

            if (success) {
                processedTransfers.add(event.getTransferId());

                PaymentExecutedEvent executed = PaymentExecutedEvent.builder()
                        .transferId(event.getTransferId())
                        .paymentId("PAY-" + UUID.randomUUID())
                        .customerId(event.getCustomerId())
                        .amount(event.getAmount())
                        .currency(event.getCurrency())
                        .fromAccountId(event.getFromAccountId())
                        .toAccountId(event.getToAccountId())
                        .timestamp(Instant.now())
                        .build();

                paymentExecutedProducer.newMessage()
                        .key(event.getTransferId())
                        .value(executed)
                        .send();

                log.info("✅ Payment executed: transferId={}, paymentId={}",
                        event.getTransferId(), executed.getPaymentId());
            } else {
                // Публикуем провал — Account Service сам решит что делать
                PaymentFailedEvent failed = PaymentFailedEvent.builder()
                        .transferId(event.getTransferId())
                        .customerId(event.getCustomerId())
                        .fromAccountId(event.getFromAccountId())
                        .amount(event.getAmount())
                        .currency(event.getCurrency())
                        .reason("External payment gateway rejected the transaction")
                        .timestamp(Instant.now())
                        .build();

                paymentFailedProducer.newMessage()
                        .key(event.getTransferId())
                        .value(failed)
                        .send();

                log.warn("❌ Payment failed: transferId={}", event.getTransferId());
            }

            transferInitiatedConsumer.acknowledge(message);

        } catch (Exception e) {
            log.error("Error handling TransferInitiatedEvent", e);
            transferInitiatedConsumer.negativeAcknowledge(message);
        }
    }

    /**
     * Симуляция внешнего платёжного шлюза.
     * 85% успех — достаточно для демонстрации обоих сценариев.
     */
    private boolean executePayment(TransferInitiatedEvent event) {
        try {
            Thread.sleep(150);
            return Math.random() > 0.15;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    @PreDestroy
    public void cleanup() {
        log.info("Closing Payment Service resources");
        closeQuietly(paymentExecutedProducer);
        closeQuietly(paymentFailedProducer);
        closeQuietly(transferInitiatedConsumer);
    }

    private void closeQuietly(AutoCloseable c) {
        try { if (c != null) c.close(); } catch (Exception e) { log.warn("Error closing resource", e); }
    }
}
