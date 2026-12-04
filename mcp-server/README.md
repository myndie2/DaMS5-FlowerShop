# FlowerShop MCP Server (flowershop-mcp)

Serveur Model Context Protocol qui expose les API FlowerShop à un hôte MCP, via la Gateway.

## Fonctionnalités exposées

- Tools (Catalogue - public) : list_categories, search_products, get_product_details
- Tools (Commandes - authentifiés Bearer) : list_my_orders, get_order_details, track_order_delivery, cancel_order (action destructive avec confirmation requise)
- Tools (Utilisateur - authentifiés Bearer) : get_my_profile, list_my_addresses
- Resources : flowershop://catalog/categories, flowershop://catalog/languages
- Prompts : suivi-commande, idee-bouquet

## Recette avec la Gateway locale

Le composant dispose d’un [Dockerfile](Dockerfile) et des transports stdio et
Streamable HTTP. Les jobs et manifestes de cette branche ne définissent aucun
déploiement MCP. Les trois interfaces appellent l’API Gateway directement.

Le serveur exige Python ≥ 3.11. Depuis `mcp-server/`, en Bash, préparez le
fichier et l’environnement virtuel :

```bash
test -e .env || cp .env.example .env
python3 -m venv .venv
source .venv/bin/activate
pip install -e '.[dev]'
pytest
ruff check src tests
```

Éditez `.env` et fixez `FLOWERSHOP_GATEWAY_URL=http://localhost:8085` (sans
`/api/v1`). Le défaut MCP est 8080. Laissez le jeton vide pour le catalogue
public. Les outils privés requièrent un Bearer utilisateur de recette géré
par le client. Gardez tout jeton éventuel hors Git et des sorties.

Dans un second terminal, vérifiez d’abord les langues via
`curl -fsS http://localhost:8085/api/v1/catalog/languages`. HTTP 200 confirme la
route et ses dépendances. Depuis `mcp-server/`, avec l’environnement virtuel
activé, démarrez `flowershop-mcp` en stdio depuis votre hôte MCP. Pour l’Inspector, sélectionnez
STDIO et utilisez le chemin absolu de la commande `.venv/bin/flowershop-mcp`
avec le dossier `mcp-server/` comme répertoire de travail. Listez les outils puis
appelez `list_categories` ou la ressource `flowershop://catalog/languages`. Le
résultat doit correspondre au catalogue de la même Gateway.

Pour un essai HTTP sur le poste, depuis le même dossier :

```sh
MCP_TRANSPORT=streamable-http MCP_HOST=127.0.0.1 MCP_PORT=8090 flowershop-mcp
```

Connectez l’hôte MCP à `http://127.0.0.1:8090/mcp` en Streamable HTTP et
répétez la lecture publique. En cas d’échec, vérifiez le mode, le chemin
`MCP_PATH`, l’origine du client HTTP et l’URL de la Gateway dans `.env`.
