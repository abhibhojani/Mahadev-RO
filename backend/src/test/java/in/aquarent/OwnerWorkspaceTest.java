package in.aquarent;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.YearMonth;
import java.math.BigDecimal;
import java.util.UUID;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;

@EnabledIfEnvironmentVariable(named = "AQUARENT_TEST_DB_PORT", matches = "[0-9]{1,5}")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.datasource.url=jdbc:postgresql://127.0.0.1:${AQUARENT_TEST_DB_PORT}/aquarent_test",
        "spring.datasource.username=aquarent_test",
        "spring.datasource.password=${AQUARENT_TEST_DB_PASSWORD}",
        "ADMIN_USERNAME=fixture-owner",
        "ADMIN_PASSWORD=${AQUARENT_TEST_OWNER_PASSWORD}",
        "server.servlet.session.cookie.secure=false"
})
class OwnerWorkspaceTest {
    @LocalServerPort
    int port;

    @Test
    void ownerCanSignInManageCustomersChangePasswordAndSignOut() throws Exception {
        String initialPassword = System.getenv("AQUARENT_TEST_OWNER_PASSWORD");
        String replacementPassword = initialPassword + "-new";
        Browser browser = new Browser();
        assertThat(browser.get("/customers").statusCode()).isEqualTo(401);
        assertThat(browser.post("/auth/login", credentials(initialPassword), "application/x-www-form-urlencoded", false).statusCode())
                .isEqualTo(403);
        assertThat(browser.login("incorrect").statusCode()).isEqualTo(401);
        assertThat(browser.login(initialPassword).statusCode()).isEqualTo(204);
        assertThat(JsonPath.<String>read(browser.get("/auth/me").body(), "$.username")).isEqualTo("fixture-owner");

        var invalid = browser.post("/customers", """
                {"fullName":"Synthetic Customer","mobile":"bad-fixture-phone"}
                """, "application/json", true);
        assertThat(invalid.statusCode()).isEqualTo(400);
        assertThat(invalid.body()).doesNotContain("bad-fixture-phone");
        var created = browser.post("/customers", """
                {"fullName":"Synthetic Customer","mobile":"9000000001","area":"Fixture Area"}
                """, "application/json", true);
        assertThat(created.statusCode()).isEqualTo(201);
        assertThat(JsonPath.<String>read(created.body(), "$.code")).matches("CUS-[0-9]{4,}");
        assertThat(JsonPath.<String>read(browser.get("/customers?search=Fixture%20Area").body(), "$.items[0].fullName"))
                .isEqualTo("Synthetic Customer");
        assertThat(JsonPath.<Integer>read(browser.get("/dashboard/summary").body(), "$.activeCustomers"))
                .isGreaterThan(0);
        long customer = JsonPath.<Number>read(created.body(), "$.id").longValue();
        var machine = browser.post("/machines", """
                {"brand":"Synthetic RO","model":"Test-1","serviceIntervalDays":30}
                """, "application/json", true);
        assertThat(machine.statusCode()).isEqualTo(201);
        long machineId = JsonPath.<Number>read(machine.body(), "$.id").longValue();
        var inventory = browser.get("/machines?search=&status=&page=0");
        assertThat(inventory.statusCode()).as("Inventory list response").isEqualTo(200);
        assertThat(JsonPath.<Number>read(inventory.body(), "$[0].id").longValue()).isEqualTo(machineId);
        var available = browser.get("/machines?search=Test-1&status=AVAILABLE&page=0");
        assertThat(available.statusCode()).isEqualTo(200);
        assertThat(JsonPath.<List<?>>read(available.body(), "$")).hasSize(1);
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Kolkata"));
        String agreement = """
                {"customerId":%d,"machineId":%d,"installationDate":"%s","startDate":"%s","monthlyRent":500,
                 "securityDeposit":1200,"depositReceived":900,"billingModel":"ANNIVERSARY","billingDay":1,
                 "dueDays":7,"monthEndRule":"CLAMP","prorate":true}
                """.formatted(customer, machineId, today, today);
        var rent = browser.post("/rentals", agreement, "application/json", true);
        assertThat(rent.statusCode()).as("Rental response: %s", rent.body()).isEqualTo(201);
        long rentalId = JsonPath.<Number>read(rent.body(), "$.id").longValue();
        assertThat(browser.post("/rentals", agreement, "application/json", true).statusCode()).isEqualTo(409);
        assertThat(JsonPath.<String>read(browser.get("/machines/" + machineId).body(), "$.status")).isEqualTo("RENTED");
        assertAmount(browser.get("/rentals/" + rentalId + "/deposits").body(), "$.balance", "900.00");
        var quote = browser.get("/rentals/" + rentalId + "/cancellation-quote?date=" + today);
        assertThat(quote.statusCode()).isEqualTo(200);
        assertAmount(quote.body(), "$.depositHeld", "900.00");
        assertThat(browser.post("/customers/" + customer + "/status", "{\"status\":\"ARCHIVED\"}", "application/json", true).statusCode()).isEqualTo(409);
        var cancelled = browser.post("/rentals/" + rentalId + "/cancel", """
                {"date":"%s","reason":"Fixture","returnStatus":"MAINTENANCE","condition":"Needs filter",
                 "refund":800,"deduction":100,"deductionReason":"Fixture deduction"}
                """.formatted(today), "application/json", true);
        assertThat(cancelled.statusCode()).isEqualTo(200);
        assertThat(JsonPath.<String>read(browser.get("/machines/" + machineId).body(), "$.status")).isEqualTo("MAINTENANCE");
        assertThat(JsonPath.<Number>read(browser.get("/rentals/" + rentalId + "/deposits").body(), "$.balance").intValue())
                .isZero();
        billingAndPayments(browser, today);
        serviceAndStock(browser, customer, machineId, today);

        var changed = browser.post("/auth/password",
                "{\"currentPassword\":\"" + initialPassword + "\",\"newPassword\":\"" + replacementPassword + "\"}",
                "application/json", true);
        assertThat(changed.statusCode()).isEqualTo(204);
        assertThat(browser.get("/auth/me").statusCode()).isEqualTo(401);
        assertThat(browser.login(initialPassword).statusCode()).isEqualTo(401);
        assertThat(browser.login(replacementPassword).statusCode()).isEqualTo(204);
        assertThat(browser.post("/auth/logout", "", "application/x-www-form-urlencoded", true).statusCode()).isEqualTo(204);
        assertThat(browser.get("/auth/me").statusCode()).isEqualTo(401);

        for (int attempt = 0; attempt < 5; attempt++) {
            assertThat(browser.login("incorrect").statusCode()).isEqualTo(401);
        }
        assertThat(browser.login(replacementPassword).statusCode()).isEqualTo(401);
    }

