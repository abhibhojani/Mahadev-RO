package in.aquarent.operations;

import static in.aquarent.business.Business.*;

import in.aquarent.business.Business;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

@Component
class StockLedger {
    private static final String COLUMNS = "id, part_id, service_id, entry_type, quantity, unit_cost, occurred_on, reason";
    private final JdbcClient jdbc;
    private final Business business;

    StockLedger(JdbcClient jdbc, Business business) {
        this.jdbc = jdbc;
        this.business = business;
    }

    Movement move(long partId, Long serviceId, Type type, int change, BigDecimal purchaseCost,
            LocalDate date, String reason, UUID key) {
        var previous = key == null ? null : jdbc.sql("select " + COLUMNS + " from stock_transaction where idempotency_key = ?")
                .param(key).query(Movement.class).optional().orElse(null);
        if (previous != null) {
            if (previous.partId() != partId || !previous.entryType().equals(type.name()) || previous.quantity() != change
                    || !previous.occurredOn().equals(date) || !previous.reason().equals(reason)
                    || (type == Type.PURCHASE && previous.unitCost().compareTo(purchaseCost) != 0)) {
                throw conflict("idempotency_conflict");
            }
            return previous;
        }
        var part = jdbc.sql("select quantity, unit_cost from spare_part where id = ? for update")
                .param(partId).query(Stock.class).optional().orElseThrow(Business::missing);
        long total = (long) part.quantity() + change;
        if (total < 0 || total > Integer.MAX_VALUE) {
            throw conflict("insufficient_stock");
        }
        BigDecimal cost = type == Type.PURCHASE ? money(purchaseCost) : part.unitCost();
        jdbc.sql("update spare_part set quantity = ?, unit_cost = ? where id = ?").params(total, cost, partId).update();
        var entry = jdbc.sql("""
                insert into stock_transaction (part_id, service_id, entry_type, quantity, unit_cost, occurred_on, reason, idempotency_key)
                values (?, ?, ?, ?, ?, ?, ?, ?) returning
                """ + COLUMNS).params(partId, serviceId, type.name(), change, cost, date, reason, key).query(Movement.class).single();
        BigDecimal purchaseTotal = cost.multiply(BigDecimal.valueOf(change));
        if (type == Type.PURCHASE && purchaseTotal.signum() > 0) {
            jdbc.sql("""
                    insert into expense (category, amount, occurred_on, description, stock_transaction_id, supplier)
                    select 'PARTS', ?, ?, ?, ?, supplier from spare_part where id = ?
                    """).params(purchaseTotal, date, reason, entry.id(), partId).update();
        }
        business.audit("STOCK_" + type.name(), "part", partId);
        return entry;
    }

    enum Type { PURCHASE, USAGE, DAMAGE, CORRECTION }
    record Movement(long id, long partId, Long serviceId, String entryType, int quantity, BigDecimal unitCost,
            LocalDate occurredOn, String reason) {}
    private record Stock(int quantity, BigDecimal unitCost) {}
}
