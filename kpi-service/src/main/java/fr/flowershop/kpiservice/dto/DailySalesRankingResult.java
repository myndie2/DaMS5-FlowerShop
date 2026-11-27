package fr.flowershop.kpiservice.dto;

import java.time.Instant;

public record DailySalesRankingResult(
        Instant refreshedAt,
        DailySalesRanking ranking
) {
}