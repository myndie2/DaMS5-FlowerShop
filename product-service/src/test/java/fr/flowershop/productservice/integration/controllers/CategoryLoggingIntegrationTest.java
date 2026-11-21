package fr.flowershop.productservice.integration.controllers;

import org.junit.jupiter.api.Tag;
import fr.flowershop.productservice.controllers.CategoryController;
import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import fr.flowershop.productservice.dto.CategoryCreatedResponse;
import fr.flowershop.productservice.dto.CategoryRequest;
import fr.flowershop.productservice.services.CategoryService;
import fr.flowershop.productservice.services.LanguageService;
import fr.flowershop.productservice.tracing.RequestCorrelationFilter;
import jakarta.servlet.ServletException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@ExtendWith(MockitoExtension.class)
@Tag("integration")
class CategoryLoggingIntegrationTest {

    private static final String TRACE_ID = "0123456789abcdef0123456789abcdef";

    private static final String REQUEST_BODY = """
            {
              "translations": [
                {
                  "languageId": "00000000-0000-4000-8000-000000000001",
                  "name": "Plantes"
                },
                {
                  "languageId": "00000000-0000-4000-8000-000000000002",
                  "name": "Plants"
                },
                {
                  "languageId": "00000000-0000-4000-8000-000000000003",
                  "name": "Plantas"
                },
                {
                  "languageId": "00000000-0000-4000-8000-000000000004",
                  "name": "Piante"
                }
              ]
            }
            """;

    @Mock
    private CategoryService categoryService;

    @Mock
    private LanguageService languageService;

    private MockMvc mockMvc;
    private Logger logger;
    private Level previousLevel;
    private ListAppender<ILoggingEvent> appender;

    // Capture les logs du contrôleur avec le MDC présent au moment de l'appel.
    @BeforeEach
    void prepareLogging() {
        logger = (Logger) LoggerFactory.getLogger(CategoryController.class);
        previousLevel = logger.getLevel();
        logger.setLevel(Level.INFO);

        appender = new ListAppender<>() {
            @Override
            protected void append(ILoggingEvent event) {
                event.prepareForDeferredProcessing();
                super.append(event);
            }
        };

        appender.setContext(logger.getLoggerContext());
        appender.start();
        logger.addAppender(appender);

        mockMvc = MockMvcBuilders.standaloneSetup(
                        new CategoryController(categoryService, languageService)
                )
                .addFilters(new RequestCorrelationFilter())
                .build();
    }

    // Ne laisse pas l'appender de test attaché aux tests suivants.
    @AfterEach
    void restoreLogging() {
        logger.detachAppender(appender);
        appender.stop();
        logger.setLevel(previousLevel);
    }

    @Test
    void logsSuccessfulCreationWithIdAndTraceId() throws Exception {
        UUID categoryId = UUID.randomUUID();

        when(categoryService.create(any(CategoryRequest.class)))
                .thenReturn(new CategoryCreatedResponse(categoryId));

        mockMvc.perform(post("/categories")
                        .header("X-Correlation-ID", TRACE_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(REQUEST_BODY))
                .andExpect(status().isCreated())
                .andExpect(header().string("X-Correlation-ID", TRACE_ID))
                .andExpect(jsonPath("$.categoryId").value(categoryId.toString()));

        assertLog(
                Level.INFO,
                "Category created: categoryId=" + categoryId
        );
    }

    @Test
    void logsBusinessRejectionAsWarning() throws Exception {
        when(categoryService.create(any(CategoryRequest.class)))
                .thenThrow(new IllegalArgumentException(
                        "Provide one translation for every available language"
                ));

        mockMvc.perform(post("/categories")
                        .header("X-Correlation-ID", TRACE_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(REQUEST_BODY))
                .andExpect(status().isBadRequest())
                .andExpect(header().string("X-Correlation-ID", TRACE_ID));

        assertLog(
                Level.WARN,
                "Category request rejected: invalid request"
        );
    }

    @Test
    void logsTechnicalFailureWithoutExposingItsMessage() {
        IllegalStateException failure =
                new IllegalStateException("Sensitive technical details");

        when(categoryService.create(any(CategoryRequest.class)))
                .thenThrow(failure);

        ServletException thrown = assertThrows(
                ServletException.class,
                () -> mockMvc.perform(post("/categories")
                        .header("X-Correlation-ID", TRACE_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(REQUEST_BODY))
        );

        assertSame(failure, thrown.getCause());

        assertLog(
                Level.ERROR,
                "Category creation failed: errorType=IllegalStateException"
        );

        assertFalse(appender.list.get(0).getFormattedMessage()
                .contains("Sensitive technical details"));
        assertNull(appender.list.get(0).getThrowableProxy());
    }

    // Vérifie un événement unique, son niveau et sa corrélation.
    private void assertLog(Level expectedLevel, String expectedMessage) {
        assertEquals(1, appender.list.size());

        ILoggingEvent event = appender.list.get(0);

        assertEquals(expectedLevel, event.getLevel());
        assertEquals(expectedMessage, event.getFormattedMessage());
        assertEquals(TRACE_ID, event.getMDCPropertyMap().get("traceId"));
    }
}