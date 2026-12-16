package io.github.hirannor.hexadocs.adapter.messaging.eventbus.rabbit;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * Settings of the transactional outbox relay and its cleanup.
 */
@ConfigurationProperties(prefix = "messaging.outbox")
record OutboxConfigurationProperties(Relay relay, Backoff backoff, Cleanup cleanup) {

    OutboxConfigurationProperties {
        requireNonNull(relay, "relay");
        requireNonNull(backoff, "backoff");
        requireNonNull(cleanup, "cleanup");
    }

    record Relay(Duration pollInterval, int batchSize, Duration confirmTimeout) {
        Relay {
            requirePositive(pollInterval, "relay.poll-interval");
            requirePositive(confirmTimeout, "relay.confirm-timeout");

            if (batchSize < 1) {
                throw new IllegalArgumentException("messaging.outbox.relay.batch-size must be at least 1");
            }
        }
    }

    record Backoff(Duration initialDelay, double multiplier, Duration maxDelay) {
        Backoff {
            requirePositive(initialDelay, "backoff.initial-delay");
            requirePositive(maxDelay, "backoff.max-delay");

            if (multiplier < 1.0) {
                throw new IllegalArgumentException("messaging.outbox.backoff.multiplier must be at least 1.0");
            }

            if (maxDelay.compareTo(initialDelay) < 0) {
                throw new IllegalArgumentException(
                        "messaging.outbox.backoff.max-delay must not be shorter than the initial delay");
            }
        }

        /**
         * Returns the delay before the next attempt: {@code initialDelay * multiplier^(attempts - 1)}, capped at
         * {@code maxDelay}.
         *
         * @param attempts the number of failed attempts so far, at least 1
         */
        Duration delayAfter(final int attempts) {
            final double factor = Math.pow(multiplier, Math.max(0, attempts - 1));
            final double delayMillis = initialDelay.toMillis() * factor;

            if (Double.isInfinite(delayMillis) || delayMillis >= maxDelay.toMillis()) {
                return maxDelay;
            }

            return Duration.ofMillis((long) delayMillis);
        }
    }

    record Cleanup(Duration interval, Duration retention) {
        Cleanup {
            requirePositive(interval, "cleanup.interval");
            requirePositive(retention, "cleanup.retention");
        }
    }

    private static void requireNonNull(final Object value, final String name) {
        if (value == null) {
            throw new IllegalArgumentException("messaging.outbox." + name + " must be configured");
        }
    }

    private static void requirePositive(final Duration value, final String name) {
        if (value == null || value.isZero() || value.isNegative()) {
            throw new IllegalArgumentException("messaging.outbox." + name + " must be a positive duration");
        }
    }
}
