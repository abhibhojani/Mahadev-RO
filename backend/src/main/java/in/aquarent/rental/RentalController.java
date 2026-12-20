package in.aquarent.rental;

import static in.aquarent.business.Business.*;

import in.aquarent.business.Business;
import in.aquarent.billing.BillingService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/rentals")
class RentalController {
    private static final String RENTALS = """
            select r.id, r.code, r.customer_id, c.full_name as customer_name, r.machine_id, m.code as machine_code,
                r.installation_date, r.start_date, r.monthly_rent, r.security_deposit, r.billing_model, r.billing_day,
                r.due_days, r.month_end_rule, r.prorate, r.status, r.cancellation_date, r.cancellation_reason, r.notes
            from rental_agreement r join customer c on c.id = r.customer_id join machine m on m.id = r.machine_id
            """;
    private final JdbcClient jdbc;
    private final Business business;
    private final BillingService billing;

    RentalController(JdbcClient jdbc, Business business, BillingService billing) {
        this.jdbc = jdbc;
        this.business = business;
        this.billing = billing;
    }

    @GetMapping
    List<Rental> list(@RequestParam(required = false) Long customerId, @RequestParam(required = false) Long machineId,
            @RequestParam(required = false) RentalStatus status, @RequestParam(defaultValue = "0") int page) {
        if (page < 0 || page > 100_000) {
            throw invalid("invalid_page");
        }
        return jdbc.sql(RENTALS + """
                where (:customer = 0 or r.customer_id = :customer) and (:machine = 0 or r.machine_id = :machine)
                  and (:status = '' or r.status = :status) order by r.id desc limit 50 offset :offset
                """).param("customer", customerId == null ? 0L : customerId).param("machine", machineId == null ? 0L : machineId)
                .param("status", status == null ? "" : status.name()).param("offset", page * 50).query(Rental.class).list();
    }

