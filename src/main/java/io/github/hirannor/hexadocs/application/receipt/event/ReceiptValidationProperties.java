package io.github.hirannor.hexadocs.application.receipt.event;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.math.BigDecimal;

/**
 * Settings of receipt validation.
 *
 * @param roundingTolerance the largest absolute difference, in units of the receipt's currency, that still counts
 *                          as rounding when printed figures are reconciled. It is the same number for every
 *                          currency, whatever its decimal places, and must not be negative.
 */
@ConfigurationProperties(prefix = "receipt.validation")
record ReceiptValidationProperties(BigDecimal roundingTolerance) {
}
