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
@RequestMapping("/api/v1/parts")
class PartsController {
    private final JdbcClient jdbc;
    private final Business business;
    private final StockLedger stock;

    PartsController(JdbcClient jdbc, Business business, StockLedger stock) {
        this.jdbc = jdbc;
        this.business = business;
        this.stock = stock;
    }

    @GetMapping
    List<Part> list(@RequestParam(defaultValue = "") @Size(max = 120) String search,
            @RequestParam(defaultValue = "false") boolean lowStock, @RequestParam(defaultValue = "0") @Min(0) @Max(100000) int page) {
        return jdbc.sql("""
                select * from spare_part where (not :low or quantity <= minimum_quantity)
                  and strpos(lower(concat_ws(' ', code, name, supplier)), lower(:search)) > 0
                order by lower(name), id limit 50 offset :offset
                """).param("low", lowStock).param("search", clean(search)).param("offset", page * 50).query(Part.class).list();
    }

    @GetMapping("/{id}")
    Part detail(@PathVariable long id) {
        return jdbc.sql("select * from spare_part where id = ?").param(id).query(Part.class)
                .optional().orElseThrow(Business::missing);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    Part create(@Valid @RequestBody PartInput input) {
        var part = jdbc.sql("""
                insert into spare_part (name, category, unit, unit_cost, minimum_quantity, supplier)
                values (?, ?, ?, ?, ?, ?) returning *
                """).params(clean(input.name()), input.category().name(), clean(input.unit()), money(input.unitCost()),
                        input.minimumQuantity(), clean(input.supplier())).query(Part.class).single();
        business.audit("PART_CREATED", "part", part.id());
        return part;
    }

    @PutMapping("/{id}")
    @Transactional
    Part update(@PathVariable long id, @Valid @RequestBody PartInput input) {
        var part = jdbc.sql("""
                update spare_part set name = ?, category = ?, unit = ?, unit_cost = ?, minimum_quantity = ?, supplier = ?
                where id = ? returning *
                """).params(clean(input.name()), input.category().name(), clean(input.unit()), money(input.unitCost()),
                        input.minimumQuantity(), clean(input.supplier()), id).query(Part.class).optional().orElseThrow(Business::missing);
        business.audit("PART_UPDATED", "part", id);
        return part;
    }

    @GetMapping("/{id}/movements")
    List<StockLedger.Movement> movements(@PathVariable long id,
            @RequestParam(defaultValue = "0") @Min(0) @Max(100000) int page) {
        detail(id);
        return jdbc.sql("""
                select id, part_id, service_id, entry_type, quantity, unit_cost, occurred_on, reason
                from stock_transaction where part_id = ? order by id desc limit 50 offset ?
                """).params(id, page * 50).query(StockLedger.Movement.class).list();
    }

    @PostMapping("/{id}/movements")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    StockLedger.Movement move(@PathVariable long id, @Valid @RequestBody MovementInput input,
            @RequestHeader("Idempotency-Key") UUID key) {
        if (input.date().isAfter(business.today()) || input.quantity() == 0
                || (input.type() != StockLedger.Type.CORRECTION && input.quantity() < 0)) {
            throw invalid("invalid_stock_movement");
        }
        int quantity = switch (input.type()) {
            case PURCHASE, CORRECTION -> input.quantity();
            case USAGE, DAMAGE -> -input.quantity();
        };
        return stock.move(id, null, input.type(), quantity, money(input.unitCost()), input.date(), clean(input.reason()), key);
    }

    enum Category { SEDIMENT, CARBON, MEMBRANE, PUMP, PIPE, CONNECTOR, ELECTRICAL, OTHER }
    record PartInput(@NotBlank @Size(max = 120) String name, @NotNull Category category,
            @NotBlank @Size(max = 24) String unit, @PositiveOrZero @Digits(integer = 10, fraction = 2) BigDecimal unitCost,
            @PositiveOrZero int minimumQuantity, @Size(max = 160) String supplier) {}
    record Part(long id, String code, String name, String category, int quantity, String unit,
            BigDecimal unitCost, int minimumQuantity, String supplier) {}
    record MovementInput(@NotNull StockLedger.Type type, @Min(-1_000_000) @Max(1_000_000) int quantity,
            @PositiveOrZero @Digits(integer = 10, fraction = 2) BigDecimal unitCost,
            @NotNull LocalDate date, @NotBlank @Size(max = 500) String reason) {}
}