    private static String credentials(String password) {
        return "username=fixture-owner&password=" + URLEncoder.encode(password, StandardCharsets.UTF_8);
    }

    private void billingAndPayments(Browser browser, LocalDate today) throws Exception {
        long customer = JsonPath.<Number>read(browser.post("/customers", """
                {"fullName":"Billing Fixture","mobile":"9000000002"}
                """, "application/json", true).body(), "$.id").longValue();
        long machine = JsonPath.<Number>read(browser.post("/machines", """
                {"brand":"Synthetic RO","model":"Billing Fixture"}
                """, "application/json", true).body(), "$.id").longValue();
        LocalDate prior = YearMonth.from(today).minusMonths(1).atDay(1);
        var rent = browser.post("/rentals", """
                {"customerId":%d,"machineId":%d,"installationDate":"%s","startDate":"%s","monthlyRent":500,
                 "billingModel":"CALENDAR","billingDay":1,"dueDays":7,"monthEndRule":"CLAMP"}
                """.formatted(customer, machine, prior, prior), "application/json", true);
        assertThat(rent.statusCode()).isEqualTo(201);
        long rental = JsonPath.<Number>read(rent.body(), "$.id").longValue();
        String account = "/payments/account/" + customer;
        assertAmount(browser.get(account).body(), "$.outstanding", "500.00");

        UUID key = UUID.randomUUID();
        String partial = """
                {"customerId":%d,"amount":100,"method":"CASH","allocation":"AUTO","date":"%s"}
                """.formatted(customer, today);
        var receipt = browser.post("/payments", partial, "application/json", true, key);
        assertThat(receipt.statusCode()).isEqualTo(201);
        long receiptId = JsonPath.<Number>read(receipt.body(), "$.payment.id").longValue();
        assertThat(JsonPath.<Number>read(browser.post("/payments", partial, "application/json", true, key)
                .body(), "$.payment.id").longValue()).isEqualTo(receiptId);
        assertAmount(browser.get(account).body(), "$.outstanding", "400.00");

        String generation = "{\"rentalId\":" + rental + "}";
        assertThat(browser.post("/bills/generate", generation, "application/json", true).statusCode()).isEqualTo(200);
        assertThat(browser.post("/bills/generate", generation, "application/json", true).statusCode()).isEqualTo(200);
        String bills = browser.get("/bills?customerId=" + customer).body();
        assertThat(JsonPath.<List<?>>read(bills, "$")).hasSize(2);
        assertAmount(bills, "$[0].previousOutstanding", "400.00");
        assertAmount(bills, "$[0].total", "500.00");
        assertAmount(browser.get(account).body(), "$.outstanding", "900.00");

        var paid = browser.post("/payments", """
                {"customerId":%d,"amount":1000,"method":"UPI","allocation":"AUTO","date":"%s"}
                """.formatted(customer, today), "application/json", true);
        assertThat(paid.statusCode()).isEqualTo(201);
        long advanceReceiptId = JsonPath.<Number>read(paid.body(), "$.payment.id").longValue();
        assertAmount(browser.get(account).body(), "$.outstanding", "0.00");
        assertAmount(browser.get(account).body(), "$.advance", "100.00");
        var reversed = browser.post("/payments/" + advanceReceiptId + "/reverse", "{\"reason\":\"Fixture correction\"}",
                "application/json", true);
        assertThat(reversed.statusCode()).isEqualTo(201);
        assertAmount(browser.get(account).body(), "$.outstanding", "900.00");
        assertAmount(browser.get(account).body(), "$.advance", "0.00");
        long invoiceId = JsonPath.<Number>read(bills, "$[0].id").longValue();
        assertThat(browser.get("/bills/" + invoiceId + "/pdf").statusCode()).isEqualTo(200);
        assertThat(browser.get("/payments/" + advanceReceiptId + "/pdf").statusCode()).isEqualTo(200);
        assertThat(browser.post("/bills/" + invoiceId + "/cancel", "{\"reason\":\"Fixture correction\"}",
                "application/json", true).statusCode()).isEqualTo(200);
        var replacement = browser.post("/bills/" + invoiceId + "/replace", "{\"rent\":475,\"reason\":\"Fixture corrected amount\"}",
                "application/json", true);
        assertThat(replacement.statusCode()).as("Corrected bill response: %s", replacement.body()).isEqualTo(200);
        assertAmount(replacement.body(), "$.bill.total", "475.00");
        assertAmount(browser.get(account).body(), "$.outstanding", "875.00");
        var paidAfterCorrection = browser.post("/payments", """
                {"customerId":%d,"amount":900,"method":"CASH","allocation":"AUTO","date":"%s"}
                """.formatted(customer, today), "application/json", true);
        assertThat(paidAfterCorrection.statusCode()).isEqualTo(201);
        long refundSource = JsonPath.<Number>read(paidAfterCorrection.body(), "$.payment.id").longValue();
        var refund = browser.post("/payments/" + refundSource + "/refund", """
                {"amount":100,"method":"CASH","date":"%s","reason":"Fixture partial refund","releaseBills":true}
                """.formatted(today), "application/json", true);
        assertThat(refund.statusCode()).as("Refund response: %s", refund.body()).isEqualTo(201);
        assertAmount(browser.get(account).body(), "$.outstanding", "75.00");
        assertAmount(browser.get(account).body(), "$.advance", "0.00");
    }

