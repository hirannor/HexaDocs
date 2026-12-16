package io.github.hirannor.hexadocs.adapter.messaging.eventbus.rabbit;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(value = "messaging.rabbit")
public class RabbitMqConfigurationProperties {
    private String exchange;
    private String queue;
    private Retry retry;
    private DeadLetter deadLetter;

    public RabbitMqConfigurationProperties() {
        this.retry = new Retry();
        this.deadLetter = new DeadLetter();
    }

    public String getExchange() {
        return exchange;
    }

    public void setExchange(final String exchange) {
        this.exchange = exchange;
    }

    public String getQueueName() {
        return queue;
    }

    public void setQueue(final String queue) {
        this.queue = queue;
    }

    public Retry getRetry() {
        return retry;
    }

    public void setRetry(Retry retry) {
        this.retry = retry;
    }

    public DeadLetter getDeadLetter() {
        return deadLetter;
    }

    public void setDeadLetter(final DeadLetter deadLetter) {
        this.deadLetter = deadLetter;
    }

    public static class Retry {
        private int maxAttempts;

        public int getMaxAttempts() {
            return maxAttempts;
        }

        public void setMaxAttempts(int maxAttempts) {
            this.maxAttempts = maxAttempts;
        }
    }

    /**
     * Names of the dead-letter exchange and queue that keep messages the listener cannot process.
     */
    public static class DeadLetter {
        private String exchange;
        private String queue;

        public String getExchange() {
            return exchange;
        }

        public void setExchange(final String exchange) {
            this.exchange = exchange;
        }

        public String getQueueName() {
            return queue;
        }

        public void setQueue(final String queue) {
            this.queue = queue;
        }
    }
}
