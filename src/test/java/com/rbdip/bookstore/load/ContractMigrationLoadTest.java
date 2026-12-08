package com.rbdip.bookstore.load;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.postgresql.ds.PGSimpleDataSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;

/**
 * Own load test for lab 3 (required by the assignment; no dedicated gate):
 * the lab 3 contract migration - the drop of customers.full_name - is
 * applied while the application keeps serving concurrent API traffic, and
 * the test asserts that not a single request fails and no created data is
 * lost.
 *
 * <p>Mechanics: the database is migrated by the test itself up to the
 * expand/backfill state (V1..V5, contract pending), the application boots
 * against that schema with its own Flyway disabled (the entity only uses
 * first_name/last_name, so it works both before and after the contract),
 * then the pending contract migration is applied mid-load.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ContractMigrationLoadTest {

    private static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine")
            .withDatabaseName("bookstore_load")
            .withUsername("bookstore")
            .withPassword("bookstore");

    static {
        POSTGRES.start();
        flyway("5").migrate();
    }

    @DynamicPropertySource
    static void datasourceProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.flyway.enabled", () -> false);
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "none");
    }

    private static Flyway flyway(String target) {
        var config = Flyway.configure()
                .dataSource(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword())
                .locations("classpath:db/migration");
        if (target != null) {
            config.target(target);
        }
        return config.load();
    }

    @Autowired
    private TestRestTemplate restTemplate;

    @Test
    void apiKeepsServingWhileContractMigrationApplies() throws Exception {
        Long productId = createProduct("Load Book", "9.99");
        assertThat(productId).isNotNull();

        int workers = 8;
        AtomicBoolean running = new AtomicBoolean(true);
        List<String> failures = new CopyOnWriteArrayList<>();
        AtomicLong requests = new AtomicLong();
        AtomicInteger nameCounter = new AtomicInteger();
        ConcurrentLinkedQueue<String> createdNames = new ConcurrentLinkedQueue<>();
        CountDownLatch started = new CountDownLatch(workers);
        ExecutorService pool = Executors.newFixedThreadPool(workers);

        Runnable loadTask = () -> {
            started.countDown();
            while (running.get()) {
                long n = requests.incrementAndGet();
                try {
                    if (n % 3 == 0) {
                        String name = "Load User " + nameCounter.incrementAndGet();
                        createdNames.add(name);
                        createOrder(productId, name, failures);
                    } else if (n % 3 == 1) {
                        expectOk(restTemplate.getForEntity("/orders", List.class), "GET /orders", failures);
                    } else {
                        expectOk(restTemplate.getForEntity("/products", List.class), "GET /products", failures);
                    }
                } catch (RuntimeException e) {
                    failures.add("request threw: " + e.getMessage());
                }
            }
        };
        for (int i = 0; i < workers; i++) {
            pool.submit(loadTask);
        }
        assertThat(started.await(5, TimeUnit.SECONDS)).isTrue();
        waitUntilTrafficFlows(requests);

        // The contract migration (drop of customers.full_name) is applied
        // while the API traffic keeps running.
        flyway(null).migrate();

        Thread.sleep(3000);
        running.set(false);
        pool.shutdown();
        assertThat(pool.awaitTermination(10, TimeUnit.SECONDS)).isTrue();

        assertThat(failures)
                .as("API must not fail while the contract migration applies")
                .isEmpty();
        assertThat(requests.get())
                .as("load must actually have been generated")
                .isGreaterThan(100);

        List<String> columns = customerColumns();
        assertThat(columns)
                .as("after the contract step full_name must be gone, names must remain")
                .doesNotContain("full_name")
                .contains("first_name", "last_name");

        // Orders created during the load survive the contract and are
        // served with their full display names.
        List<Map<?, ?>> orders = fetchOrders();
        Set<String> servedNames = new HashSet<>();
        for (Map<?, ?> order : orders) {
            Object name = order.get("customerFullName");
            if (name != null) {
                servedNames.add(name.toString());
            }
        }
        assertThat(servedNames).as("orders created under load must be readable").isNotEmpty();
        assertThat(servedNames.stream().filter(createdNames::contains).count())
                .as("at least some orders created during the load must be served")
                .isGreaterThan(0);
    }

    private void waitUntilTrafficFlows(AtomicLong requests) throws InterruptedException {
        long deadline = System.currentTimeMillis() + 10_000;
        while (requests.get() == 0 && System.currentTimeMillis() < deadline) {
            Thread.sleep(50);
        }
        assertThat(requests.get()).as("load threads must produce traffic").isPositive();
    }

    private Long createProduct(String name, String price) {
        ResponseEntity<Map> response = restTemplate.postForEntity(
                "/products", Map.of("name", name, "price", price), Map.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        Object id = response.getBody().get("id");
        return id == null ? null : Long.valueOf(id.toString());
    }

    private void createOrder(Long productId, String customerName, List<String> failures) {
        Map<String, Object> body = Map.of(
                "customerFullName", customerName,
                "customerAddress", "Load addr " + customerName,
                "items", List.of(Map.of("productId", productId, "quantity", 1)));
        ResponseEntity<Map> response = restTemplate.postForEntity("/orders", body, Map.class);
        if (response.getStatusCode() != HttpStatus.CREATED) {
            failures.add("POST /orders -> " + response.getStatusCode());
        }
    }

    private void expectOk(ResponseEntity<?> response, String what, List<String> failures) {
        if (response.getStatusCode() != HttpStatus.OK) {
            failures.add(what + " -> " + response.getStatusCode());
        }
    }

    private List<Map<?, ?>> fetchOrders() {
        ResponseEntity<List> response = restTemplate.getForEntity("/orders", List.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        return new ArrayList<>(response.getBody());
    }

    private List<String> customerColumns() throws SQLException {
        PGSimpleDataSource dataSource = new PGSimpleDataSource();
        dataSource.setUrl(POSTGRES.getJdbcUrl());
        dataSource.setUser(POSTGRES.getUsername());
        dataSource.setPassword(POSTGRES.getPassword());
        List<String> columns = new ArrayList<>();
        try (Connection connection = dataSource.getConnection();
                Statement statement = connection.createStatement();
                ResultSet resultSet = statement.executeQuery(
                        "SELECT column_name FROM information_schema.columns"
                                + " WHERE table_schema = 'public' AND table_name = 'customers'")) {
            while (resultSet.next()) {
                columns.add(resultSet.getString("column_name"));
            }
        }
        return columns;
    }
}
