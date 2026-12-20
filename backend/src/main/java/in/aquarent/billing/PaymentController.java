package in.aquarent.billing;

import static in.aquarent.business.Business.*;

import in.aquarent.business.Business;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@RestController
@RequestMapping("/api/v1/payments")
class PaymentController {
    private static final String COLUMNS = """
            p.id, p.number, p.customer_id, p.received_on, p.amount, p.entry_type, p.method, p.reference, p.notes,
            p.related_payment_id, p.snapshot->>'customerName' as customer_name,
            exists (select 1 from payment r where r.related_payment_id = p.id and r.entry_type = 'REVERSAL') as reversed
            """;
    private final JdbcClient jdbc;
    private final Business business;
    private final Ledger ledger;
    private final Documents documents;
    private final ObjectMapper json;

    PaymentController(JdbcClient jdbc, Business business, Ledger ledger, Documents documents, ObjectMapper json) {
        this.jdbc = jdbc;
        this.business = business;
        this.ledger = ledger;
        this.documents = documents;
        this.json = json;
    }

    @GetMapping
    List<Payment> list(@RequestParam(required = false) Long customerId, @RequestParam(required = false) LocalDate from,
            @RequestParam(required = false) LocalDate to, @RequestParam(required = false) Method method,
            @RequestParam(defaultValue = "0") int page) {
        if (page < 0 || page > 100_000 || (from != null && to != null && from.isAfter(to))) {
            throw invalid("invalid_filter");
        }
        return jdbc.sql("select " + COLUMNS + """
                from payment p where (:customer = 0 or p.customer_id = :customer)
                  and p.received_on between :from and :to and (:method = '' or p.method = :method)
                order by p.received_on desc, p.id desc limit 50 offset :offset
                """).param("customer", customerId == null ? 0L : customerId)
                .param("from", from == null ? LocalDate.of(1900, 1, 1) : from)
                .param("to", to == null ? business.today() : to).param("method", method == null ? "" : method.name())
                .param("offset", page * 50).query(Payment.class).list();
    }

    @GetMapping("/account/{customer}")
    Account account(@PathVariable long customer) {
        if (!jdbc.sql("select exists (select 1 from customer where id = ?)").param(customer).query(Boolean.class).single()) {
            throw missing();
        }
        BigDecimal deposits = jdbc.sql("""
                select coalesce(sum(case when d.entry_type = 'COLLECTED' then d.amount else -d.amount end), 0)
                from deposit_transaction d join rental_agreement r on r.id = d.rental_id where r.customer_id = ?
                """).param(customer).query(BigDecimal.class).single();
        return new Account(ledger.outstanding(customer), ledger.advance(customer), deposits, ledger.dues(customer));
    }

