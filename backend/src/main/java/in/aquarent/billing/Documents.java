package in.aquarent.billing;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Locale;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

@Component
class Documents {
    private final JdbcClient jdbc;

    Documents(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    String next(String prefix, LocalDate date) {
        String series = prefix + "-" + YearMonth.from(date);
        long next = jdbc.sql("""
                insert into document_sequence (series, current_value) values (?, 1)
                on conflict (series) do update set current_value = document_sequence.current_value + 1
                returning current_value
                """).param(series).query(Long.class).single();
        return series + "-" + String.format(Locale.ROOT, "%04d", next);
    }

    String snapshot(long customer) {
        return jdbc.sql("""
                select jsonb_build_object(
                    'businessName', s.business_name, 'businessAddress', s.address, 'businessMobile', s.mobile,
                    'businessEmail', s.email, 'upiId', s.upi_id, 'paymentInstructions', s.payment_instructions,
                    'footer', s.invoice_footer, 'taxLabel', s.tax_label, 'taxPercent', s.tax_percent, 'locale', s.locale,
                    'logoId', (select max(id) from record_attachment where record_type = 'LOGO' and record_id = s.id),
                    'customerName', c.full_name, 'customerMobile', c.mobile, 'customerCode', c.code,
                    'customerAddress', concat_ws(', ', nullif(c.house,''), nullif(c.building,''), nullif(c.street,''),
                        nullif(c.area,''), nullif(c.city,''), nullif(c.pin_code,''))
                )::text from customer c cross join business_settings s where c.id = ?
                """).param(customer).query(String.class).single();
    }
}
