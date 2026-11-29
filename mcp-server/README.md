# FlowerShop MCP Server (flowershop-mcp)

Serveur Model Context Protocol (specification 2026-07-28) servant d'agregateur entre un hote IA (Claude Desktop, VS Code / Copilot, MCP Inspector, agent maison) et les microservices FlowerShop via l'API Gateway.

## Fonctionnalites exposees

- Tools (Catalogue - public) : list_categories, search_products, get_product_details
- Tools (Commandes - authentifies Bearer) : list_my_orders, get_order_details, track_order_delivery, cancel_order (action destructive avec confirmation requise)
- Tools (Utilisateur - authentifies Bearer) : get_my_profile, list_my_addresses
- Resources : flowershop://catalog/categories, flowershop://catalog/languages
- Prompts : suivi-commande, idee-bouquet

## Installation et tests locaux

1. Creer l'environnement virtuel : python3 -m venv .venv && source .venv/bin/activate
2. Installer : pip install -e ".[dev]"
3. Lancer les tests : pytest
4. Verifier le lint : ruff check src tests

## Execution

- Mode stdio (dev local et MCP Inspector) : mcp dev src/flowershop_mcp/server.py
- Mode Streamable HTTP (expose POST /mcp sans etat) : MCP_TRANSPORT=streamable-http MCP_HOST=0.0.0.0 MCP_PORT=8090 flowershop-mcp
