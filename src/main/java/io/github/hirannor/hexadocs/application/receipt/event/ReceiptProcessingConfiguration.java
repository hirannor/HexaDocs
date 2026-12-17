package io.github.hirannor.hexadocs.application.receipt.event;

import io.github.hirannor.hexadocs.domain.receipt.ReceiptValidator;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

@Configuration
@EnableConfigurationProperties({ReceiptProcessingProperties.class, ReceiptValidationProperties.class})
class ReceiptProcessingConfiguration {

    /**
     * The domain's receipt validator with the configured tolerance. A negative or missing tolerance fails the
     * startup.
     */
    @Bean
    ReceiptValidator receiptValidator(final ReceiptValidationProperties properties) {
        return new ReceiptValidator(properties.roundingTolerance(), Clock.systemDefaultZone());
    }
}
