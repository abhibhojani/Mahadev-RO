package in.aquarent.billing;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

@Component
class Ledger {
    private final JdbcClient jdbc;

    Ledger(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    BigDecimal outstanding(long customer) {
        return jdbc.sql("select coalesce(sum(remaining), 0) from bill_balance where customer_id = ?")
                .param(customer).query(BigDecimal.class).single();
    }

    BigDecimal advance(long customer) {
        return jdbc.sql("select coalesce(sum(credit), 0) from receipt_balance where customer_id = ?")
                .param(customer).query(BigDecimal.class).single();
    }

    List<Due> dues(long customer) {
        return jdbc.sql("""
                select id, number, due_on, remaining from bill_balance where customer_id = ? and remaining > 0
                order by due_on, period_start, id
                """).param(customer).query(Due.class).list();
    }

    void applyAdvances(long customer) {
        List<Credit> credits = jdbc.sql("""
                select id, credit from receipt_balance where customer_id = ? and credit > 0 order by received_on, id
                """).param(customer).query(Credit.class).list();
        for (Credit credit : credits) {
            BigDecimal available = credit.credit();
            for (Due due : dues(customer)) {
                BigDecimal amount = available.min(due.remaining());
                allocate(credit.id(), credit.id(), due.id(), amount);
                available = available.subtract(amount);
                if (available.signum() == 0) {
                    break;
                }
            }
        }
    }

    void allocate(long receipt, long event, long bill, BigDecimal amount) {
        jdbc.sql("insert into payment_allocation (payment_id, event_payment_id, bill_id, amount) values (?, ?, ?, ?)")
                .params(receipt, event, bill, amount).update();
    }

    void releaseExcess(long bill, BigDecimal excess) {
        List<Applied> applied = jdbc.sql("""
                select payment_id as id, sum(amount) as amount from payment_allocation where bill_id = ?
                group by payment_id having sum(amount) > 0 order by payment_id desc
                """).param(bill).query(Applied.class).list();
        for (Applied entry : applied) {
            if (excess.signum() == 0) {
                return;
            }
            BigDecimal release = entry.amount().min(excess);
            allocate(entry.id(), entry.id(), bill, release.negate());
            excess = excess.subtract(release);
        }
        if (excess.signum() != 0) {
            throw new IllegalStateException("Bill credit exceeds releasable allocations");
        }
    }

    record Due(long id, String number, LocalDate dueOn, BigDecimal remaining) {}
    private record Credit(long id, BigDecimal credit) {}
    private record Applied(long id, BigDecimal amount) {}
}