    @GetMapping("/{id}")
    Rental detail(@PathVariable long id) {
        return jdbc.sql(RENTALS + " where r.id = ?").param(id).query(Rental.class).optional().orElseThrow(Business::missing);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    Rental create(@Valid @RequestBody RentalInput input, @RequestHeader(name = "Idempotency-Key") UUID key) {
        String customerStatus = business.lockCustomer(input.customerId());
        var replay = jdbc.sql(RENTALS + " where r.creation_key = ?").param(key).query(Rental.class).optional();
        if (replay.isPresent()) {
            Rental previous = replay.get();
            if (previous.customerId() != input.customerId() || previous.machineId() != input.machineId()) {
                throw conflict("idempotency_conflict");
            }
            return previous;
        }
        if (!customerStatus.equals("ACTIVE")) {
            throw conflict("customer_inactive");
        }
        if (input.startDate().isBefore(input.installationDate()) || input.startDate().isAfter(business.today())
                || input.startDate().isBefore(business.today().minusYears(15))) {
            throw invalid("invalid_rental_dates");
        }
        BigDecimal agreedDeposit = money(input.securityDeposit());
        BigDecimal collected = money(input.depositReceived());
        if (collected.compareTo(agreedDeposit) > 0) {
            throw invalid("deposit_exceeds_agreement");
        }
        String machineStatus = jdbc.sql("select status from machine where id = ? for update")
                .param(input.machineId()).query(String.class).optional().orElseThrow(Business::missing);
        if (!machineStatus.equals("AVAILABLE")) {
            throw conflict("machine_unavailable");
        }
        int billingDay = input.billingModel() == BillingModel.ANNIVERSARY
                ? input.installationDate().getDayOfMonth() : input.billingDay();
        var rentalId = jdbc.sql("""
                insert into rental_agreement (customer_id, machine_id, installation_date, start_date, monthly_rent,
                    security_deposit, billing_model, billing_day, due_days, month_end_rule, prorate, notes, creation_key)
                values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) returning id
                """).params(input.customerId(), input.machineId(), input.installationDate(), input.startDate(),
                        money(input.monthlyRent()), agreedDeposit, input.billingModel().name(), billingDay, input.dueDays(),
                        input.monthEndRule().name(), Boolean.TRUE.equals(input.prorate()), clean(input.notes()), key).query(Long.class).single();
        jdbc.sql("update machine set status = 'RENTED' where id = ?").param(input.machineId()).update();
        if (collected.signum() > 0) {
            insertDeposit(rentalId, DepositType.COLLECTED, collected, business.today(), "Rental activation", key);
        }
        business.audit("RENTAL_CREATED", "rental", rentalId);
        billing.generate(rentalId, business.today(), input.startDate(), null, null);
        return detail(rentalId);
    }

    @PostMapping("/{id}/status")
    @Transactional
    Rental status(@PathVariable long id, @Valid @RequestBody StatusChange change) {
        Rental rental = locked(id);
        if (rental.status().equals("TERMINATED")) {
            throw conflict("rental_terminated");
        }
        if (rental.status().equals(change.status().name())) {
            return rental;
        }
        if (change.status() == OpenStatus.SUSPENDED) {
            jdbc.sql("insert into rental_pause (rental_id, starts) values (?, ?)").params(id, business.today()).update();
        } else {
            jdbc.sql("update rental_pause set ends = ? where rental_id = ? and ends is null")
                    .params(business.today(), id).update();
        }
        jdbc.sql("update rental_agreement set status = ? where id = ?").params(change.status().name(), id).update();
        business.audit(change.status() == OpenStatus.SUSPENDED ? "RENTAL_SUSPENDED" : "RENTAL_RESUMED", "rental", id);
        return detail(id);
    }

    @PostMapping("/{id}/cancel")
    @Transactional
    Rental cancel(@PathVariable long id, @Valid @RequestBody Cancellation input) {
        Rental rental = locked(id);
        if (rental.status().equals("TERMINATED")) {
            if (input.date().equals(rental.cancellationDate()) && clean(input.reason()).equals(rental.cancellationReason())) {
                return rental;
            }
            throw conflict("rental_terminated");
        }
        if (input.date().isBefore(rental.startDate()) || input.date().isAfter(business.today())) {
            throw invalid("invalid_cancellation_date");
        }
        BigDecimal refund = money(input.refund());
        BigDecimal deduction = money(input.deduction());
        if (refund.add(deduction).compareTo(balance(id)) > 0 || (deduction.signum() > 0 && clean(input.deductionReason()).isEmpty())) {
            throw invalid("invalid_deposit_settlement");
        }
        jdbc.sql("update rental_pause set ends = greatest(starts, ?) where rental_id = ? and ends is null")
                .params(input.date().plusDays(1), id).update();
        jdbc.sql("""
                update rental_agreement set status = 'TERMINATED', cancellation_date = ?, cancellation_reason = ?
                where id = ?
                """).params(input.date(), clean(input.reason()), id).update();
        jdbc.sql("update machine set status = ?, condition = ? where id = ?")
                .params(input.returnStatus().name(), clean(input.condition()), rental.machineId()).update();
        if (refund.signum() > 0) {
            insertDeposit(id, DepositType.REFUNDED, refund, input.date(), "Rental cancellation", UUID.randomUUID());
        }
        if (deduction.signum() > 0) {
            insertDeposit(id, DepositType.DEDUCTION, deduction, input.date(), clean(input.deductionReason()), UUID.randomUUID());
        }
        business.audit("RENTAL_TERMINATED", "rental", id);
        billing.settleCancellation(id, input.date());
        return detail(id);
    }

    @GetMapping("/{id}/cancellation-quote")
    CancellationPreview cancellationQuote(@PathVariable long id, @RequestParam LocalDate date) {
        return new CancellationPreview(billing.cancellationQuote(id, date), balance(id));
    }

    @GetMapping("/{id}/deposits")
    DepositLedger deposits(@PathVariable long id) {
        Rental rental = detail(id);
        return new DepositLedger(rental.securityDeposit(), balance(id), jdbc.sql("""
                select id, rental_id, entry_type, amount, occurred_on, reason
                from deposit_transaction where rental_id = ? order by id desc
                """).param(id).query(Deposit.class).list());
    }

    @PostMapping("/{id}/deposits")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    Deposit deposit(@PathVariable long id, @Valid @RequestBody DepositInput input,
            @RequestHeader(name = "Idempotency-Key") UUID key) {
        Rental rental = locked(id);
        var previous = jdbc.sql("""
                select id, rental_id, entry_type, amount, occurred_on, reason from deposit_transaction where idempotency_key = ?
                """).param(key).query(Deposit.class).optional();
        if (previous.isPresent()) {
            Deposit entry = previous.get();
            if (entry.rentalId() != id || !entry.entryType().equals(input.type().name())
                    || entry.amount().compareTo(input.amount()) != 0 || !entry.occurredOn().equals(input.date())
                    || !entry.reason().equals(clean(input.reason()))) {
                throw conflict("idempotency_conflict");
            }
            return entry;
        }
        if (input.date().isBefore(rental.installationDate()) || input.date().isAfter(business.today())) {
            throw invalid("invalid_deposit_date");
        }
        BigDecimal current = balance(id);
        if (input.type() == DepositType.COLLECTED) {
            if (rental.status().equals("TERMINATED") || current.add(input.amount()).compareTo(rental.securityDeposit()) > 0) {
                throw conflict("deposit_exceeds_agreement");
            }
        } else if (current.compareTo(input.amount()) < 0) {
            throw conflict("insufficient_deposit");
        }
        return insertDeposit(id, input.type(), money(input.amount()), input.date(), clean(input.reason()), key);
    }

    private Rental locked(long id) {
        long customerId = jdbc.sql("select customer_id from rental_agreement where id = ?")
                .param(id).query(Long.class).optional().orElseThrow(Business::missing);
        business.lockCustomer(customerId);
        return jdbc.sql(RENTALS + " where r.id = ? for update of r").param(id).query(Rental.class).single();
    }

    private BigDecimal balance(long id) {
        return jdbc.sql("""
                select coalesce(sum(case when entry_type = 'COLLECTED' then amount else -amount end), 0)
                from deposit_transaction where rental_id = ?
                """).param(id).query(BigDecimal.class).single();
    }

    private Deposit insertDeposit(long id, DepositType type, BigDecimal value, LocalDate date, String reason, UUID key) {
        var entry = jdbc.sql("""
                insert into deposit_transaction (rental_id, entry_type, amount, occurred_on, reason, idempotency_key)
                values (?, ?, ?, ?, ?, ?) returning id, rental_id, entry_type, amount, occurred_on, reason
                """).params(id, type.name(), value, date, reason, key).query(Deposit.class).single();
        business.audit("DEPOSIT_" + type.name(), "rental", id);
        return entry;
    }

    enum BillingModel { CALENDAR, ANNIVERSARY }
    enum MonthEndRule { CLAMP, NEXT_MONTH }
    enum RentalStatus { ACTIVE, SUSPENDED, TERMINATED }
    enum OpenStatus { ACTIVE, SUSPENDED }
    enum ReturnStatus { AVAILABLE, MAINTENANCE }
    enum DepositType { COLLECTED, REFUNDED, DEDUCTION }
    record StatusChange(@NotNull OpenStatus status) {}
    record RentalInput(@Positive long customerId, @Positive long machineId, @NotNull LocalDate installationDate,
            @NotNull LocalDate startDate, @NotNull @Positive @Digits(integer = 10, fraction = 2) BigDecimal monthlyRent,
            @PositiveOrZero @Digits(integer = 10, fraction = 2) BigDecimal securityDeposit,
            @PositiveOrZero @Digits(integer = 10, fraction = 2) BigDecimal depositReceived,
            @NotNull BillingModel billingModel, @Min(1) @Max(31) int billingDay, @Min(0) @Max(60) int dueDays,
            @NotNull MonthEndRule monthEndRule, Boolean prorate, @Size(max = 1000) String notes) {}
    record Cancellation(@NotNull LocalDate date, @NotBlank @Size(max = 500) String reason, @NotNull ReturnStatus returnStatus,
            @NotBlank @Size(max = 120) String condition, @PositiveOrZero @Digits(integer = 10, fraction = 2) BigDecimal refund,
            @PositiveOrZero @Digits(integer = 10, fraction = 2) BigDecimal deduction, @Size(max = 500) String deductionReason) {}
    record DepositInput(@NotNull DepositType type, @NotNull @Positive @Digits(integer = 10, fraction = 2) BigDecimal amount,
            @NotNull LocalDate date, @NotBlank @Size(max = 500) String reason) {}
    record Deposit(long id, long rentalId, String entryType, BigDecimal amount, LocalDate occurredOn, String reason) {}
    record DepositLedger(BigDecimal expected, BigDecimal balance, List<Deposit> transactions) {}
    record CancellationPreview(BillingService.CancellationQuote billing, BigDecimal depositHeld) {}
    record Rental(long id, String code, long customerId, String customerName, long machineId, String machineCode,
            LocalDate installationDate, LocalDate startDate, BigDecimal monthlyRent, BigDecimal securityDeposit,
            String billingModel, int billingDay, int dueDays, String monthEndRule, boolean prorate, String status,
            LocalDate cancellationDate, String cancellationReason, String notes) {}
}
