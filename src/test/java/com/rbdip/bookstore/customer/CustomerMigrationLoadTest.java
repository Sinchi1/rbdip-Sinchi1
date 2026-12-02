package com.rbdip.bookstore.customer;

import static org.assertj.core.api.Assertions.assertThat;

import com.rbdip.bookstore.BookstoreApplication;
import com.rbdip.bookstore.order.CreateOrderRequest;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.callback.Callback;
import org.flywaydb.core.api.callback.Context;
import org.flywaydb.core.api.callback.Event;
import org.junit.jupiter.api.Test;
import org.postgresql.ds.PGSimpleDataSource;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.web.context.WebServerApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@Testcontainers
class CustomerMigrationLoadTest {

    private static final int WORKERS = 3;
    private static final int TIMEOUT_SECONDS = 30;

    @Container
    private static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    private final TestRestTemplate rest = new TestRestTemplate();

    @Test
    void migratesNamesWithoutStoppingOrderApi() throws Exception {
        JdbcTemplate jdbc = new JdbcTemplate(dataSource());
        prepareExpandedSchema(jdbc);

        try (ConfigurableApplicationContext app = startApplication()) {
            int port = ((WebServerApplicationContext) app).getWebServer().getPort();
            String baseUrl = "http://localhost:" + port;
            Long productId = createProduct(baseUrl);

            exerciseOrderApi(baseUrl, productId);
            migrateUnderLoad(baseUrl, productId);
            exerciseOrderApi(baseUrl, productId);

            verifyContract(jdbc);
        }
    }

    private void prepareExpandedSchema(JdbcTemplate jdbc) {
        flyway("2").migrate();
        jdbc.update("""
                INSERT INTO customers (full_name)
                VALUES ('Ivan Petrov'), ('Madonna'), ('Ivan ')
                """);

        flyway("3").migrate();
        verifyLegacyWrites(jdbc);
        verifyNewWrites(jdbc);

        flyway("4").migrate();
        verifyBackfill(jdbc);
    }

    private void verifyLegacyWrites(JdbcTemplate jdbc) {
        jdbc.update("""
                UPDATE customers
                SET address = 'Moscow'
                WHERE full_name = 'Ivan Petrov'
                """);
        String firstName = jdbc.queryForObject("""
                SELECT first_name FROM customers
                WHERE full_name = 'Ivan Petrov'
                """, String.class);
        assertThat(firstName).isEqualTo("Ivan");

        jdbc.update("""
                INSERT INTO customers (full_name)
                VALUES ('Old Writer')
                """);
        String insertedLastName = jdbc.queryForObject("""
                SELECT last_name FROM customers
                WHERE full_name = 'Old Writer'
                """, String.class);
        assertThat(insertedLastName).isEqualTo("Writer");

        jdbc.update("""
                UPDATE customers
                SET full_name = 'Old Updated'
                WHERE full_name = 'Old Writer'
                """);
        String updatedLastName = jdbc.queryForObject("""
                SELECT last_name FROM customers
                WHERE first_name = 'Old'
                """, String.class);
        assertThat(updatedLastName).isEqualTo("Updated");
    }

    private void verifyNewWrites(JdbcTemplate jdbc) {
        jdbc.update("""
                INSERT INTO customers (first_name, last_name)
                VALUES ('New', 'Writer')
                """);
        String insertedFullName = jdbc.queryForObject("""
                SELECT full_name FROM customers
                WHERE first_name = 'New'
                """, String.class);
        assertThat(insertedFullName).isEqualTo("New Writer");

        jdbc.update("""
                UPDATE customers
                SET last_name = 'Updated'
                WHERE first_name = 'New'
                """);
        String updatedFullName = jdbc.queryForObject("""
                SELECT full_name FROM customers
                WHERE first_name = 'New'
                """, String.class);
        assertThat(updatedFullName).isEqualTo("New Updated");
    }

    private void verifyBackfill(JdbcTemplate jdbc) {
        Integer missingNames = jdbc.queryForObject("""
                SELECT count(*) FROM customers
                WHERE first_name IS NULL OR last_name IS NULL
                """, Integer.class);
        assertThat(missingNames).isZero();

        String singleWordLastName = jdbc.queryForObject("""
                SELECT last_name FROM customers
                WHERE first_name = 'Madonna'
                """, String.class);
        assertThat(singleWordLastName).isEmpty();

        String nameWithTrailingSpace = jdbc.queryForObject("""
                SELECT first_name FROM customers
                WHERE full_name = 'Ivan '
                """, String.class);
        assertThat(nameWithTrailingSpace).isEqualTo("Ivan ");

        Integer changedNames = jdbc.queryForObject("""
                SELECT count(*) FROM customers
                WHERE full_name <> first_name
                    || CASE WHEN last_name = '' THEN '' ELSE ' ' || last_name END
                """, Integer.class);
        assertThat(changedNames).isZero();
    }

