package in.aquarent.billing;

import in.aquarent.business.Business;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.time.OffsetDateTime;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/settings")
class PreferencesController {
    private final JdbcClient jdbc;
    private final Business business;

    PreferencesController(JdbcClient jdbc, Business business) {
        this.jdbc = jdbc;
        this.business = business;
    }

    @GetMapping("/messages")
    List<Template> messages() {
        return jdbc.sql("select kind, locale, body from message_template order by kind, locale").query(Template.class).list();
    }

    @PutMapping("/messages/{kind}/{locale}")
    @Transactional
    Template message(@PathVariable Kind kind, @PathVariable Locale locale, @Valid @RequestBody Message input) {
        long id = jdbc.sql("select id from business_settings").query(Long.class).single();
        var updated = jdbc.sql("""
                update message_template set body = ? where kind = ? and locale = ? returning kind, locale, body
                """).params(input.body().strip(), kind.name(), locale.name()).query(Template.class).single();
        business.audit("MESSAGE_TEMPLATE_UPDATED", "settings", id);
        return updated;
    }

    @GetMapping("/reminders")
    Reminders reminders() {
        return jdbc.sql("select rent_reminders, service_reminders, stock_reminders, complaint_reminders from business_settings")
                .query(Reminders.class).single();
    }

    @PutMapping("/reminders")
    @Transactional
    Reminders reminders(@RequestBody Reminders input) {
        long id = jdbc.sql("""
                update business_settings set rent_reminders = ?, service_reminders = ?, stock_reminders = ?, complaint_reminders = ?
                returning id
                """).params(input.rentReminders(), input.serviceReminders(), input.stockReminders(), input.complaintReminders())
                .query(Long.class).single();
        business.audit("REMINDERS_UPDATED", "settings", id);
        return reminders();
    }

    @GetMapping("/backups")
    List<BackupStatus> backups() {
        return jdbc.sql("select id, status, created_at from backup_event order by id desc limit 20").query(BackupStatus.class).list();
    }

    enum Kind { RENT_DUE, RENT_OVERDUE, PAYMENT_CONFIRMATION, SERVICE_REMINDER, SERVICE_COMPLETION, RENTAL_CANCELLATION }
    enum Locale { en, gu }
    record Message(@NotBlank @Size(max = 700) String body) {}
    record Template(String kind, String locale, String body) {}
    record Reminders(boolean rentReminders, boolean serviceReminders, boolean stockReminders, boolean complaintReminders) {}
    record BackupStatus(long id, String status, OffsetDateTime createdAt) {}
}