    private void serviceAndStock(Browser browser, long customer, long machine, LocalDate today) throws Exception {
        var part = browser.post("/parts", """
                {"name":"Fixture sediment filter","category":"SEDIMENT","unit":"piece","unitCost":50,"minimumQuantity":1}
                """, "application/json", true);
        assertThat(part.statusCode()).as("Part response: %s", part.body()).isEqualTo(201);
        long partId = JsonPath.<Number>read(part.body(), "$.id").longValue();
        var purchase = browser.post("/parts/" + partId + "/movements", """
                {"type":"PURCHASE","quantity":5,"unitCost":50,"date":"%s","reason":"Synthetic purchase"}
                """.formatted(today), "application/json", true);
        assertThat(purchase.statusCode()).as("Purchase response: %s", purchase.body()).isEqualTo(201);
        var complaint = browser.post("/complaints", """
                {"customerId":%d,"machineId":%d,"category":"LEAK","description":"Synthetic leak","date":"%s","priority":"NORMAL"}
                """.formatted(customer, machine, today), "application/json", true);
        assertThat(complaint.statusCode()).isEqualTo(201);
        long complaintId = JsonPath.<Number>read(complaint.body(), "$.id").longValue();
        var conversion = browser.post("/complaints/" + complaintId + "/service", """
                {"category":"GENERAL","date":"%s"}
                """.formatted(today), "application/json", true);
        assertThat(conversion.statusCode()).as("Complaint conversion: %s", conversion.body()).isEqualTo(200);
        long serviceId = JsonPath.<Number>read(conversion.body(), "$.serviceId").longValue();
        String completion = """
                {"date":"%s","expense":120.00,"parts":[{"partId":%d,"quantity":%%d}]}
                """.formatted(today, partId);
        assertThat(browser.post("/services/" + serviceId + "/complete", completion.formatted(6), "application/json", true).statusCode())
                .isEqualTo(409);
        assertThat(JsonPath.<Integer>read(browser.get("/parts/" + partId).body(), "$.quantity")).isEqualTo(5);
        var done = browser.post("/services/" + serviceId + "/complete", completion.formatted(2), "application/json", true);
        assertThat(done.statusCode()).as("Service completion: %s", done.body()).isEqualTo(200);
        assertThat(JsonPath.<String>read(done.body(), "$.service.nextServiceOn")).isEqualTo(today.plusDays(30).toString());
        assertThat(JsonPath.<Integer>read(browser.get("/parts/" + partId).body(), "$.quantity")).isEqualTo(3);
        String expenses = browser.get("/expenses").body();
        assertAmount(expenses, "$[0].amount", "120.00");
        assertAmount(expenses, "$[1].amount", "250.00");
        String totals = browser.get("/dashboard/summary").body();
        assertAmount(totals, "$.lifetimeCollected", "900.00");
        assertAmount(totals, "$.lifetimeCosts", "370.00");
        assertAmount(totals, "$.lifetimeProfit", "530.00");
        var report = browser.get("/reports/EXPENSES");
        assertThat(report.statusCode()).as("Report response: %s", report.body()).isEqualTo(200);
        assertThat(JsonPath.<List<?>>read(report.body(), "$.rows")).hasSize(2);
        assertThat(browser.get("/reports/EXPENSES/export?format=CSV").statusCode()).isEqualTo(200);
        assertThat(browser.get("/reports/EXPENSES/export?format=XLSX").statusCode()).isEqualTo(200);
        assertThat(browser.get("/dashboard/charts").statusCode()).isEqualTo(200);
        assertThat(browser.get("/notifications").statusCode()).isEqualTo(200);
        assertThat(browser.get("/machines/" + machine + "/qr?origin=http%3A%2F%2Fexample.test").statusCode()).isEqualTo(200);
        assertThat(browser.get("/settings/messages").statusCode()).isEqualTo(200);
        assertThat(browser.get("/settings/reminders").statusCode()).isEqualTo(200);
        assertThat(browser.get("/settings/backups").statusCode()).isEqualTo(200);
        var upload = browser.upload("/attachments/MACHINE/" + machine);
        assertThat(upload.statusCode()).as("Attachment response: %s", upload.body()).isEqualTo(201);
        long attachment = JsonPath.<Number>read(upload.body(), "$.id").longValue();
        assertThat(browser.get("/attachments/file/" + attachment).statusCode()).isEqualTo(200);
    }

