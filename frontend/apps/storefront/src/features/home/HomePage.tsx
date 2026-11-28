import { AccountControls } from "../../components/AccountControls";
import { useAuth } from "../../lib/auth";
import { useState } from "react";
import { Link } from "react-router-dom";
import { PlantArt } from "../../components/PlantArt";

const collections = [
  {
    id: "plant",
    number: "01",
    name: "Plantes d’intérieur",
    title: "Un intérieur qui respire.",
    description:
      "Du petit coin de bureau à la pièce baignée de lumière, les plantes invitent le vivant dans votre quotidien.",
  },
  {
    id: "flowers",
    number: "02",
    name: "Fleurs & bouquets",
    title: "Les petites attentions fleurissent.",
    description:
      "Une couleur, un parfum, une occasion : les fleurs donnent une forme aux émotions et illuminent les moments simples.",
  },
  {
    id: "pots",
    number: "03",
    name: "Pots & accessoires",
    title: "Le détail qui change tout.",
    description:
      "Des formes douces et des matières chaleureuses pour imaginer un écrin à vos plantes et composer votre univers.",
  },
] as const;

export function HomePage() {
  const session = useAuth();
  const [selected, setSelected] = useState<(typeof collections)[number]>(
    collections[0],
  );
  return (
    <>
      <a className="skip-link" href="#contenu">
        Aller au contenu
      </a>
      <header className="site-header">
        <a className="brand" href="#accueil" aria-label="EDEN, accueil">
          EDEN<span aria-hidden="true">✳</span>
        </a>
        <nav aria-label="Navigation principale">
          <a href="#accueil">Accueil</a>
          {session.isAuthenticated && <>
            <Link to="?view=catalogue">Catalogue</Link>
            <Link to="?view=cart">Panier</Link>
            <Link to="?view=orders">Mes commandes</Link>
          </>}
          <a href="#collections">Nos univers</a>
          <a href="#apropos">À propos</a>
        </nav>
        <AccountControls />
      </header>
      <main id="contenu">
        <section id="accueil" className="hero" aria-labelledby="hero-title">
          <div className="hero-copy">
            {session.isAuthenticated && (
              <p className="welcome-message" role="status">
                Bienvenue chez EDEN, {session.username}.
              </p>
            )}
            <p className="eyebrow">UNE PLACE POUR LE VIVANT</p>
            <h1 id="hero-title">
              La nature,
              <br />
              <em>tout simplement.</em>
            </h1>
            <p className="intro">
              Des fleurs et des bouquets pour fleurir votre quotidien et partager vos plus belles attentions.
            </p>
            {session.isAuthenticated ? (
              <Link className="button" to="?view=catalogue">Explorer nos univers <span aria-hidden="true">↗</span></Link>
            ) : (
              <button className="button" type="button" onClick={() => void session.login().catch(() => undefined)}>
                Explorer nos univers <span aria-hidden="true">↗</span>
              </button>
            )}
            <div className="hero-footnote">
              <span className="small-flower" aria-hidden="true">
                ✳
              </span>
              <span>
                Un peu de vert.
                <br />
                Beaucoup de douceur.
              </span>
            </div>
          </div>
          <div className="hero-art">
            <PlantArt />
            <span className="art-caption">LE BONHEUR PREND RACINE.</span>
          </div>
        </section>
        <div className="section-divider">
          <span>LE VIVANT, AU QUOTIDIEN</span>
          <span aria-hidden="true">✳</span>
          <span>BIENVENUE CHEZ EDEN</span>
        </div>
        <section
          id="collections"
          className="collections"
          aria-labelledby="collections-title"
        >
          <div className="section-heading">
            <div>
              <p className="eyebrow">À CHAQUE ENVIE, SON UNIVERS</p>
              <h2 id="collections-title">Cultivez ce qui vous ressemble.</h2>
            </div>
            <p>
              Une touche de couleur, une nouvelle feuille,
              <br />
              un petit coin à réinventer.
            </p>
          </div>
          <div className="collection-grid">
            {collections.map((collection) => (
              <button
                key={collection.id}
                type="button"
                className="collection"
                aria-pressed={selected.id === collection.id}
                onClick={() => setSelected(collection)}
              >
                <div className="collection-art">
                  <PlantArt kind={collection.id} />
                </div>
                <span className="collection-label">
                  <span>
                    <small>{collection.number}</small>
                    {collection.name}
                  </span>
                  <span aria-hidden="true">↗</span>
                </span>
              </button>
            ))}
          </div>
          <div className="collection-story" aria-live="polite">
            <h3>{selected.title}</h3>
            <p>{selected.description}</p>
          </div>
        </section>
        <section id="apropos" className="about" aria-labelledby="about-title">
          <span className="about-flower" aria-hidden="true">
            ✳
          </span>
          <div>
            <p className="eyebrow">L’ESPRIT EDEN</p>
            <h2 id="about-title">
              Faire une place
              <br />
              aux choses simples.
            </h2>
            <p>
              Nous aimons les espaces qui vivent, les couleurs qui apaisent et
              les petits gestes qui embellissent une journée. EDEN est une
              invitation à renouer avec la nature, à votre rythme.
            </p>
          </div>
        </section>
      </main>
      <footer>
        <a className="brand" href="#accueil">
          EDEN<span aria-hidden="true">✳</span>
        </a>
        <p>Une touche de nature, chez vous.</p>
        <a href="#accueil">Retour en haut ↑</a>
      </footer>
    </>
  );
}
