package in.aquarent.reporting;

import static in.aquarent.business.Business.*;

import in.aquarent.business.Business;
import in.aquarent.documents.PdfPage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/reports")
class ReportsController {
    private static final int LIMIT = 5000;
    private final JdbcClient jdbc;
    private final Business business;

    ReportsController(JdbcClient jdbc, Business business) {
        this.jdbc = jdbc;
        this.business = business;
    }

    @GetMapping("/{kind}")
    Report report(@PathVariable Kind kind, @ModelAttribute Filter filter) {
        return load(kind, filter);
    }

    @GetMapping("/{kind}/export")
    ResponseEntity<byte[]> export(@PathVariable Kind kind, @ModelAttribute Filter filter, @RequestParam Format format) throws IOException {
        Report report = load(kind, filter);
        byte[] bytes = switch (format) {
            case CSV -> csv(report);
            case XLSX -> excel(report);
            case PDF -> pdf(report);
        };
        String name = kind.name().toLowerCase(Locale.ROOT) + "." + format.name().toLowerCase(Locale.ROOT);
        MediaType type = switch (format) {
            case CSV -> MediaType.parseMediaType("text/csv; charset=utf-8");
            case XLSX -> MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
            case PDF -> MediaType.APPLICATION_PDF;
        };
        return ResponseEntity.ok().contentType(type)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(name).build().toString())
                .body(bytes);
    }

    private Report load(Kind kind, Filter filter) {
        LocalDate end = filter.to() == null ? business.today() : filter.to();
        LocalDate start = filter.from() == null ? end.withDayOfMonth(1) : filter.from();
        if (start.isAfter(end) || start.plusYears(15).isBefore(end) || end.isAfter(business.today())) {
            throw invalid("invalid_report_dates");
        }
        List<Map<String, Object>> rows = jdbc.sql(kind.sql + " limit " + (LIMIT + 1))
                .param("from", start).param("to", end)
                .param("customer", filter.customerId() == null ? 0L : filter.customerId())
                .param("machine", filter.machineId() == null ? 0L : filter.machineId())
                .param("area", clean(filter.area())).param("method", clean(filter.method()))
                .param("status", clean(filter.status())).param("category", clean(filter.category()))
                .query().listOfRows();
        if (rows.size() > LIMIT) {
            throw invalid("report_too_large");
        }
        List<String> columns = rows.isEmpty() ? List.of() : new ArrayList<>(rows.getFirst().keySet());
        return new Report(kind.name(), start, end, columns, rows);
    }

    private static byte[] csv(Report report) {
        var output = new StringBuilder("\uFEFF");
        output.append(String.join(",", report.columns())).append("\r\n");
        for (var row : report.rows()) {
            var cells = new ArrayList<String>();
            for (String column : report.columns()) {
                Object value = row.get(column);
                String asText = display(value);
                if (value instanceof String && (!asText.isEmpty() && "=+-@\t\r\n".indexOf(asText.charAt(0)) >= 0)) {
                    asText = "'" + asText;
                }
                cells.add("\"" + asText.replace("\"", "\"\"") + "\"");
            }
            output.append(String.join(",", cells)).append("\r\n");
        }
        return output.toString().getBytes(StandardCharsets.UTF_8);
    }

    private static byte[] excel(Report report) throws IOException {
        try (var workbook = new XSSFWorkbook(); var output = new ByteArrayOutputStream()) {
            var sheet = workbook.createSheet("AquaRent");
            var headings = sheet.createRow(0);
            for (int n = 0; n < report.columns().size(); n++) {
                headings.createCell(n).setCellValue(report.columns().get(n));
                sheet.setColumnWidth(n, 6000);
            }
            int n = 1;
            for (var values : report.rows()) {
                var row = sheet.createRow(n++);
                for (int column = 0; column < report.columns().size(); column++) {
                    row.createCell(column).setCellValue(display(values.get(report.columns().get(column))));
                }
            }
            sheet.createFreezePane(0, 1);
            workbook.write(output);
            return output.toByteArray();
        }
    }

    private static byte[] pdf(Report report) throws IOException {
        if (report.rows().size() > 250) {
            throw invalid("report_pdf_too_large");
        }
        try (var page = new PdfPage()) {
            page.heading(report.kind().replace('_', ' '), report.from() + " – " + report.to());
            for (var row : report.rows()) {
                page.space();
                for (String column : report.columns()) {
                    page.row(column.replace('_', ' '), display(row.get(column)));
                }
            }
            if (report.rows().isEmpty()) {
                page.text("No records found.");
            }
            return page.finish();
        }
    }

    private static String display(Object value) {
        if (value instanceof BigDecimal amount) return amount.toPlainString();
        return value == null ? "" : value.toString();
    }

    enum Format { PDF, XLSX, CSV }
    record Filter(LocalDate from, LocalDate to, Long customerId, Long machineId, String area, String method,
            String status, String category) {}
    record Report(String kind, LocalDate from, LocalDate to, List<String> columns, List<Map<String, Object>> rows) {}

    enum Kind {
        DAILY_COLLECTION("""
                select p.received_on as date, p.method,
                    sum(case when p.entry_type = 'RECEIPT' then p.amount else -p.amount end) as net_cash
                from payment p join customer c on c.id = p.customer_id
                where p.received_on between :from and :to and (:method = '' or p.method = :method)
                  and (:customer = 0 or c.id = :customer) and (:area = '' or lower(c.area) = lower(:area))
                group by p.received_on, p.method order by p.received_on, p.method
                """),
        MONTHLY_COLLECTION("""
                select to_char(p.received_on, 'YYYY-MM') as month,
                    sum(case when p.entry_type = 'RECEIPT' then p.amount else -p.amount end) as net_cash
                from payment p join customer c on c.id = p.customer_id
                where p.received_on between :from and :to and (:method = '' or p.method = :method)
                  and (:customer = 0 or c.id = :customer) and (:area = '' or lower(c.area) = lower(:area))
                group by 1 order by 1
                """),
        BILLED_RENT("""
                select b.number, b.period_start, c.code as customer, c.full_name, m.code as machine, b.rent,
                    b.additional, b.discount, b.tax, b.credited, b.total - b.credited as net_billed, b.status
                from bill_balance b join customer c on c.id = b.customer_id join rental_agreement r on r.id = b.rental_id
                    join machine m on m.id = r.machine_id
                where b.period_start between :from and :to and (:customer = 0 or c.id = :customer)
                  and b.cancelled_on is null and (:machine = 0 or m.id = :machine)
                  and (:area = '' or lower(c.area) = lower(:area)) and (:status = '' or b.status = :status)
                order by b.period_start, b.id
                """),
        OUTSTANDING("""
                select c.code as customer, c.full_name, c.area, min(b.due_on) as first_due, sum(b.remaining) as outstanding
                from bill_balance b join customer c on c.id = b.customer_id join rental_agreement r on r.id = b.rental_id
                where b.remaining > 0 and (:customer = 0 or c.id = :customer) and (:machine = 0 or r.machine_id = :machine)
                  and (:area = '' or lower(c.area) = lower(:area)) and (:status = '' or b.status = :status)
                group by c.id order by outstanding desc
                """),
        ACCOUNT_STATEMENT("""
                select * from (
                  select b.generated_on as date, c.code as customer, 'BILL' as type, b.number,
                    b.total - b.credited as charge, cast(0 as numeric) as cash
                  from bill_balance b join customer c on c.id = b.customer_id
                  where b.cancelled_on is null and (:customer = 0 or c.id = :customer)
                  union all
                  select p.received_on, c.code, p.entry_type, p.number, 0,
                    case when p.entry_type = 'RECEIPT' then p.amount else -p.amount end
                  from payment p join customer c on c.id = p.customer_id where (:customer = 0 or c.id = :customer)
                ) ledger where date between :from and :to order by date, number
                """),
        ADVANCES("""
                select c.code as customer, c.full_name, sum(p.credit) as advance_credit
                from receipt_balance p join customer c on c.id = p.customer_id
                where p.credit > 0 and (:customer = 0 or c.id = :customer) and (:area = '' or lower(c.area) = lower(:area))
                group by c.id order by advance_credit desc
                """),
        DEPOSITS("""
                select d.occurred_on as date, c.code as customer, r.code as rental, d.entry_type as type, d.amount, d.reason
                from deposit_transaction d join rental_agreement r on r.id = d.rental_id join customer c on c.id = r.customer_id
                where d.occurred_on between :from and :to and (:customer = 0 or c.id = :customer)
                  and (:machine = 0 or r.machine_id = :machine) order by date, d.id
                """),
        EXPENSES("""
                select e.occurred_on as date, e.category, e.description, c.capital, e.amount, m.code as machine
                from expense e join expense_category c on c.code = e.category left join machine m on m.id = e.machine_id
                where e.occurred_on between :from and :to and (:machine = 0 or e.machine_id = :machine)
                  and (:category = '' or e.category = :category) order by date, e.id
                """),
        OPERATING_RESULT("""
                select cash, operating_expenses, cash - operating_expenses as estimated_operating_cash_result
                from (select coalesce((select sum(case when entry_type = 'RECEIPT' then amount else -amount end)
                    from payment where received_on between :from and :to), 0) as cash,
                    coalesce((select sum(e.amount) from expense e join expense_category c on c.code = e.category
                    where not c.capital and e.occurred_on between :from and :to), 0) as operating_expenses) figures
                """),
        CASH_FLOW("""
                select date, sum(rent_cash) as rental_cash, sum(deposit_cash) as deposit_cash,
                    sum(expense_cash) as expense_cash, sum(rent_cash + deposit_cash - expense_cash) as net_cash
                from (
                    select received_on as date, case when entry_type = 'RECEIPT' then amount else -amount end as rent_cash,
                        0 as deposit_cash, 0 as expense_cash from payment
                    union all select occurred_on, 0, case when entry_type = 'COLLECTED' then amount else -amount end, 0
                        from deposit_transaction where entry_type <> 'DEDUCTION'
                    union all select occurred_on, 0, 0, amount from expense
                ) flow where date between :from and :to group by date order by date
                """),
        MACHINE_RESULT("""
                select machine, brand, model, lifetime_collected, machine_costs,
                    lifetime_collected - machine_costs as estimated_net_contribution
                from (
                    select m.code as machine, m.brand, m.model,
                        coalesce((select sum(b.paid) from bill_balance b join rental_agreement r on r.id = b.rental_id
                            where r.machine_id = m.id and b.cancelled_on is null), 0) as lifetime_collected,
                        coalesce((select sum(e.amount) from expense e where e.machine_id = m.id), 0)
                            + case when exists (select 1 from expense e where e.machine_id = m.id and e.category = 'MACHINE_PURCHASE')
                              then 0 else m.purchase_price end as machine_costs
                    from machine m where (:machine = 0 or m.id = :machine)
                ) totals order by machine
                """),
        INVENTORY("""
                select code, brand, model, serial_number, status, condition, purchase_price from machine
                where (:machine = 0 or id = :machine) and (:status = '' or status = :status) order by id
                """),
        MAINTENANCE("""
                select s.scheduled_on, s.completed_on, c.code as customer, m.code as machine, s.category, s.status,
                    s.expense, s.customer_charge, s.next_service_on
                from service_record s join customer c on c.id = s.customer_id join machine m on m.id = s.machine_id
                where s.scheduled_on between :from and :to and (:customer = 0 or c.id = :customer)
                  and (:machine = 0 or m.id = :machine) and (:status = '' or s.status = :status) order by s.scheduled_on, s.id
                """),
        PART_USAGE("""
                select t.occurred_on, p.code, p.name, t.entry_type, t.quantity, t.unit_cost, t.service_id
                from stock_transaction t join spare_part p on p.id = t.part_id where t.occurred_on between :from and :to
                  and t.entry_type in ('USAGE','DAMAGE','CORRECTION') order by t.occurred_on, t.id
                """),
        CUSTOMER_AREAS("""
                select area, count(*) as customers, count(*) filter (where status = 'ACTIVE') as active
                from customer where (:area = '' or lower(area) = lower(:area)) group by area order by area
                """);

        private final String sql;

        Kind(String sql) {
            this.sql = sql;
        }
    }
}