    private static void assertAmount(String json, String path, String expected) {
        Number value = JsonPath.read(json, path);
        assertThat(new BigDecimal(value.toString())).isEqualByComparingTo(expected);
    }

    private class Browser {
        private final HttpClient client = HttpClient.newBuilder()
                .cookieHandler(new CookieManager(null, CookiePolicy.ACCEPT_ALL)).build();

        HttpResponse<String> login(String password) throws Exception {
            return post("/auth/login", credentials(password), "application/x-www-form-urlencoded", true);
        }

        HttpResponse<String> get(String endpoint) throws Exception {
            return client.send(request(endpoint).GET().build(), HttpResponse.BodyHandlers.ofString());
        }

        HttpResponse<String> post(String endpoint, String body, String contentType, boolean withCsrf) throws Exception {
            return post(endpoint, body, contentType, withCsrf, UUID.randomUUID());
        }

        HttpResponse<String> post(String endpoint, String body, String contentType, boolean withCsrf, UUID key) throws Exception {
            var request = request(endpoint).header("Content-Type", contentType).header("Idempotency-Key", key.toString())
                    .POST(HttpRequest.BodyPublishers.ofString(body));
            if (withCsrf) {
                var csrf = JsonPath.parse(get("/auth/csrf").body());
                request.header(csrf.read("$.headerName"), csrf.read("$.token"));
            }
            return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
        }

        HttpResponse<String> upload(String endpoint) throws Exception {
            String boundary = "AquaRentFixtureBoundary";
            var bytes = new java.io.ByteArrayOutputStream();
            bytes.write(("--" + boundary + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"fixture.png\"\r\n"
                    + "Content-Type: image/png\r\n\r\n").getBytes(StandardCharsets.UTF_8));
            var image = new java.awt.image.BufferedImage(8, 8, java.awt.image.BufferedImage.TYPE_INT_RGB);
            javax.imageio.ImageIO.write(image, "png", bytes);
            bytes.write(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
            var csrf = JsonPath.parse(get("/auth/csrf").body());
            var request = request(endpoint).header("Content-Type", "multipart/form-data; boundary=" + boundary)
                    .header(csrf.read("$.headerName"), csrf.read("$.token"))
                    .POST(HttpRequest.BodyPublishers.ofByteArray(bytes.toByteArray())).build();
            return client.send(request, HttpResponse.BodyHandlers.ofString());
        }

        private HttpRequest.Builder request(String endpoint) {
            return HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/v1" + endpoint));
        }
    }
}
