package in.aquarent.inventory;

import static in.aquarent.business.Business.*;

import in.aquarent.business.Business;
import in.aquarent.documents.DocumentImages;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.io.IOException;
import java.net.URI;
import java.time.LocalDate;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/machines")
class MachineController {
    private static final String COLUMNS = "id, code, brand, model, serial_number, purchase_date, purchase_price, condition, status, notes, service_interval_days";
    private final JdbcClient jdbc;
    private final Business business;

    MachineController(JdbcClient jdbc, Business business) {
        this.jdbc = jdbc;
        this.business = business;
    }

    @GetMapping
    List<Machine> list(@RequestParam(defaultValue = "") @Size(max = 120) String search,
            @RequestParam(required = false) Status status, @RequestParam(defaultValue = "0") int page) {
        if (page < 0 || page > 100_000) {
            throw invalid("invalid_page");
        }
        return jdbc.sql("""
                select %s
                from machine
                where (:status = '' or status = :status)
                  and strpos(lower(concat_ws(' ', code, brand, model, serial_number)), lower(:search)) > 0
                order by id desc limit 50 offset :offset
                """.formatted(COLUMNS)).param("search", search.strip()).param("status", status == null ? "" : status.name())
                .param("offset", page * 50).query(Machine.class).list();
    }

    @GetMapping("/{id}")
    Machine detail(@PathVariable long id) {
        return find(id, false);
    }

    @GetMapping(value = "/{id}/qr", produces = MediaType.IMAGE_PNG_VALUE)
    byte[] qr(@PathVariable long id, @RequestParam @Size(max = 240) String origin) throws IOException {
        detail(id);
        try {
            URI uri = URI.create(origin);
            if (("http".equals(uri.getScheme()) || "https".equals(uri.getScheme())) && uri.getHost() != null && uri.getUserInfo() == null
                    && (uri.getPath().isEmpty() || uri.getPath().equals("/")) && uri.getQuery() == null && uri.getFragment() == null) {
                return DocumentImages.png(DocumentImages.qr(uri.resolve("/machines/" + id).toString(), 320));
            }
        } catch (IllegalArgumentException ignored) {
            // Origins are used as QR payloads, not fetched by the server.
        }
        throw invalid("invalid_qr_origin");
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    Machine create(@Valid @RequestBody MachineInput input) {
        validate(input, false);
        var machine = jdbc.sql("""
                insert into machine (brand, model, serial_number, purchase_date, purchase_price, condition, status, notes, service_interval_days)
                values (?, ?, nullif(?, ''), ?, ?, ?, ?, ?, ?) returning
                """ + COLUMNS).params(values(input, input.status() == null ? Status.AVAILABLE : input.status()))
                .query(Machine.class).single();
        business.audit("MACHINE_CREATED", "machine", machine.id());
        return machine;
    }

    @PutMapping("/{id}")
    @Transactional
    Machine update(@PathVariable long id, @Valid @RequestBody MachineInput input) {
        Machine previous = find(id, true);
        boolean rented = previous.status().equals("RENTED");
        validate(input, rented);
        Status status = rented || input.status() == null ? Status.valueOf(previous.status()) : input.status();
        var machine = jdbc.sql("""
                update machine set brand = ?, model = ?, serial_number = nullif(?, ''), purchase_date = ?,
                    purchase_price = ?, condition = ?, status = ?, notes = ?, service_interval_days = ? where id = ? returning
                """ + COLUMNS).params(values(input, status)).param(id).query(Machine.class).single();
        business.audit("MACHINE_UPDATED", "machine", id);
        return machine;
    }

    private Machine find(long id, boolean lock) {
        return jdbc.sql("select " + COLUMNS + " from machine where id = ?" + (lock ? " for update" : ""))
                .param(id).query(Machine.class).optional().orElseThrow(Business::missing);
    }

    private void validate(MachineInput input, boolean rented) {
        if (input.purchaseDate() != null && input.purchaseDate().isAfter(business.today())) {
            throw invalid("future_purchase");
        }
        if (input.status() != null && (input.status() == Status.RENTED) != rented) {
            throw conflict("machine_assignment_controls_status");
        }
    }

    private Object[] values(MachineInput input, Status status) {
        return new Object[]{clean(input.brand()), clean(input.model()), clean(input.serialNumber()), input.purchaseDate(),
                money(input.purchasePrice()), clean(input.condition()), status.name(), clean(input.notes()), input.serviceIntervalDays()};
    }

    enum Status { AVAILABLE, RENTED, MAINTENANCE, DAMAGED, RETIRED }
    record MachineInput(@NotBlank @Size(max = 100) String brand, @NotBlank @Size(max = 100) String model,
            @Size(max = 100) String serialNumber, LocalDate purchaseDate,
            @PositiveOrZero @Digits(integer = 10, fraction = 2) BigDecimal purchasePrice,
            @Size(max = 120) String condition, Status status, @Size(max = 1000) String notes,
            @jakarta.validation.constraints.Min(1) @jakarta.validation.constraints.Max(3650) Integer serviceIntervalDays) {}
    record Machine(long id, String code, String brand, String model, String serialNumber, LocalDate purchaseDate,
            BigDecimal purchasePrice, String condition, String status, String notes, Integer serviceIntervalDays) {}
}
