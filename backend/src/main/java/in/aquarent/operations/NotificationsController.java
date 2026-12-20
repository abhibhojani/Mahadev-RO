package in.aquarent.operations;

import in.aquarent.business.Business;
import in.aquarent.billing.BillingService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/notifications")
class NotificationsController {
    private static final String EVENTS = """
            with events as (
                select 'BILL_' || case when due_on < :today then 'OVERDUE:' else 'DUE:' end || id as key,
                    case when due_on < :today then 'BILL_OVERDUE' else 'BILL_DUE' end as kind,
                    number as subject, due_on as due, '/bills/' || id as link
                from bill_balance where remaining > 0 and due_on <= :soon
                union all
                select 'SERVICE_' || case when s.scheduled_on < :today then 'OVERDUE:' else 'DUE:' end || s.id,
                    case when s.scheduled_on < :today then 'SERVICE_OVERDUE' else 'SERVICE_DUE' end,
                    m.code, s.scheduled_on, '/services/' || s.id
                from service_record s join machine m on m.id = s.machine_id
                where s.status in ('PENDING','SCHEDULED','IN_PROGRESS') and s.scheduled_on <= :soon
                union all
                select 'SERVICE_NEXT:' || s.id, 'SERVICE_NEXT', m.code, s.next_service_on, '/services/' || s.id
                from service_record s join machine m on m.id = s.machine_id
                where s.next_service_on between :today and :soon
                  and not exists (select 1 from service_record n where n.machine_id = s.machine_id and n.scheduled_on >= s.next_service_on
                    and n.id <> s.id and n.status <> 'CANCELLED')
                union all
                select 'COMPLAINT:' || id, 'OPEN_COMPLAINT', category, reported_on, '/complaints/' || id
                from complaint where status <> 'RESOLVED'
                union all
                select 'STOCK:' || id, 'LOW_STOCK', name, :today, '/parts/' || id from spare_part where quantity <= minimum_quantity
                union all
                select 'BACKUP:' || id, 'BACKUP_' || status, '', cast(created_at as date), '/settings'
                from (select * from backup_event order by id desc limit 1) backup
            )
            select e.*, r.notification_key is not null as read from events e
                left join notification_read r on r.notification_key = e.key
                cross join business_settings s
            where (not :unread or r.notification_key is null)
              and case when kind like 'BILL_%' then s.rent_reminders
                       when kind like 'SERVICE_%' then s.service_reminders
                       when kind = 'LOW_STOCK' then s.stock_reminders
                       when kind = 'OPEN_COMPLAINT' then s.complaint_reminders else true end
            order by read, due, key limit 100
            """;
    private final JdbcClient jdbc;
    private final Business business;
    private final BillingService billing;

    NotificationsController(JdbcClient jdbc, Business business, BillingService billing) {
        this.jdbc = jdbc;
        this.business = business;
        this.billing = billing;
    }

    @GetMapping
    List<Reminder> reminders(@RequestParam(defaultValue = "false") boolean unread) {
        var reminders = new ArrayList<>(jdbc.sql(EVENTS).param("today", business.today())
                .param("soon", business.today().plusDays(7)).param("unread", unread).query(Reminder.class).list());
        var pending = billing.oldestMissingPeriod(business.today().minusDays(1));
        if (pending.isPresent()) {
            String key = "MISSED_BILLS:" + pending.get().toString().replace("-", "");
            boolean isRead = jdbc.sql("select exists (select 1 from notification_read where notification_key = ?)")
                    .param(key).query(Boolean.class).single();
            if (!unread || !isRead) reminders.add(new Reminder(key, "MISSED_BILLS", "", pending.get(), "/bills/generate", isRead));
        }
        return reminders;
    }

    @PostMapping("/read")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void read(@Valid @RequestBody Read input) {
        jdbc.sql("insert into notification_read (notification_key) values (?) on conflict do nothing").param(input.key()).update();
    }

    record Read(@NotBlank @Pattern(regexp = "[A-Z_]+:[0-9]{1,19}") String key) {}
    record Reminder(String key, String kind, String subject, LocalDate due, String link, boolean read) {}
}
