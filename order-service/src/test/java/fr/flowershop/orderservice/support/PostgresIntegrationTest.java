package fr.flowershop.orderservice.support;

import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.postgresql.PostgreSQLContainer;

public abstract class PostgresIntegrationTest {
    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        if ("gitlab".equals(System.getenv("ORDERSERVICE_TEST_DB"))) {
            registry.add("spring.datasource.url", () -> "jdbc:postgresql://postgres:5432/orderservice_ci");
            registry.add("spring.datasource.username", () -> required("POSTGRES_USER"));
            registry.add("spring.datasource.password", () -> required("POSTGRES_PASSWORD"));
        } else {
            if ("true".equalsIgnoreCase(System.getenv("GITLAB_CI"))) {
                throw new IllegalStateException("Configurer ORDERSERVICE_TEST_DB=gitlab dans la CI.");
            }
            PostgreSQLContainer postgres = LocalDatabase.INSTANCE;
            registry.add("spring.datasource.url", postgres::getJdbcUrl);
            registry.add("spring.datasource.username", postgres::getUsername);
            registry.add("spring.datasource.password", postgres::getPassword);
        }
    }

    private static String required(String name) {
        String value = System.getenv(name);
        if (value == null || value.isBlank()) {
            throw new IllegalStateException("Variable de test absente : " + name);
        }
        return value;
    }

    private static final class LocalDatabase {
        private static final PostgreSQLContainer INSTANCE = start();

        private static PostgreSQLContainer start() {
            PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17.6");
            postgres.start();
            return postgres;
        }
    }
}