    private void verifyContract(JdbcTemplate jdbc) {
        List<String> columns = jdbc.queryForList("""
                SELECT column_name FROM information_schema.columns
                WHERE table_name = 'customers'
                """, String.class);
        assertThat(columns).doesNotContain("full_name");

        Integer customers = jdbc.queryForObject("""
                SELECT count(*) FROM customers
                WHERE first_name = 'Anna' AND last_name = 'Sidorova'
                """, Integer.class);
        assertThat(customers).isEqualTo(1);
    }

    private void migrateUnderLoad(String baseUrl, Long productId) throws Exception {
        AtomicBoolean running = new AtomicBoolean(true);
        AtomicBoolean migrating = new AtomicBoolean(false);
        AtomicInteger requests = new AtomicInteger();
        CountDownLatch duringMigration = new CountDownLatch(WORKERS);
        ConcurrentLinkedQueue<Throwable> errors = new ConcurrentLinkedQueue<>();
        ExecutorService pool = Executors.newFixedThreadPool(WORKERS);
        try {
            for (int worker = 0; worker < WORKERS; worker++) {
                pool.submit(() -> {
                    while (running.get()) {
                        try {
                            exerciseOrderApi(baseUrl, productId);
                            requests.incrementAndGet();
                            if (migrating.get()) {
                                duringMigration.countDown();
                            }
                        } catch (Throwable error) {
                            errors.add(error);
                            break;
                        }
                    }
                });
            }
            Flyway.configure()
                    .dataSource(dataSource())
                    .locations("classpath:db/migration")
                    .callbacks(migrationCallback(migrating, duringMigration))
                    .load()
                    .migrate();
        } finally {
            running.set(false);
            pool.shutdown();
            assertThat(pool.awaitTermination(TIMEOUT_SECONDS, TimeUnit.SECONDS)).isTrue();
        }
        assertThat(errors).isEmpty();
        assertThat(requests.get()).isGreaterThanOrEqualTo(WORKERS);
    }

    private Callback migrationCallback(AtomicBoolean migrating, CountDownLatch duringMigration) {
        return new Callback() {
            @Override
            public boolean supports(Event event, Context context) {
                return event == Event.BEFORE_MIGRATE;
            }

            @Override
            public boolean canHandleInTransaction(Event event, Context context) {
                return false;
            }

            @Override
            public void handle(Event event, Context context) {
                migrating.set(true);
                try {
                    assertThat(duringMigration.await(TIMEOUT_SECONDS, TimeUnit.SECONDS)).isTrue();
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException(exception);
                }
            }

            @Override
            public String getCallbackName() {
                return "wait-for-api-load";
            }
        };
    }

    private void exerciseOrderApi(String baseUrl, Long productId) {
        CreateOrderRequest request = new CreateOrderRequest(
                "Anna Sidorova", "Moscow", null, "regular", null,
                List.of(new CreateOrderRequest.Item(productId, 1)));
        var created = rest.postForEntity(baseUrl + "/orders", request, Map.class);
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(created.getBody()).containsEntry("status", "new");

        var orders = rest.getForEntity(baseUrl + "/orders", List.class);
        assertThat(orders.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(orders.getBody()).isNotEmpty();
        Map<?, ?> firstOrder = (Map<?, ?>) orders.getBody().get(0);
        assertThat(firstOrder.get("customerFullName")).isEqualTo("Anna Sidorova");
    }

    private Long createProduct(String baseUrl) {
        var response = rest.postForEntity(baseUrl + "/products",
                Map.of("name", "Refactoring", "price", 40), Map.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        return Long.valueOf(response.getBody().get("id").toString());
    }

    private ConfigurableApplicationContext startApplication() {
        return new SpringApplicationBuilder(BookstoreApplication.class).run(
                "--server.port=0",
                "--spring.datasource.url=" + POSTGRES.getJdbcUrl(),
                "--spring.datasource.username=" + POSTGRES.getUsername(),
                "--spring.datasource.password=" + POSTGRES.getPassword(),
                "--spring.flyway.target=4");
    }

    private Flyway flyway(String target) {
        return Flyway.configure()
                .dataSource(dataSource())
                .locations("classpath:db/migration")
                .target(target)
                .load();
    }

    private PGSimpleDataSource dataSource() {
        PGSimpleDataSource dataSource = new PGSimpleDataSource();
        dataSource.setUrl(POSTGRES.getJdbcUrl());
        dataSource.setUser(POSTGRES.getUsername());
        dataSource.setPassword(POSTGRES.getPassword());
        return dataSource;
    }
}