    @GetMapping("/{id}")
    Receipt receipt(@PathVariable long id) {
        Payment payment = payment(id);
        String data = jdbc.sql("select snapshot::text from payment where id = ?").param(id).query(String.class).single();
        var balance = jdbc.sql("select credit, refunded from receipt_balance where id = ?")
                .param(id).query(Credit.class).optional();
        return new Receipt(payment, json.readTree(data), balance.map(Credit::credit).orElse(BigDecimal.ZERO),
                balance.map(credit -> payment.amount().subtract(credit.refunded())).orElse(BigDecimal.ZERO));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    Receipt record(@Valid @RequestBody PaymentInput input, @RequestHeader("Idempotency-Key") UUID key) {
        business.lockCustomer(input.customerId());
        String signature = signature("receipt", input);
        Long previous = replay(key, signature);
        if (previous != null) {
            return receipt(previous);
        }
        LocalDate date = validDate(input.date());
        List<Ledger.Due> all = ledger.dues(input.customerId());
        List<Long> selected = input.billIds() == null ? List.of() : input.billIds().stream().distinct().toList();
        List<Ledger.Due> dues = switch (input.allocation()) {
            case AUTO -> all;
            case ADVANCE -> List.of();
            case SELECTED -> all.stream().filter(due -> selected.contains(due.id())).toList();
        };
        if (input.allocation() == Mode.SELECTED && (dues.isEmpty() || dues.size() != selected.size())) {
            throw conflict("payment_selection_changed");
        }
        long id = insert(input.customerId(), date, money(input.amount()), "RECEIPT", input.method().name(),
                clean(input.reference()), clean(input.notes()), null, key, signature);
        BigDecimal available = input.amount();
        for (Ledger.Due due : dues) {
            if (available.signum() == 0) {
                break;
            }
            BigDecimal applied = available.min(due.remaining());
            ledger.allocate(id, id, due.id(), applied);
            available = available.subtract(applied);
        }
        return finish(id, input.customerId(), "PAYMENT_RECORDED");
    }

    @PostMapping("/{id}/reverse")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    Receipt reverse(@PathVariable long id, @Valid @RequestBody Reversal reason, @RequestHeader("Idempotency-Key") UUID key) {
        Payment original = payment(id);
        business.lockCustomer(original.customerId());
        String signature = signature("reverse:" + id, reason);
        Long previous = replay(key, signature);
        if (previous != null) {
            return receipt(previous);
        }
        original = payment(id);
        assertReceipt(original);
        Credit credit = credit(id);
        if (credit.refunded().signum() > 0) {
            throw conflict("payment_already_refunded");
        }
        long event = insert(original.customerId(), business.today(), original.amount(), "REVERSAL", original.method(),
                "", clean(reason.reason()), id, key, signature);
        for (Allocation allocation : activeAllocations(id)) {
            ledger.allocate(id, event, allocation.billId(), allocation.amount().negate());
        }
        return finish(event, original.customerId(), "PAYMENT_REVERSED");
    }

    @PostMapping("/{id}/refund")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    Receipt refund(@PathVariable long id, @Valid @RequestBody Refund refund, @RequestHeader("Idempotency-Key") UUID key) {
        Payment original = payment(id);
        business.lockCustomer(original.customerId());
        String signature = signature("refund:" + id, refund);
        Long previous = replay(key, signature);
        if (previous != null) {
            return receipt(previous);
        }
        original = payment(id);
        assertReceipt(original);
        LocalDate date = validDate(refund.date());
        Credit balance = credit(id);
        BigDecimal allowable = Boolean.TRUE.equals(refund.releaseBills()) ? original.amount().subtract(balance.refunded()) : balance.credit();
        if (date.isBefore(original.receivedOn()) || allowable.compareTo(refund.amount()) < 0) {
            throw conflict("refund_exceeds_credit");
        }
        long event = insert(original.customerId(), date, money(refund.amount()), "REFUND", refund.method().name(),
                clean(refund.reference()), clean(refund.reason()), id, key, signature);
        BigDecimal release = refund.amount().subtract(balance.credit()).max(BigDecimal.ZERO);
        if (release.signum() > 0) {
            for (Allocation allocation : activeAllocations(id)) {
                BigDecimal amount = release.min(allocation.amount());
                ledger.allocate(id, event, allocation.billId(), amount.negate());
                release = release.subtract(amount);
                if (release.signum() == 0) break;
            }
            if (release.signum() != 0) throw new IllegalStateException("Refund exceeds available allocations");
        }
        return finish(event, original.customerId(), "PAYMENT_REFUNDED");
    }

    private List<Allocation> activeAllocations(long id) {
        return jdbc.sql("""
                select bill_id, sum(amount) as amount from payment_allocation where payment_id = ?
                group by bill_id having sum(amount) > 0 order by bill_id desc
                """).param(id).query(Allocation.class).list();
    }

    private Receipt finish(long id, long customer, String event) {
        jdbc.sql("""
                update payment set snapshot = snapshot || jsonb_build_object(
                    'outstandingAtIssue', cast(? as numeric), 'advanceAtIssue', cast(? as numeric),
                    'allocations', (select coalesce(jsonb_agg(jsonb_build_object('billNumber', b.number, 'amount', a.amount)
                        order by a.id), '[]'::jsonb) from payment_allocation a join bill b on b.id = a.bill_id
                        where a.event_payment_id = ?))
                where id = ?
                """).params(ledger.outstanding(customer), ledger.advance(customer), id, id).update();
        business.audit(event, "payment", id);
        return receipt(id);
    }

    private long insert(long customer, LocalDate date, BigDecimal amount, String type, String method, String reference,
            String notes, Long related, UUID key, String signature) {
        String prefix = jdbc.sql("select receipt_prefix from business_settings").query(String.class).single();
        return jdbc.sql("""
                insert into payment (number, customer_id, received_on, amount, entry_type, method, reference, notes,
                    related_payment_id, idempotency_key, request_signature, snapshot)
                values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, cast(? as jsonb)) returning id
                """).params(documents.next(prefix, business.today()), customer, date, amount, type, method, reference, notes,
                        related, key, signature, documents.snapshot(customer)).query(Long.class).single();
    }

    private Payment payment(long id) {
        return jdbc.sql("select " + COLUMNS + " from payment p where p.id = ?").param(id)
                .query(Payment.class).optional().orElseThrow(Business::missing);
    }

    private Credit credit(long id) {
        return jdbc.sql("select credit, refunded from receipt_balance where id = ?").param(id)
                .query(Credit.class).optional().orElseThrow(() -> conflict("payment_unavailable"));
    }

    private static void assertReceipt(Payment payment) {
        if (!payment.entryType().equals("RECEIPT") || payment.reversed()) {
            throw conflict("payment_unavailable");
        }
    }

    private LocalDate validDate(LocalDate input) {
        LocalDate date = input == null ? business.today() : input;
        if (date.isAfter(business.today()) || date.isBefore(business.today().minusYears(15))) {
            throw invalid("invalid_payment_date");
        }
        return date;
    }

    private Long replay(UUID key, String signature) {
        return jdbc.sql("select id, request_signature as signature from payment where idempotency_key = ?")
                .param(key).query(Replay.class).optional().map(entry -> {
                    if (!entry.signature().equals(signature)) {
                        throw conflict("idempotency_conflict");
                    }
                    return entry.id();
                }).orElse(null);
    }

    private String signature(String action, Object request) {
        try {
            String value = action + "\n" + json.writeValueAsString(request);
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException failure) {
            throw new IllegalStateException(failure);
        }
    }

    enum Method { CASH, UPI, BANK, OTHER }
    enum Mode { AUTO, SELECTED, ADVANCE }
    record PaymentInput(@Positive long customerId, @NotNull @Positive @Digits(integer = 10, fraction = 2) BigDecimal amount,
            @NotNull Method method, LocalDate date, @Size(max = 120) String reference, @Size(max = 500) String notes,
            @NotNull Mode allocation, @Size(max = 100) List<@NotNull @Positive Long> billIds) {}
    record Reversal(@NotBlank @Size(max = 500) String reason) {}
    record Refund(@NotNull @Positive @Digits(integer = 10, fraction = 2) BigDecimal amount, @NotNull Method method,
            LocalDate date, @Size(max = 120) String reference, @NotBlank @Size(max = 500) String reason, Boolean releaseBills) {}
    record Payment(long id, String number, long customerId, LocalDate receivedOn, BigDecimal amount, String entryType,
            String method, String reference, String notes, Long relatedPaymentId, String customerName, boolean reversed) {}
    record Receipt(Payment payment, JsonNode snapshot, BigDecimal availableCredit, BigDecimal refundable) {}
    record Account(BigDecimal outstanding, BigDecimal advance, BigDecimal deposit, List<Ledger.Due> bills) {}
    private record Credit(BigDecimal credit, BigDecimal refunded) {}
    private record Allocation(long billId, BigDecimal amount) {}
    private record Replay(long id, String signature) {}
}
