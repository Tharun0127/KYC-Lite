package com.kyclite.onboarding.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.transaction.annotation.EnableTransactionManagement;

/**
 * Puts the transaction advisor outside every other aspect.
 *
 * <p>Spring's default is to run transaction advice at lowest precedence, which would put
 * it <em>inside</em> the audit aspect: the audited method would commit, and only then
 * would the audit row be written, in a transaction of its own. A crash between the two
 * leaves an approved application with no record of who approved it.
 *
 * <p>Pinning transactions to highest precedence makes the audit write part of the same
 * unit of work as the change it describes.
 */
@Configuration
@EnableTransactionManagement(order = Ordered.HIGHEST_PRECEDENCE)
public class AopConfig {
}
