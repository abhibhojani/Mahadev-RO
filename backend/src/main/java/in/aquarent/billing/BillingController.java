package in.aquarent.billing;

import static in.aquarent.business.Business.*;

import in.aquarent.business.Business;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@RestController
@RequestMapping("/api/v1/bills")
class BillingController {
    private static final String COLUMNS = """
            id, number, rental_id, customer_id, period_start, period_end, generated_on, due_on, rent, additional,
            discount, tax, total, previous_outstanding, paid, credited, remaining, status, cancellation_reason,
            supersedes_id, correction_reason,
            snapshot->>'customerName' as customer_name
            """;
    private final JdbcClient jdbc;
    private final Business business;
    private final BillingService billing;
    private final ObjectMapper json;

    BillingController(JdbcClient jdbc, Business business, BillingService billing, ObjectMapper json) {
        this.jdbc = jdbc;
        this.business = business;
        this.billing = billing;
        this.json = json;
    }

    @GetMapping
    List<Bill> list(@RequestParam(defaultValue = "") @Size(max = 120) String search, @RequestParam(required = false) Long customerId,
            @RequestParam(required = false) YearMonth month, @RequestParam(required = false) Status status,
            @RequestParam(defaultValue = "0") int page) {
        if (page < 0 || page > 100_000) {
            throw invalid("invalid_page");
        }
        return jdbc.sql("select " + COLUMNS + """
                from bill_balance where (:customer = 0 or customer_id = :customer)
                  and (:status = '' or status = :status)
                  and period_start between :start and :end
                  and strpos(lower(concat_ws(' ', number, snapshot->>'customerName', snapshot->>'rentalCode',
                    snapshot->>'machineCode')), lower(:search)) > 0
                order by id desc limit 50 offset :offset
                """).param("customer", customerId == null ? 0L : customerId).param("status", status == null ? "" : status.name())
                .param("start", month == null ? LocalDate.of(1900, 1, 1) : month.atDay(1))
                .param("end", month == null ? LocalDate.of(9999, 12, 31) : month.atEndOfMonth())
                .param("search", clean(search)).param("offset", page * 50).query(Bill.class).list();
    }

    @GetMapping("/{id}")
    Invoice detail(@PathVariable long id) {
        Bill bill = jdbc.sql("select " + COLUMNS + " from bill_balance where id = ?").param(id)
                .query(Bill.class).optional().orElseThrow(Business::missing);
        String snapshot = jdbc.sql("select snapshot::text from bill where id = ?").param(id).query(String.class).single();
        return new Invoice(bill, json.readTree(snapshot), bill.remaining().signum() > 0 && bill.dueOn().isBefore(business.today()));
    }

    @GetMapping("/preview")
    List<BillingService.Preview> preview(@RequestParam(required = false) Long rentalId, @RequestParam(required = false) LocalDate through) {
        LocalDate date = through(through);
        List<Long> rentals = rentalId == null ? billing.rentalIds() : List.of(rentalId);
        return rentals.stream().flatMap(id -> billing.preview(id, date).stream()).toList();
    }

    @PostMapping("/generate")
    GenerationResult generate(@Valid @RequestBody Generation request) {
        LocalDate date = through(request.through());
        if ((request.period() != null && request.rentalId() == null)
                || ((money(request.discount()).signum() > 0 || money(request.additional()).signum() > 0) && request.period() == null)) {
            throw invalid("select_bill_period");
        }
        List<Long> rentals = request.rentalId() == null ? billing.rentalIds() : List.of(request.rentalId());
        List<Long> ids = new ArrayList<>();
        for (long id : rentals) {
            ids.addAll(billing.generate(id, date, request.period(), request.additional(), request.discount()));
        }
        return new GenerationResult(ids);
    }

    @PostMapping("/{id}/cancel")
    Invoice cancel(@PathVariable long id, @Valid @RequestBody Cancellation details) {
        billing.cancelBill(id, clean(details.reason()));
        return detail(id);
    }

    @PostMapping("/{id}/replace")
    Invoice replace(@PathVariable long id, @Valid @RequestBody Correction input) {
        return detail(billing.replaceBill(id, input.rent(), input.additional(), input.discount(), clean(input.reason())));
    }

    private LocalDate through(LocalDate requested) {
        LocalDate date = requested == null ? business.today() : requested;
        if (date.isAfter(business.today())) {
            throw invalid("future_bill_date");
        }
        return date;
    }

    enum Status { UNPAID, PARTIALLY_PAID, PAID, CANCELLED }
    record Bill(long id, String number, long rentalId, long customerId, LocalDate periodStart, LocalDate periodEnd,
            LocalDate generatedOn, LocalDate dueOn, BigDecimal rent, BigDecimal additional, BigDecimal discount,
            BigDecimal tax, BigDecimal total, BigDecimal previousOutstanding, BigDecimal paid, BigDecimal credited,
            BigDecimal remaining, String status, String cancellationReason, Long supersedesId, String correctionReason, String customerName) {}
    record Invoice(Bill bill, JsonNode snapshot, boolean overdue) {}
    record Generation(Long rentalId, LocalDate through, LocalDate period,
            @PositiveOrZero @Digits(integer = 10, fraction = 2) BigDecimal additional,
            @PositiveOrZero @Digits(integer = 10, fraction = 2) BigDecimal discount) {}
    record GenerationResult(List<Long> billIds) {}
    record Cancellation(@NotBlank @Size(max = 500) String reason) {}
    record Correction(@NotNull @PositiveOrZero @Digits(integer = 10, fraction = 2) BigDecimal rent,
            @PositiveOrZero @Digits(integer = 10, fraction = 2) BigDecimal additional,
            @PositiveOrZero @Digits(integer = 10, fraction = 2) BigDecimal discount,
            @NotBlank @Size(max = 500) String reason) {}
}
