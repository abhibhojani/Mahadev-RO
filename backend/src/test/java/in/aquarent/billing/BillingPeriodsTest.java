package in.aquarent.billing;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

class BillingPeriodsTest {
    @Test
    void clampsAnInstallationAnniversaryInFebruaryAndRecoversMissedPeriods() {
        var periods = BillingPeriods.due(date("2026-01-31"), null, date("2026-03-31"), 31, "CLAMP", true,
                new BigDecimal("500.00"), List.of());
        assertThat(periods).extracting(BillingPeriods.Period::start)
                .containsExactly(date("2026-01-31"), date("2026-02-28"), date("2026-03-31"));
        assertThat(periods).allSatisfy(period -> assertThat(period.rent()).isEqualByComparingTo("500.00"));
    }

    @Test
    void rollsMissingDayToNextMonthWhenConfigured() {
        var periods = BillingPeriods.due(date("2026-01-31"), null, date("2026-03-01"), 31, "NEXT_MONTH", false,
                new BigDecimal("500.00"), List.of());
        assertThat(periods).extracting(BillingPeriods.Period::start)
                .containsExactly(date("2026-01-31"), date("2026-03-01"));
        assertThat(periods.getFirst().end()).isEqualTo(date("2026-02-28"));
    }

    @Test
    void proratesInstallationAndTerminationUsingInclusiveDatesAndOmitsPauseDays() {
        var periods = BillingPeriods.due(date("2026-06-16"), date("2026-07-10"), date("2026-08-31"), 1, "CLAMP", true,
                new BigDecimal("310.00"), List.of(new BillingPeriods.Pause(date("2026-07-03"), date("2026-07-05"))));
        assertThat(periods).hasSize(2);
        assertThat(periods.getFirst().rent()).isEqualByComparingTo("155.00");
        assertThat(periods.getLast().end()).isEqualTo(date("2026-07-10"));
        assertThat(periods.getLast().rent()).isEqualByComparingTo("80.00");
    }

    private LocalDate date(String value) {
        return LocalDate.parse(value);
    }
}
