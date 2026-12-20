package in.aquarent.operations;

import static in.aquarent.business.Business.*;

import in.aquarent.business.Business;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/services")
class ServiceController {
    private static final String RECORDS = """
            select s.id, s.customer_id, c.full_name as customer_name, s.machine_id, m.code as machine_code, s.category,
                s.scheduled_on, s.completed_on, s.status, s.expense, s.customer_charge, s.tds_before, s.tds_after,
                s.notes, s.next_service_on
            from service_record s join customer c on c.id = s.customer_id join machine m on m.id = s.machine_id
            """;
    private final JdbcClient jdbc;
    private final Business business;
    private final StockLedger stock;

    ServiceController(JdbcClient jdbc, Business business, StockLedger stock) {
        this.jdbc = jdbc;
        this.business = business;
        this.stock = stock;
    }

    @GetMapping
    List<ServiceRecord> list(@RequestParam(required = false) Long customerId, @RequestParam(required = false) Long machineId,
            @RequestParam(required = false) Status status, @RequestParam(defaultValue = "false") boolean overdue,
            @RequestParam(defaultValue = "0") @Min(0) @Max(100000) int page) {
        return jdbc.sql(RECORDS + """
                where (:customer = 0 or s.customer_id = :customer) and (:machine = 0 or s.machine_id = :machine)
                  and (:status = '' or s.status = :status)
                  and (not :overdue or (s.scheduled_on < :today and s.status in ('PENDING','SCHEDULED','IN_PROGRESS')))
                order by s.scheduled_on desc, s.id desc limit 50 offset :offset
                """).param("customer", customerId == null ? 0L : customerId)
                .param("machine", machineId == null ? 0L : machineId).param("status", status == null ? "" : status.name())
                .param("overdue", overdue).param("today", business.today()).param("offset", page * 50).query(ServiceRecord.class).list();
    }

