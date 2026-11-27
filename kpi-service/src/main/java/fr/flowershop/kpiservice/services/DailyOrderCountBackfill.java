package fr.flowershop.kpiservice.services;

import java.time.LocalDate;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "kpi.orders.backfill.enabled", havingValue = "true")
public class DailyOrderCountBackfill implements ApplicationRunner {

    private final DailyOrderCountCollector collector;
    private final LocalDate from;
    private final LocalDate to;

    public DailyOrderCountBackfill(
            DailyOrderCountCollector collector,
            @Value("${kpi.orders.backfill.from}") String from,
            @Value("${kpi.orders.backfill.to}") String to) {
        this.collector = collector;
        this.from = LocalDate.parse(from);
        this.to = LocalDate.parse(to);

        if (this.to.isBefore(this.from)) {
            throw new IllegalArgumentException(
                    "La date de fin du rattrapage doit être égale ou postérieure à la date de début.");
        }
    }

    @Override
    public void run(ApplicationArguments arguments) {
        for (LocalDate date = from; !date.isAfter(to); date = date.plusDays(1)) {
            collector.collect(date);
        }
    }
}