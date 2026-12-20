package in.aquarent.billing;

import static in.aquarent.business.Business.*;

import in.aquarent.business.Business;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/settings")
class BusinessSettingsController {
    private final JdbcClient jdbc;
    private final Business business;

    BusinessSettingsController(JdbcClient jdbc, Business business) {
        this.jdbc = jdbc;
        this.business = business;
    }

    @GetMapping
    Settings settings() {
        return jdbc.sql("select * from business_settings").query(Settings.class).single();
    }

    @PutMapping
    @Transactional
    Settings update(@Valid @RequestBody Settings settings) {
        long id = jdbc.sql("""
                update business_settings set business_name = ?, owner_name = ?, mobile = ?, email = ?, address = ?,
                    upi_id = ?, payment_instructions = ?, invoice_footer = ?, invoice_prefix = ?, receipt_prefix = ?,
                    tax_label = ?, tax_percent = ?, default_rent = ?, default_deposit = ?, default_billing_model = ?,
                    default_billing_day = ?, default_due_days = ?, locale = ?, automatic_billing = ?, updated_at = now()
                returning id
                """).params(clean(settings.businessName()), clean(settings.ownerName()), clean(settings.mobile()),
                        clean(settings.email()), clean(settings.address()), clean(settings.upiId()),
                        clean(settings.paymentInstructions()), clean(settings.invoiceFooter()), settings.invoicePrefix(),
                        settings.receiptPrefix(), clean(settings.taxLabel()), money(settings.taxPercent()), money(settings.defaultRent()),
                        money(settings.defaultDeposit()), settings.defaultBillingModel(), settings.defaultBillingDay(),
                        settings.defaultDueDays(), settings.locale(), settings.automaticBilling()).query(Long.class).single();
        business.audit("SETTINGS_UPDATED", "settings", id);
        return settings();
    }

    record Settings(Long id, @NotBlank @Size(max = 160) String businessName, @Size(max = 120) String ownerName,
            @Size(max = 20) String mobile, @Email @Size(max = 160) String email, @Size(max = 500) String address,
            @Size(max = 120) String upiId, @Size(max = 500) String paymentInstructions, @Size(max = 500) String invoiceFooter,
            @NotNull @Pattern(regexp = "[A-Z0-9]{1,12}") String invoicePrefix,
            @NotNull @Pattern(regexp = "[A-Z0-9]{1,12}") String receiptPrefix,
            @Size(max = 40) String taxLabel, @DecimalMin("0") @DecimalMax("100") @Digits(integer = 3, fraction = 2) BigDecimal taxPercent,
            @PositiveOrZero @Digits(integer = 10, fraction = 2) BigDecimal defaultRent,
            @PositiveOrZero @Digits(integer = 10, fraction = 2) BigDecimal defaultDeposit,
            @NotNull @Pattern(regexp = "CALENDAR|ANNIVERSARY") String defaultBillingModel,
            @Min(1) @Max(31) int defaultBillingDay, @Min(0) @Max(60) int defaultDueDays,
            @NotNull @Pattern(regexp = "en|gu") String locale, boolean automaticBilling) {}
}
