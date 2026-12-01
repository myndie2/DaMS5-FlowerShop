import { useState } from "react";
import { useTranslation } from "@flowershop/i18n";
import { formatCatalogueLabel } from "../../../lib/catalogue-label";
import { DataTable } from "../components/DataTable";
import { KpiSection } from "../components/KpiSection";
import { orderStatuses, type createKpiClient } from "../services/kpi-client";
import {
  initialFilters, validateDay, validateHistory, validateOrders, validateSales, validateSummary,
} from "../filters/kpi-filters";
import "./indicators.css";

const historyId = "stock-history";

export function IndicatorsPage({ client }: { client: ReturnType<typeof createKpiClient> }) {
  const { t, i18n } = useTranslation();
  const [defaults] = useState(initialFilters);
  const [variantId, setVariantId] = useState("");
  const language = i18n.language;
  const numberFormat = new Intl.NumberFormat(language);
  const percentFormat = new Intl.NumberFormat(language, { style: "percent", maximumFractionDigits: 2 });
  const dayFormat = new Intl.DateTimeFormat(language, { dateStyle: "medium", timeZone: "UTC" });
  const instantFormat = new Intl.DateTimeFormat(language, {
    dateStyle: "medium", timeStyle: "short", timeZone: "UTC",
  });
  const observationFormat = new Intl.DateTimeFormat(language, {
    dateStyle: "medium", timeStyle: "medium", timeZone: "UTC",
  });
  const day = (value: string) => <time dateTime={value}>{dayFormat.format(new Date(`${value}T00:00:00Z`))}</time>;
  const instant = (value: string, format = instantFormat) => (
    <time dateTime={value}>{format.format(new Date(value))} UTC</time>
  );
  const number = (value: number | null | undefined) => value == null ? "—" : numberFormat.format(value);
  const rate = (value: number | null) => value === null ? t("indicators.rateUnavailable") : percentFormat.format(value / 100);
  const money = (cents: number, currency: string) =>
    new Intl.NumberFormat(language, { style: "currency", currency }).format(cents / 100);
  const timestamp = (value: string) => <p>{t("indicators.refreshedAt")} {instant(value, observationFormat)}</p>;
  const noSnapshot = t("indicators.noSnapshot");

  return (
    <div className="indicators">
      <h1>{t("indicators.title")}</h1>

      <KpiSection
        title={t("indicators.orders")}
        fields={[{ name: "from", type: "date" }, { name: "to", type: "date" }]}
        defaults={defaults.orders}
        validate={validateOrders}
        load={client.dailyOrders}
      >
        {(orders) => {
          if (orders.length === 0) return <p>{noSnapshot}</p>;
          let latest: string | null = null;
          for (const { refreshedAt } of orders) {
            if (refreshedAt && (!latest || Date.parse(refreshedAt) > Date.parse(latest))) latest = refreshedAt;
          }
          return <>
            {orders.length > 1 && latest && timestamp(latest)}
            <DataTable
              caption={t("indicators.dailyCounts")}
              headers={[
                t("indicators.date"), t("indicators.total"),
                ...orderStatuses.map((status) => t(`indicators.${status}`)),
                t("indicators.paymentRate"), t("indicators.expirationRate"), t("indicators.refreshedAt"),
              ]}
              rows={orders.map((order) => ({
                key: order.businessDate,
                cells: [
                  day(order.businessDate),
                  order.totalOrders === null ? noSnapshot : number(order.totalOrders),
                  ...orderStatuses.map((status) => number(order.countsByStatus[status])),
                  order.totalOrders === null ? "—" : rate(order.paymentRatePercent),
                  order.totalOrders === null ? "—" : rate(order.expirationRatePercent),
                  order.refreshedAt ? instant(order.refreshedAt, observationFormat) : "—",
                ],
              }))}
            />
          </>;
        }}
      </KpiSection>

      <KpiSection
        title={t("indicators.averageBasket")}
        fields={[{ name: "date", type: "date" }]}
        defaults={defaults.basket}
        validate={validateDay}
        load={client.averageBasket}
      >
        {({ businessDate, refreshedAt, baskets }) => (
          <>
            <p>{day(businessDate)}</p>
            {refreshedAt && timestamp(refreshedAt)}
            {refreshedAt === null ? <p>{noSnapshot}</p>
              : baskets.length === 0 ? <p>{t("indicators.noPaidOrders")}</p> : (
                <DataTable
                  caption={t("indicators.basketByCurrency")}
                  headers={[
                    t("indicators.currency"), t("indicators.average"), t("indicators.paidOrders"), t("indicators.itemsTotal"),
                  ]}
                  rows={baskets.map((basket) => ({
                    key: basket.currency,
                    cells: [
                      basket.currency, money(basket.averageBasketCents, basket.currency),
                      number(basket.paidOrderCount), money(basket.itemsTotalCents, basket.currency),
                    ],
                  }))}
                />
              )}
          </>
        )}
      </KpiSection>

      <KpiSection
        title={t("indicators.topSales")}
        description={t("indicators.salesBasis")}
        fields={[{ name: "date", type: "date" }, { name: "limit", type: "number" }]}
        defaults={defaults.sales}
        validate={validateSales}
        load={client.topSales}
      >
        {(sales) => sales === null ? <p>{noSnapshot}</p> : (
          <>
            <p>{day(sales.ranking.businessDate)}</p>
            {timestamp(sales.refreshedAt)}
            {sales.ranking.products.length === 0 && sales.ranking.variants.length === 0 ? (
              <p>{t("indicators.noSales")}</p>
            ) : (
              <>
                <DataTable
                  caption={t("indicators.topProducts")}
                  headers={[t("indicators.product"), t("indicators.units")]}
                  rows={sales.ranking.products.map((product) => ({
                    key: product.productId, cells: [formatCatalogueLabel(product.label), number(product.quantity)],
                  }))}
                />
                <DataTable
                  caption={t("indicators.topVariants")}
                  headers={[t("indicators.variant"), t("indicators.sku"), t("indicators.units"), t("indicators.history")]}
                  rows={sales.ranking.variants.map((variant) => ({
                    key: variant.variantId,
                    cells: [
                      formatCatalogueLabel(variant.label), variant.sku, number(variant.quantity),
                      <a
                        href={`#${historyId}`}
                        aria-label={t("indicators.historyFor", { sku: variant.sku })}
                        onClick={() => setVariantId(variant.variantId)}
                      >
                        {t("indicators.selectVariant")}
                      </a>,
                    ],
                  }))}
                />
              </>
            )}
          </>
        )}
      </KpiSection>

      <KpiSection
        title={t("indicators.stockSummary")}
        description={t("indicators.stockScope")}
        fields={[{ name: "slot", type: "datetime-local" }]}
        defaults={defaults.summary}
        validate={validateSummary}
        load={client.stockSummary}
      >
        {(summary) => summary === null ? <p>{noSnapshot}</p> : (
          <>
            <p>{t("indicators.slot")} {instant(summary.slotStart)}</p>
            {timestamp(summary.observedAt)}
            <DataTable
              caption={t("indicators.stockCounts")}
              headers={[t("indicators.metric"), t("indicators.value")]}
              rows={[
                { key: "observed", cells: [t("indicators.observedVariants"), number(summary.availableCount + summary.unavailableCount + summary.notInitializedCount)] },
                { key: "available", cells: [t("indicators.AVAILABLE"), number(summary.availableCount)] },
                { key: "low", cells: [t("indicators.LOW_STOCK"), number(summary.lowStockCount)] },
                { key: "unavailable", cells: [t("indicators.UNAVAILABLE"), number(summary.unavailableCount)] },
                { key: "uninitialized", cells: [t("indicators.NOT_INITIALIZED"), number(summary.notInitializedCount)] },
                { key: "rate", cells: [t("indicators.unavailableRate"), rate(summary.unavailableRatePercent)] },
              ]}
            />
          </>
        )}
      </KpiSection>

      <KpiSection
        id={historyId}
        title={t("indicators.history")}
        fields={[
          { name: "variantId", type: "text", value: variantId, onChange: setVariantId },
          { name: "from", label: "historyFrom", type: "datetime-local" },
          { name: "before", type: "datetime-local" },
        ]}
        defaults={defaults.history}
        validate={validateHistory}
        load={client.stockHistory}
        waitForSubmit
      >
        {(points, filters) => (
          <>
            <p>{t("indicators.variantId")} <code>{filters.variantId}</code></p>
            {points.length === 0 ? <p>{noSnapshot}</p> : (
              <DataTable
                caption={t("indicators.historyPoints")}
                headers={[
                  t("indicators.slot"), t("indicators.state"), t("indicators.quantity"), t("indicators.refreshedAt"),
                ]}
                rows={points.toSorted((a, b) => Date.parse(a.slotStart) - Date.parse(b.slotStart)).map((point) => ({
                  key: point.slotStart,
                  cells: [
                    instant(point.slotStart),
                    !point.snapshotPresent ? t("indicators.missingPoint")
                      : point.state === null ? t("indicators.variantNotObserved") : t(`indicators.${point.state}`),
                    number(point.quantity),
                    point.observedAt ? instant(point.observedAt, observationFormat) : "—",
                  ],
                }))}
              />
            )}
          </>
        )}
      </KpiSection>
    </div>
  );
}
