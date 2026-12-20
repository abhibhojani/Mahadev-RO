package in.aquarent.operations;

import static in.aquarent.business.Business.*;

import in.aquarent.business.Business;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.LocalDate;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/complaints")
class ComplaintController {
    private static final String RECORDS = """
            select q.id, q.customer_id, c.full_name as customer_name, q.machine_id, m.code as machine_code, q.category,
                q.description, q.reported_on, q.priority, q.status, q.resolution, q.resolved_on, q.service_id
            from complaint q join customer c on c.id = q.customer_id join machine m on m.id = q.machine_id
            """;
    private final JdbcClient jdbc;
    private final Business business;
    private final ServiceController services;

    ComplaintController(JdbcClient jdbc, Business business, ServiceController services) {
        this.jdbc = jdbc;
        this.business = business;
        this.services = services;
    }

    @GetMapping
    List<Complaint> list(@RequestParam(required = false) Long customerId, @RequestParam(required = false) Status status,
            @RequestParam(defaultValue = "0") @Min(0) @Max(100000) int page) {
        return jdbc.sql(RECORDS + """
                where (:customer = 0 or q.customer_id = :customer) and (:status = '' or q.status = :status)
                order by q.reported_on desc, q.id desc limit 50 offset :offset
                """).param("customer", customerId == null ? 0L : customerId)
                .param("status", status == null ? "" : status.name()).param("offset", page * 50).query(Complaint.class).list();
    }

    @GetMapping("/{id}")
    Complaint detail(@PathVariable long id) {
        return find(id, false);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    Complaint create(@Valid @RequestBody ComplaintInput input) {
        if (input.date().isAfter(business.today())) {
            throw invalid("future_complaint");
        }
        long id = jdbc.sql("""
                insert into complaint (customer_id, machine_id, category, description, reported_on, priority)
                values (?, ?, ?, ?, ?, ?) returning id
                """).params(input.customerId(), input.machineId(), input.category().name(), clean(input.description()),
                        input.date(), input.priority().name()).query(Long.class).single();
        business.audit("COMPLAINT_REPORTED", "complaint", id);
        return detail(id);
    }

    @PostMapping("/{id}/status")
    @Transactional
    Complaint change(@PathVariable long id, @Valid @RequestBody Change input) {
        Complaint complaint = find(id, true);
        if (complaint.status().equals("RESOLVED")) {
            throw conflict("complaint_resolved");
        }
        LocalDate date = input.status() == Status.RESOLVED ? business.today() : null;
        if (date != null && clean(input.resolution()).isEmpty()) {
            throw invalid("resolution_required");
        }
        jdbc.sql("update complaint set status = ?, priority = ?, resolution = ?, resolved_on = ? where id = ?")
                .params(input.status().name(), input.priority().name(), clean(input.resolution()), date, id).update();
        business.audit("COMPLAINT_" + input.status().name(), "complaint", id);
        return detail(id);
    }

    @PostMapping("/{id}/service")
    @Transactional
    Complaint convert(@PathVariable long id, @Valid @RequestBody Convert input) {
        Complaint complaint = find(id, true);
        if (complaint.serviceId() != null) {
            return complaint;
        }
        if (complaint.status().equals("RESOLVED")) {
            throw conflict("complaint_resolved");
        }
        long serviceId = services.schedule(complaint.customerId(), complaint.machineId(), input.category(),
                input.date(), complaint.description());
        jdbc.sql("update complaint set service_id = ?, status = 'IN_PROGRESS' where id = ?")
                .params(serviceId, id).update();
        business.audit("COMPLAINT_SERVICE_SCHEDULED", "complaint", id);
        return detail(id);
    }

    private Complaint find(long id, boolean lock) {
        return jdbc.sql(RECORDS + " where q.id = ?" + (lock ? " for update of q" : ""))
                .param(id).query(Complaint.class).optional().orElseThrow(Business::missing);
    }

    enum Status { PENDING, IN_PROGRESS, RESOLVED }
    enum Priority { LOW, NORMAL, HIGH, URGENT }
    enum Category { LEAK, LOW_FLOW, NOISE, QUALITY, NOT_WORKING, OTHER }
    record ComplaintInput(@Positive long customerId, @Positive long machineId, @NotNull Category category,
            @NotBlank @Size(max = 1000) String description, @NotNull LocalDate date, @NotNull Priority priority) {}
    record Change(@NotNull Status status, @NotNull Priority priority, @Size(max = 1000) String resolution) {}
    record Convert(@NotNull ServiceController.Category category, @NotNull LocalDate date) {}
    record Complaint(long id, long customerId, String customerName, long machineId, String machineCode, String category,
            String description, LocalDate reportedOn, String priority, String status, String resolution, LocalDate resolvedOn,
            Long serviceId) {}
}
