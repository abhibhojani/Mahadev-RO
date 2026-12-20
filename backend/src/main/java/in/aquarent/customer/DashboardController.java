package in.aquarent.customer;

import in.aquarent.business.Business;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
class DashboardController {
    private final JdbcClient jdbc;
    private final Business business;

    DashboardController(JdbcClient jdbc, Business business) {
        this.jdbc = jdbc;
        this.business = business;
    }

    @GetMapping("/api/v1/dashboard/summary")
    Summary summary() {
        LocalDate today = business.today();
        return jdbc.sql("""
                with cash as (
                    select coalesce(sum(case when entry_type = 'RECEIPT' then amount else -amount end), 0) as collected
                    from payment where received_on between :start and :today
                ), costs as (
                    select coalesce(sum(e.amount), 0) as expense
                    from expense e join expense_category c on c.code = e.category
                    where not c.capital and e.occurred_on between :start and :today
                ), lifetime as (
                    select
                        (select coalesce(sum(paid), 0) from bill_balance where cancelled_on is null) as collected,
                        (select coalesce(sum(amount), 0) from expense where occurred_on <= :today)
                        + (select coalesce(sum(m.purchase_price), 0) from machine m
                            where not exists (select 1 from expense e where e.machine_id = m.id
                                and e.category = 'MACHINE_PURCHASE' and e.occurred_on <= :today)) as costs
                )
                select (select count(*) from customer) as total_customers,
                    (select count(*) from customer where status = 'ACTIVE') as active_customers,
                    (select count(*) from machine) as total_machines,
                    (select count(*) from machine where status = 'AVAILABLE') as available_machines,
                    (select count(*) from machine where status = 'RENTED') as rented_machines,
                    (select count(*) from machine where status = 'MAINTENANCE') as maintenance_machines,
                    (select coalesce(sum(total - credited), 0) from bill_balance
                        where cancelled_on is null and period_start between :start and :today) as billed_this_month,
                    (select coalesce(sum(paid), 0) from bill_balance
                        where cancelled_on is null and period_start between :start and :today) as collected_for_this_month,
                    (select coalesce(sum(remaining), 0) from bill_balance) as outstanding,
                    (select count(*) from service_record where status in ('PENDING','SCHEDULED','IN_PROGRESS')) as pending_services,
                    (select count(*) from complaint where status <> 'RESOLVED') as pending_complaints,
                    cash.collected as cash_this_month, costs.expense as operating_expenses,
                    cash.collected - costs.expense as estimated_cash_result,
                    lifetime.collected as lifetime_collected, lifetime.costs as lifetime_costs,
                    lifetime.collected - lifetime.costs as lifetime_profit
                from cash cross join costs cross join lifetime
                """).param("start", today.withDayOfMonth(1)).param("today", today).query(Summary.class).single();
    }

    @GetMapping("/api/v1/dashboard/charts")
    Charts charts(@RequestParam(defaultValue = "6") int months) {
        if (months < 1 || months > 24) {
            throw Business.invalid("invalid_reporting_period");
        }
        LocalDate today = business.today();
        var trend = jdbc.sql("""
                with months as (
                    select cast(month as date) as starts, cast(month + interval '1 month' as date) as ends
                    from generate_series(cast(:first as date), cast(:last as date), interval '1 month') month
                )
                select to_char(m.starts, 'YYYY-MM') as month,
                    (select coalesce(sum(total - credited), 0) from bill_balance
                        where cancelled_on is null and period_start >= m.starts and period_start < m.ends) as billed,
                    (select coalesce(sum(paid), 0) from bill_balance
                        where cancelled_on is null and period_start >= m.starts and period_start < m.ends) as collected,
                    (select coalesce(sum(case when entry_type = 'RECEIPT' then amount else -amount end), 0)
                        from payment where received_on >= m.starts and received_on < m.ends) as cash,
                    (select coalesce(sum(e.amount), 0) from expense e join expense_category c on c.code = e.category
                        where not c.capital and e.occurred_on >= m.starts and e.occurred_on < m.ends) as costs,
                    (select count(*) from customer where registration_date < m.ends) as customers
                from months m order by m.starts
                """).param("first", today.withDayOfMonth(1).minusMonths(months - 1L))
                .param("last", today.withDayOfMonth(1)).query(Trend.class).list();
        var stock = jdbc.sql("select status as name, count(*) as value from machine group by status order by status").query(Slice.class).list();
        var aging = jdbc.sql("""
                select case when due_on >= :today then 'CURRENT'
                    when :today - due_on <= 30 then 'DAYS_1_30' when :today - due_on <= 60 then 'DAYS_31_60' else 'DAYS_61_PLUS' end as name,
                    sum(remaining) as value from bill_balance where remaining > 0 group by 1 order by 1
                """).param("today", today).query(Slice.class).list();
        return new Charts(trend, stock, aging);
    }

    @GetMapping("/api/v1/dashboard/activity")
    List<Activity> activity() {
        return jdbc.sql("""
                select event_type, record_type, record_id, created_at from audit_event
                where event_type in ('CUSTOMER_CREATED','PAYMENT_RECORDED','BILL_ISSUED','SERVICE_COMPLETED','RENTAL_TERMINATED')
                order by id desc limit 10
                """).query(Activity.class).list();
    }

    record Summary(long totalCustomers, long activeCustomers, long totalMachines, long availableMachines,
            long rentedMachines, long maintenanceMachines, BigDecimal billedThisMonth, BigDecimal collectedForThisMonth,
            BigDecimal outstanding, long pendingServices, long pendingComplaints, BigDecimal cashThisMonth,
            BigDecimal operatingExpenses, BigDecimal estimatedCashResult, BigDecimal lifetimeCollected,
            BigDecimal lifetimeCosts, BigDecimal lifetimeProfit) {}
    record Trend(String month, BigDecimal billed, BigDecimal collected, BigDecimal cash, BigDecimal costs, long customers) {}
    record Slice(String name, BigDecimal value) {}
    record Charts(List<Trend> trend, List<Slice> stock, List<Slice> aging) {}
    record Activity(String eventType, String recordType, long recordId, OffsetDateTime createdAt) {}
}
