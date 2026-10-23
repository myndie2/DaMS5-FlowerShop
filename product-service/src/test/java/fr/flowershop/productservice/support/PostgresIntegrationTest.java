package fr.flowershop.productservice.support;

import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.postgresql.PostgreSQLContainer;

public abstract class PostgresIntegrationTest {

    @DynamicPropertySource
    static void configureDatabase(DynamicPropertyRegistry registry) {
        if ("gitlab".equals(System.getenv("PRODUCTSERVICE_TEST_DB"))) {
            // Base temporaire du job, jamais la base déployée.
            registry.add("spring.datasource.url",
                    () -> "jdbc:postgresql://postgres:5432/productservice_ci");

            String username = requiredEnvironment("POSTGRES_USER");
            String password = requiredEnvironment("POSTGRES_PASSWORD");

            registry.add("spring.datasource.username", () -> username);
            registry.add("spring.datasource.password", () -> password);
        } else {
            if ("true".equalsIgnoreCase(System.getenv("GITLAB_CI"))) {
                throw new IllegalStateException("Configurer PRODUCTSERVICE_TEST_DB=gitlab dans le job de test.");
            }

            PostgreSQLContainer postgres = LocalDatabase.INSTANCE;

            registry.add("spring.datasource.url", postgres::getJdbcUrl);
            registry.add("spring.datasource.username", postgres::getUsername);
            registry.add("spring.datasource.password", postgres::getPassword);
        }
    }

    private static String requiredEnvironment(String name) {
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