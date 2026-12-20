package in.aquarent.customer;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import in.aquarent.business.Business;
import java.net.URI;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/customers")
class CustomerController {
    private static final int PAGE_SIZE = 25;
    private static final String COLUMNS = """
            id, code, full_name, mobile, alternate_mobile, house, building, street, area, city, pin_code,
            notes, registration_date, status, maps_link
            """;
    private static final String PHONE = "(?:\\+91)?[0-9]{10}";

    private final JdbcClient jdbc;
    private final ZoneId timezone;
    private final Business business;

    CustomerController(JdbcClient jdbc, Business business, @Value("${business.timezone}") String timezone) {
        this.jdbc = jdbc;
        this.business = business;
        this.timezone = ZoneId.of(timezone);
    }

    @GetMapping
    CustomerPage list(@RequestParam(defaultValue = "") String search, @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "") String area, @RequestParam(required = false) Status status,
            @RequestParam(defaultValue = "RECENT") Sort sort, @RequestParam(required = false) Boolean outstanding) {
        if (search.length() > 120 || area.length() > 100 || page < 0 || page > 100_000) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        List<Customer> customers = jdbc.sql("select " + COLUMNS + """
                from customer
                where ((:status = '' and status <> 'ARCHIVED') or status = :status)
                  and (:area = '' or lower(area) = lower(:area))
                  and (:dues = '' or (exists (select 1 from bill_balance b where b.customer_id = customer.id and b.remaining > 0))
                    = (:dues = 'TRUE'))
                  and strpos(lower(concat_ws(' ', code, full_name, mobile, alternate_mobile, house,
                      building, street, area, city, pin_code)), lower(:search)) > 0
                order by
                """ + sort.order + " limit :limit offset :offset")
                .param("search", search.strip())
                .param("area", area.strip())
                .param("status", status == null ? "" : status.name())
                .param("dues", outstanding == null ? "" : outstanding ? "TRUE" : "FALSE")
                .param("limit", PAGE_SIZE + 1)
                .param("offset", page * PAGE_SIZE)
                .query(Customer.class).list();
        boolean hasNext = customers.size() > PAGE_SIZE;
        return new CustomerPage(hasNext ? customers.subList(0, PAGE_SIZE) : customers, page, hasNext);
    }

    @GetMapping("/{id}")
    Customer detail(@PathVariable long id) {
        return jdbc.sql("select " + COLUMNS + " from customer where id = ?").param(id)
                .query(Customer.class).optional().orElseThrow(Business::missing);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    Customer create(@Valid @RequestBody NewCustomer customer) {
        var record = jdbc.sql("""
                insert into customer (full_name, mobile, alternate_mobile, house, building, street, area, city, pin_code,
                    notes, maps_link, registration_date)
                values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                returning
                """ + COLUMNS)
                .params(customer.fullName().strip(), customer.mobile(), clean(customer.alternateMobile()),
                        clean(customer.house()), clean(customer.building()), clean(customer.street()), clean(customer.area()),
                        clean(customer.city()), clean(customer.pinCode()), clean(customer.notes()),
                        mapsLink(customer.mapsLink()), LocalDate.now(timezone))
                .query(Customer.class).single();
        business.audit("CUSTOMER_CREATED", "customer", record.id());
        return record;
    }

    @PutMapping("/{id}")
    @Transactional
    Customer update(@PathVariable long id, @Valid @RequestBody NewCustomer customer) {
        business.lockCustomer(id);
        var record = jdbc.sql("""
                update customer set full_name = ?, mobile = ?, alternate_mobile = ?, house = ?, building = ?, street = ?,
                    area = ?, city = ?, pin_code = ?, notes = ?, maps_link = ? where id = ? returning
                """ + COLUMNS)
                .params(customer.fullName().strip(), customer.mobile(), clean(customer.alternateMobile()), clean(customer.house()),
                        clean(customer.building()), clean(customer.street()), clean(customer.area()), clean(customer.city()),
                        clean(customer.pinCode()), clean(customer.notes()), mapsLink(customer.mapsLink()), id)
                .query(Customer.class).single();
        business.audit("CUSTOMER_UPDATED", "customer", id);
        return record;
    }

    @PostMapping("/{id}/status")
    @Transactional
    Customer status(@PathVariable long id, @Valid @RequestBody StatusChange change) {
        business.lockCustomer(id);
        if (change.status() != Status.ACTIVE && jdbc.sql("""
                select exists (select 1 from rental_agreement where customer_id = ? and status <> 'TERMINATED')
                """).param(id).query(Boolean.class).single()) {
            throw Business.conflict("customer_has_rental");
        }
        jdbc.sql("update customer set status = ? where id = ?").params(change.status().name(), id).update();
        business.audit("CUSTOMER_" + change.status().name(), "customer", id);
        return detail(id);
    }

    @GetMapping("/{id}/activity")
    List<Activity> activity(@PathVariable long id) {
        detail(id);
        return jdbc.sql("""
                select event_type, created_at from audit_event
                where (record_type = 'customer' and record_id = :customer)
                   or (record_type = 'rental' and record_id in (select id from rental_agreement where customer_id = :customer))
                order by id desc limit 50
                """).param("customer", id).query(Activity.class).list();
    }

    private static String mapsLink(String value) {
        String url = clean(value);
        if (url.isEmpty()) {
            return url;
        }
        try {
            URI parsed = URI.create(url);
            if ("https".equalsIgnoreCase(parsed.getScheme()) && parsed.getHost() != null && parsed.getUserInfo() == null) {
                return url;
            }
        } catch (IllegalArgumentException ignored) {
            // Report the invalid field without including its contents.
        }
        throw Business.invalid("invalid_maps_link");
    }

    private static String clean(String value) {
        return value == null ? "" : value.strip();
    }

    record NewCustomer(@NotBlank @Size(max = 120) String fullName,
            @NotBlank @Pattern(regexp = PHONE) String mobile,
            @Pattern(regexp = "(?:" + PHONE + ")?") String alternateMobile,
            @Size(max = 60) String house, @Size(max = 120) String building, @Size(max = 160) String street,
            @Size(max = 100) String area, @Size(max = 100) String city,
            @Pattern(regexp = "(?:[0-9]{6})?") String pinCode, @Size(max = 1000) String notes,
            @Size(max = 500) String mapsLink) {}

    record Customer(long id, String code, String fullName, String mobile, String alternateMobile,
            String house, String building, String street, String area, String city, String pinCode, String notes,
            LocalDate registrationDate, String status, String mapsLink) {}

    record CustomerPage(List<Customer> items, int page, boolean hasNext) {}
    enum Status { ACTIVE, INACTIVE, ARCHIVED }
    enum Sort {
        RECENT("registration_date desc, id desc"), NAME("lower(full_name), id"),
        BALANCE("(select coalesce(sum(remaining), 0) from bill_balance b where b.customer_id = customer.id) desc, id desc");
        private final String order;
        Sort(String order) { this.order = order; }
    }
    record StatusChange(@jakarta.validation.constraints.NotNull Status status) {}
    record Activity(String eventType, java.time.OffsetDateTime createdAt) {}
}
