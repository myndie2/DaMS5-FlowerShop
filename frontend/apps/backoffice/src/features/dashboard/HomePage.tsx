import { useTranslation } from "@flowershop/i18n";
import { Link } from "react-router-dom";

export function HomePage() {
  const { t } = useTranslation();
  const sections = [
    { to: "/products", title: t("products.title"), description: t("dashboardHome.products"), icon: "✿" },
    { to: "/inventory", title: t("inventory.title"), description: t("dashboardHome.inventory"), icon: "◌" },
    { to: "/promotions", title: t("promotions.title"), description: t("dashboardHome.promotions"), icon: "✦" },
    { to: "/indicateurs", title: t("indicators.title"), description: t("dashboardHome.indicators"), icon: "↗" },
  ];
  return <div className="dashboard-home">
    <header className="dashboard-intro">
      <p className="dashboard-eyebrow">EDEN · {t("dashboardHome.workspace")}</p>
      <h1>{t("backoffice.dashboard")}</h1>
      <p>{t("dashboardHome.intro")}</p>
      <a className="dashboard-store-link" href="/hello/?view=catalogue">{t("dashboardHome.store")} <span aria-hidden="true">↗</span></a>
    </header>
    <section aria-labelledby="dashboard-actions-title" className="dashboard-actions">
      <div className="dashboard-section-title"><h2 id="dashboard-actions-title">{t("dashboardHome.quickAccess")}</h2><span aria-hidden="true">✳</span></div>
      <div className="dashboard-grid">{sections.map((section) => <Link className="dashboard-card" to={section.to} key={section.to}>
        <span className="dashboard-card-icon" aria-hidden="true">{section.icon}</span>
        <div><h3>{section.title}</h3><p>{section.description}</p></div>
        <span className="dashboard-card-arrow" aria-hidden="true">↗</span>
      </Link>)}</div>
    </section>
  </div>;
}
