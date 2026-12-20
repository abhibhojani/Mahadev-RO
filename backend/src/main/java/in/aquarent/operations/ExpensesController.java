package in.aquarent.operations;

import static in.aquarent.business.Business.*;

import in.aquarent.business.Business;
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
@RequestMapping("/api/v1/expenses")
class ExpensesController {
    private static final String EXPENSES = """
            select e.id, e.category, e.amount, e.occurred_on, e.description, e.machine_id, e.service_id,
                e.stock_transaction_id, e.supplier, c.capital
            from expense e join expense_category c on c.code = e.category
            """;
    private final JdbcClient jdbc;
    private final Business business;

    ExpensesController(JdbcClient jdbc, Business business) {
        this.jdbc = jdbc;
        this.business = business;
    }

    @GetMapping
    List<Expense> list(@RequestParam(required = false) LocalDate from, @RequestParam(required = false) LocalDate to,
            @RequestParam(required = false) Long machineId, @RequestParam(defaultValue = "") @Size(max = 120) String search,
            @RequestParam(required = false) Category category, @RequestParam(defaultValue = "0") @Min(0) @Max(100000) int page) {
        return jdbc.sql(EXPENSES + """
                where e.occurred_on between :from and :to and (:machine = 0 or e.machine_id = :machine)
                  and (:category = '' or e.category = :category)
                  and strpos(lower(concat_ws(' ', e.description, e.supplier)), lower(:search)) > 0
                order by e.occurred_on desc, e.id desc limit 50 offset :offset
                """).param("from", from == null ? LocalDate.of(1900, 1, 1) : from)
                .param("to", to == null ? business.today() : to).param("machine", machineId == null ? 0L : machineId)
                .param("category", category == null ? "" : category.name()).param("search", clean(search))
                .param("offset", page * 50).query(Expense.class).list();
    }

    @GetMapping("/{id}")
    Expense detail(@PathVariable long id) {
        return jdbc.sql(EXPENSES + " where e.id = ?").param(id).query(Expense.class)
                .optional().orElseThrow(Business::missing);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    Expense create(@Valid @RequestBody ExpenseInput input, @RequestHeader("Idempotency-Key") UUID key) {
        var previous = jdbc.sql("select id from expense where idempotency_key = ?").param(key).query(Long.class).optional();
        if (previous.isPresent()) {
            Expense record = detail(previous.get());
            if (!record.description().equals(clean(input.description())) || record.amount().compareTo(input.amount()) != 0
                    || !record.occurredOn().equals(input.date()) || !record.category().equals(input.category().name())) {
                throw conflict("idempotency_conflict");
            }
            return record;
        }
        Long machine = validate(input);
        long id = jdbc.sql("""
                insert into expense (category, amount, occurred_on, description, machine_id, service_id, supplier, idempotency_key)
                values (?, ?, ?, ?, ?, ?, ?, ?) returning id
                """).params(input.category().name(), money(input.amount()), input.date(), clean(input.description()),
                        machine, input.serviceId(), clean(input.supplier()), key).query(Long.class).single();
        business.audit("EXPENSE_RECORDED", "expense", id);
        return detail(id);
    }

    @PutMapping("/{id}")
    @Transactional
    Expense correct(@PathVariable long id, @Valid @RequestBody ExpenseInput input) {
        jdbc.sql("select id from expense where id = ? for update").param(id).query(Long.class).optional()
                .orElseThrow(Business::missing);
        Expense previous = detail(id);
        if (previous.serviceId() != null || previous.stockTransactionId() != null || input.serviceId() != null) {
            throw conflict("linked_expense");
        }
        if (clean(input.correctionReason()).isEmpty()) {
            throw invalid("correction_reason_required");
        }
        Long machine = validate(input);
        jdbc.sql("""
                insert into expense_revision (expense_id, previous_data, reason)
                select id, to_jsonb(e) - 'idempotency_key', ? from expense e where id = ?
                """).params(clean(input.correctionReason()), id).update();
        jdbc.sql("""
                update expense set category = ?, amount = ?, occurred_on = ?, description = ?, machine_id = ?, supplier = ? where id = ?
                """).params(input.category().name(), money(input.amount()), input.date(), clean(input.description()),
                        machine, clean(input.supplier()), id).update();
        business.audit("EXPENSE_CORRECTED", "expense", id);
        return detail(id);
    }

    private Long validate(ExpenseInput input) {
        if (input.date().isAfter(business.today())) {
            throw invalid("future_expense");
        }
        if (input.serviceId() == null) {
            return input.machineId();
        }
        long machine = jdbc.sql("select machine_id from service_record where id = ? and status = 'COMPLETED' for update")
                .param(input.serviceId()).query(Long.class).optional().orElseThrow(() -> conflict("service_not_completed"));
        if (input.machineId() != null && input.machineId() != machine) {
            throw invalid("expense_wrong_machine");
        }
        return machine;
    }

    enum Category { MACHINE_PURCHASE, FILTERS, PARTS, REPAIR, INSTALLATION, TRANSPORT, FUEL, EQUIPMENT, MARKETING, OTHER }
    record Expense(long id, String category, BigDecimal amount, LocalDate occurredOn, String description, Long machineId,
            Long serviceId, Long stockTransactionId, String supplier, boolean capital) {}
    record ExpenseInput(@NotNull Category category, @NotNull @Positive @Digits(integer = 10, fraction = 2) BigDecimal amount,
            @NotNull LocalDate date, @NotBlank @Size(max = 500) String description, @Positive Long machineId,
            @Positive Long serviceId, @Size(max = 160) String supplier, @Size(max = 500) String correctionReason) {}
}
