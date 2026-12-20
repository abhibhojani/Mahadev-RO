package in.aquarent.business;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

@Component
public class Business {
    private final JdbcClient jdbc;
    private final ZoneId zone;

    public Business(JdbcClient jdbc, @Value("${business.timezone}") String timezone) {
        this.jdbc = jdbc;
        this.zone = ZoneId.of(timezone);
    }

    public LocalDate today() {
        return LocalDate.now(zone);
    }

    public void audit(String action, String type, long id) {
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        jdbc.sql("insert into audit_event (actor, event_type, record_type, record_id) values (?, ?, ?, ?)")
                .params(authentication == null ? "system" : authentication.getName(), action, type, id).update();
    }

    public String lockCustomer(long id) {
        return jdbc.sql("select status from customer where id = ? for update")
                .param(id).query(String.class).optional().orElseThrow(Business::missing);
    }

    public static String clean(String value) {
        return value == null ? "" : value.strip();
    }

    public static BigDecimal money(BigDecimal value) {
        return value == null ? BigDecimal.ZERO.setScale(2) : value.setScale(2);
    }

    public static ResponseStatusException missing() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND);
    }

    public static ResponseStatusException invalid(String code) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, code);
    }

    public static ResponseStatusException conflict(String code) {
        return new ResponseStatusException(HttpStatus.CONFLICT, code);
    }
}