    @GetMapping("/{id}")
    ServiceDetail detail(@PathVariable long id) {
        var service = find(id, false);
        List<UsedPart> parts = jdbc.sql("""
                select s.part_id, p.name, -s.quantity as quantity, s.unit_cost
                from stock_transaction s join spare_part p on p.id = s.part_id where s.service_id = ? order by p.name
                """).param(id).query(UsedPart.class).list();
        return new ServiceDetail(service, parts);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    ServiceDetail create(@Valid @RequestBody Schedule input) {
        return detail(schedule(input.customerId(), input.machineId(), input.category(), input.date(), input.notes()));
    }

    long schedule(long customer, long machine, Category category, LocalDate date, String notes) {
        long id = jdbc.sql("""
                insert into service_record (customer_id, machine_id, category, scheduled_on, notes)
                values (?, ?, ?, ?, ?) returning id
                """).params(customer, machine, category.name(), date, clean(notes)).query(Long.class).single();
        business.audit("SERVICE_SCHEDULED", "service", id);
        return id;
    }

    @PostMapping("/{id}/schedule")
    @Transactional
    ServiceDetail reschedule(@PathVariable long id, @Valid @RequestBody Reschedule input) {
        assertOpen(find(id, true));
        jdbc.sql("update service_record set scheduled_on = ?, status = 'SCHEDULED' where id = ?")
                .params(input.date(), id).update();
        business.audit("SERVICE_RESCHEDULED", "service", id);
        return detail(id);
    }

    @PostMapping("/{id}/status")
    @Transactional
    ServiceDetail status(@PathVariable long id, @Valid @RequestBody ChangeStatus input) {
        ServiceRecord record = find(id, true);
        if (record.status().equals(input.status().name())) {
            return detail(id);
        }
        assertOpen(record);
        jdbc.sql("update service_record set status = ? where id = ?").params(input.status().name(), id).update();
        business.audit("SERVICE_" + input.status().name(), "service", id);
        return detail(id);
    }

    @PostMapping("/{id}/complete")
    @Transactional
    ServiceDetail complete(@PathVariable long id, @Valid @RequestBody Completion input,
            @RequestHeader("Idempotency-Key") UUID key) {
        ServiceRecord record = find(id, true);
        var previous = jdbc.sql("select id from service_record where completion_key = ?").param(key).query(Long.class).optional();
        if (previous.isPresent()) {
            if (previous.get() != id) {
                throw conflict("idempotency_conflict");
            }
            return detail(id);
        }
        assertOpen(record);
        if (input.date().isAfter(business.today()) || (input.nextServiceOn() != null && !input.nextServiceOn().isAfter(input.date()))) {
            throw invalid("invalid_service_dates");
        }
        List<PartUse> usage = input.parts() == null ? List.of() : input.parts().stream()
                .sorted(Comparator.comparingLong(PartUse::partId)).toList();
        if (usage.stream().map(PartUse::partId).distinct().count() != usage.size()) {
            throw invalid("duplicate_part");
        }
        for (PartUse part : usage) {
            stock.move(part.partId(), id, StockLedger.Type.USAGE, -part.quantity(), null, input.date(), "Service completion", null);
        }
        BigDecimal cost = money(input.expense());
        LocalDate nextService = input.nextServiceOn();
        if (nextService == null) {
            nextService = jdbc.sql("select service_interval_days from machine where id = ?")
                    .param(record.machineId()).query(Integer.class).optional().map(days -> input.date().plusDays(days)).orElse(null);
        }
        jdbc.sql("""
                update service_record set status = 'COMPLETED', completed_on = ?, expense = ?, customer_charge = ?,
                    tds_before = ?, tds_after = ?, notes = ?, next_service_on = ?, completion_key = ? where id = ?
                """).params(input.date(), cost, money(input.customerCharge()), input.tdsBefore(), input.tdsAfter(),
                        clean(input.notes()), nextService, key, id).update();
        if (cost.signum() > 0) {
            jdbc.sql("""
                    insert into expense (category, amount, occurred_on, description, machine_id, service_id)
                    values ('REPAIR', ?, ?, 'Service cost', ?, ?)
                    """).params(cost, input.date(), record.machineId(), id).update();
        }
        business.audit("SERVICE_COMPLETED", "service", id);
        return detail(id);
    }

    private ServiceRecord find(long id, boolean lock) {
        return jdbc.sql(RECORDS + " where s.id = ?" + (lock ? " for update of s" : ""))
                .param(id).query(ServiceRecord.class).optional().orElseThrow(Business::missing);
    }

    private static void assertOpen(ServiceRecord service) {
        if (service.status().equals("COMPLETED") || service.status().equals("CANCELLED")) {
            throw conflict("service_closed");
        }
    }

    enum Category { GENERAL, SEDIMENT, CARBON, MEMBRANE, PUMP, LEAK, INSTALLATION, UNINSTALLATION, OTHER }
    enum Status { PENDING, SCHEDULED, IN_PROGRESS, COMPLETED, CANCELLED }
    enum OpenChange { PENDING, SCHEDULED, IN_PROGRESS, CANCELLED }
    record Schedule(@Positive long customerId, @Positive long machineId, @NotNull Category category,
            @NotNull LocalDate date, @Size(max = 1000) String notes) {}
    record Reschedule(@NotNull LocalDate date) {}
    record ChangeStatus(@NotNull OpenChange status) {}
    record PartUse(@Positive long partId, @Min(1) @Max(100_000) int quantity) {}
    record Completion(@NotNull LocalDate date, @PositiveOrZero @Digits(integer = 10, fraction = 2) BigDecimal expense,
            @PositiveOrZero @Digits(integer = 10, fraction = 2) BigDecimal customerCharge, @Min(0) @Max(100_000) Integer tdsBefore,
            @Min(0) @Max(100_000) Integer tdsAfter, LocalDate nextServiceOn, @Size(max = 1000) String notes,
            @Size(max = 30) List<@NotNull @Valid PartUse> parts) {}
    record ServiceRecord(long id, long customerId, String customerName, long machineId, String machineCode, String category,
            LocalDate scheduledOn, LocalDate completedOn, String status, BigDecimal expense, BigDecimal customerCharge,
            Integer tdsBefore, Integer tdsAfter, String notes, LocalDate nextServiceOn) {}
    record UsedPart(long partId, String name, int quantity, BigDecimal unitCost) {}
    record ServiceDetail(ServiceRecord service, List<UsedPart> parts) {}
}
