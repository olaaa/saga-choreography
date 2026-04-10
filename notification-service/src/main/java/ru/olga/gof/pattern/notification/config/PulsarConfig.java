package ru.olga.gof.pattern.notification.config;

import lombok.extern.slf4j.Slf4j;
import org.apache.pulsar.client.api.PulsarClient;
import org.apache.pulsar.client.api.PulsarClientException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.concurrent.TimeUnit;

@Slf4j
@Configuration
public class PulsarConfig {

    @Value("${pulsar.service-url:pulsar://localhost:6650}")
    private String serviceUrl;

    @Bean
    public PulsarClient pulsarClient() throws PulsarClientException {
        log.info("Initializing Pulsar client: {}", serviceUrl);
        return PulsarClient.builder()
                .serviceUrl(serviceUrl)
                .ioThreads(2)
                .listenerThreads(2)
                .operationTimeout(30, TimeUnit.SECONDS)
                .build();
    }
}
