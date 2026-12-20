package in.aquarent.billing;

import in.aquarent.business.Business;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
class BillingScheduler {
    private static final Logger LOG = LoggerFactory.getLogger(BillingScheduler.class);
    private final JdbcClient jdbc;
    private final Business business;
    private final BillingService billing;

    BillingScheduler(JdbcClient jdbc, Business business, BillingService billing) {
        this.jdbc = jdbc;
        this.business = business;
        this.billing = billing;
    }

    @EventListener(ApplicationReadyEvent.class)
    @Scheduled(cron = "${BILLING_CRON:0 15 2 * * *}", zone = "${business.timezone}")
    void recover() {
        if (!jdbc.sql("select automatic_billing from business_settings").query(Boolean.class).single()) {
            return;
        }
        for (long id : billing.rentalIds()) {
            try {
                billing.generate(id, business.today(), null, null, null);
            } catch (RuntimeException failure) {
                LOG.warn("Scheduled billing failed for rental {} ({})", id, failure.getClass().getSimpleName());
            }
        }
    }
}
