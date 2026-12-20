package in.aquarent.billing;

import static in.aquarent.business.Business.*;

import in.aquarent.business.Business;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class BillingService {
    private final JdbcClient jdbc;
    private final Business business;
    private final Ledger ledger;
    private final Documents documents;

    BillingService(JdbcClient jdbc, Business business, Ledger ledger, Documents documents) {
        this.jdbc = jdbc;
        this.business = business;
        this.ledger = ledger;
        this.documents = documents;
    }

    List<Long> rentalIds() {
        return jdbc.sql("select id from rental_agreement order by customer_id, id").query(Long.class).list();
    }

    public Optional<LocalDate> oldestMissingPeriod(LocalDate through) {
        if (!jdbc.sql("select rent_reminders from business_settings").query(Boolean.class).single()) {
            return Optional.empty();
        }
        return rentalIds().stream().flatMap(id -> preview(id, through).stream()).map(Preview::periodStart)
                .min(LocalDate::compareTo);
    }

    List<Preview> preview(long id, LocalDate through) {
        Agreement rental = agreement(id);
        var issued = issued(id);
        return periods(rental, through).stream().filter(period -> !issued.containsKey(period.start()))
                .map(period -> new Preview(id, rental.code(), rental.customerName(), period.start(), period.end(),
                        period.start().plusDays(rental.dueDays()), period.rent())).toList();
    }

    @Transactional
    public List<Long> generate(long id, LocalDate through, LocalDate onlyPeriod, BigDecimal surcharge, BigDecimal discount) {
        Agreement rental = lockedAgreement(id);
        var existing = issued(id);
        var settings = jdbc.sql("select invoice_prefix, tax_percent from business_settings")
                .query(BillSettings.class).single();
        List<Long> ids = new ArrayList<>();
        boolean matchingPeriod = false;
        for (BillingPeriods.Period period : periods(rental, through)) {
            if (onlyPeriod != null && !onlyPeriod.equals(period.start())) {
                continue;
            }
            matchingPeriod = true;
            if (existing.containsKey(period.start())) {
                ids.add(existing.get(period.start()));
                continue;
            }
            BigDecimal additional = money(surcharge);
            BigDecimal rebate = money(discount);
            BigDecimal net = period.rent().add(additional).subtract(rebate);
            if (net.signum() < 0) {
                throw invalid("discount_exceeds_charge");
            }
            long bill = issue(rental, period, period.start().plusDays(rental.dueDays()),
                    additional, rebate, settings, null, "");
            ids.add(bill);
        }
        if (onlyPeriod != null && !matchingPeriod) {
            throw invalid("bill_period_unavailable");
        }
        return ids;
    }

    @Transactional
    long replaceBill(long id, BigDecimal rent, BigDecimal additional, BigDecimal discount, String reason) {
        var original = jdbc.sql("""
                select rental_id, period_start, period_end, due_on, cancelled_on from bill where id = ?
                """).param(id).query(ReplacementSource.class).optional().orElseThrow(Business::missing);
        Agreement agreement = lockedAgreement(original.rentalId());
        if (original.cancelledOn() == null) {
            throw conflict("cancel_before_replacement");
        }
        var existing = jdbc.sql("select id from bill where supersedes_id = ?").param(id).query(Long.class).optional();
        if (existing.isPresent()) {
            return existing.get();
        }
        if (agreement.cancellationDate() != null && original.periodStart().isAfter(agreement.cancellationDate())) {
            throw conflict("bill_period_unavailable");
        }
        LocalDate end = agreement.cancellationDate() != null && original.periodEnd().isAfter(agreement.cancellationDate())
                ? agreement.cancellationDate() : original.periodEnd();
        LocalDate due = original.dueOn().isBefore(business.today()) ? business.today() : original.dueOn();
        var settings = jdbc.sql("select invoice_prefix, tax_percent from business_settings")
                .query(BillSettings.class).single();
        return issue(agreement, new BillingPeriods.Period(original.periodStart(), end, money(rent)), due,
                money(additional), money(discount), settings, id, reason);
    }

    private long issue(Agreement agreement, BillingPeriods.Period period, LocalDate due, BigDecimal extra, BigDecimal discount,
            BillSettings settings, Long supersedes, String correctionReason) {
        BigDecimal net = period.rent().add(extra).subtract(discount);
        if (net.signum() < 0) throw invalid("discount_exceeds_charge");
        BigDecimal previous = jdbc.sql("""
                select coalesce(sum(remaining), 0) from bill_balance where customer_id = ? and period_start < ?
                """).params(agreement.customerId(), period.start()).query(BigDecimal.class).single();
        long bill = jdbc.sql("""
                insert into bill (number, rental_id, customer_id, period_start, period_end, generated_on, due_on,
                    rent, additional, discount, tax, previous_outstanding, supersedes_id, correction_reason, snapshot)
                values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?,
                    cast(? as jsonb) || jsonb_build_object('machineCode', cast(? as text), 'rentalCode', cast(? as text)))
                returning id
                """).params(documents.next(settings.invoicePrefix(), business.today()), agreement.id(), agreement.customerId(),
                        period.start(), period.end(), business.today(), due, period.rent(), extra, discount, tax(net, settings.taxPercent()),
                        previous, supersedes, correctionReason, documents.snapshot(agreement.customerId()), agreement.machineCode(), agreement.code())
                .query(Long.class).single();
        ledger.applyAdvances(agreement.customerId());
        business.audit(supersedes == null ? "BILL_ISSUED" : "BILL_CORRECTED", "bill", bill);
        return bill;
    }

    @Transactional
    public void settleCancellation(long id, LocalDate date) {
        Agreement rental = lockedAgreement(id);
        for (Credit creditEntry : cancellationCredits(rental, date)) {
            Issued bill = creditEntry.bill();
            BigDecimal credit = creditEntry.amount();
            BigDecimal excess = bill.paid().subtract(bill.total().subtract(credit)).max(BigDecimal.ZERO);
            ledger.releaseExcess(bill.id(), excess);
            jdbc.sql("insert into bill_credit (bill_id, amount, reason, occurred_on) values (?, ?, ?, ?)")
                    .params(bill.id(), credit, "Rental cancellation", business.today()).update();
            business.audit("BILL_CREDITED", "bill", bill.id());
        }
        ledger.applyAdvances(rental.customerId());
        generate(id, date, null, null, null);
    }

    public CancellationQuote cancellationQuote(long id, LocalDate date) {
        Agreement original = agreement(id);
        if (original.cancellationDate() != null || date.isBefore(original.startDate()) || date.isAfter(business.today())) {
            throw invalid("invalid_cancellation_date");
        }
        var rental = new Agreement(id, original.code(), original.customerId(), original.customerName(), original.machineCode(),
                original.startDate(), date, original.monthlyRent(), original.billingDay(), original.dueDays(),
                original.monthEndRule(), original.prorate());
        var existing = issued(id);
        BigDecimal tax = jdbc.sql("select tax_percent from business_settings").query(BigDecimal.class).single();
        BigDecimal newCharges = periods(rental, date).stream().filter(period -> !existing.containsKey(period.start()))
                .map(period -> period.rent().add(tax(period.rent(), tax))).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal credits = cancellationCredits(rental, date).stream().map(Credit::amount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        return new CancellationQuote(ledger.outstanding(rental.customerId()), ledger.advance(rental.customerId()), newCharges, credits);
    }

    private List<Credit> cancellationCredits(Agreement rental, LocalDate date) {
        var visible = periods(rental, date).stream()
                .collect(Collectors.toMap(BillingPeriods.Period::start, BillingPeriods.Period::rent));
        List<Issued> bills = jdbc.sql("""
                select id, period_start, rent, additional, discount, total, paid,
                    (snapshot->>'taxPercent')::numeric as tax_percent
                from bill_balance where rental_id = ? and period_end > ? and cancelled_on is null and credited = 0
                """).params(rental.id(), date).query(Issued.class).list();
        List<Credit> credits = new ArrayList<>();
        for (Issued bill : bills) {
            BigDecimal credit = BigDecimal.ZERO;
            if (bill.periodStart().isAfter(date)) {
                credit = bill.total();
            } else if (rental.prorate()) {
                BigDecimal reducedRent = visible.getOrDefault(bill.periodStart(), BigDecimal.ZERO).min(bill.rent());
                BigDecimal net = reducedRent.add(bill.additional()).subtract(bill.discount()).max(BigDecimal.ZERO);
                credit = bill.total().subtract(net.add(tax(net, bill.taxPercent())));
            }
            if (credit.signum() > 0) credits.add(new Credit(bill, credit));
        }
        return credits;
    }

    private static BigDecimal tax(BigDecimal net, BigDecimal rate) {
        return net.multiply(rate).movePointLeft(2).setScale(2, RoundingMode.HALF_UP);
    }

    @Transactional
    void cancelBill(long id, String reason) {
        long customer = jdbc.sql("select customer_id from bill where id = ?").param(id)
                .query(Long.class).optional().orElseThrow(Business::missing);
        business.lockCustomer(customer);
        BigDecimal paid = jdbc.sql("select paid from bill_balance where id = ?").param(id).query(BigDecimal.class).single();
        if (paid.signum() > 0) {
            throw conflict("bill_has_allocation");
        }
        if (jdbc.sql("update bill set cancelled_on = ?, cancellation_reason = ? where id = ? and cancelled_on is null")
                .params(business.today(), reason, id).update() == 1) {
            business.audit("BILL_CANCELLED", "bill", id);
        }
    }

    private Agreement lockedAgreement(long id) {
        Agreement record = agreement(id);
        business.lockCustomer(record.customerId());
        return agreement(id);
    }

    private Map<LocalDate, Long> issued(long id) {
        return jdbc.sql("select distinct on (period_start) period_start, id from bill where rental_id = ? order by period_start, id desc").param(id)
                .query((rs, row) -> Map.entry(rs.getObject("period_start", LocalDate.class), rs.getLong("id"))).list()
                .stream().collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
    }

    private Agreement agreement(long id) {
        return jdbc.sql("""
                select r.id, r.code, r.customer_id, c.full_name as customer_name, m.code as machine_code, r.start_date,
                    r.cancellation_date, r.monthly_rent, r.billing_day, r.due_days, r.month_end_rule, r.prorate
                from rental_agreement r join customer c on c.id = r.customer_id join machine m on m.id = r.machine_id
                where r.id = ?
                """).param(id).query(Agreement.class).optional().orElseThrow(Business::missing);
    }

    private List<BillingPeriods.Period> periods(Agreement rental, LocalDate through) {
        var pauses = jdbc.sql("select starts, ends from rental_pause where rental_id = ? order by starts")
                .param(rental.id()).query(BillingPeriods.Pause.class).list();
        return BillingPeriods.due(rental.startDate(), rental.cancellationDate(), through, rental.billingDay(),
                rental.monthEndRule(), rental.prorate(), rental.monthlyRent(), pauses);
    }

    record Preview(long rentalId, String rentalCode, String customerName, LocalDate periodStart, LocalDate periodEnd,
            LocalDate dueOn, BigDecimal rent) {}
    private record Agreement(long id, String code, long customerId, String customerName, String machineCode,
            LocalDate startDate, LocalDate cancellationDate, BigDecimal monthlyRent, int billingDay, int dueDays,
            String monthEndRule, boolean prorate) {}
    private record BillSettings(String invoicePrefix, BigDecimal taxPercent) {}
    private record ReplacementSource(long rentalId, LocalDate periodStart, LocalDate periodEnd, LocalDate dueOn, LocalDate cancelledOn) {}
    private record Issued(long id, LocalDate periodStart, BigDecimal rent, BigDecimal additional, BigDecimal discount,
            BigDecimal total, BigDecimal paid, BigDecimal taxPercent) {}
    private record Credit(Issued bill, BigDecimal amount) {}
    public record CancellationQuote(BigDecimal outstanding, BigDecimal advance, BigDecimal newCharges, BigDecimal credits) {}
}
