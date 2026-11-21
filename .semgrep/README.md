# Règles SAST FlowerShop

Les fichiers `rules/java.yml` et `rules/typescript.yml` sont des copies locales
respectives des packs `p/java` et `p/typescript` du Semgrep Registry, téléchargées
le 21 novembre 2026 lors de la mise en place de l’issue #83.

Sources :
- https://semgrep.dev/c/p/java
- https://semgrep.dev/c/p/typescript

Les fichiers sont conservés sans modification, avec leurs métadonnées et
mentions de licence. Les conditions applicables aux règles doivent être
respectées ; elles sont distinctes de la licence du moteur Semgrep.
Voir https://semgrep.dev/docs/licensing.

`rules/SHA256SUMS` fige les octets retenus. Le script vérifie ces empreintes avant
chaque analyse. Le scan CI ne télécharge pas de règles et ne nécessite pas de
compte Semgrep. La première analyse exploratoire a exécuté 134 règles sur
317 fichiers Java/TypeScript/JavaScript, sans détection ni erreur. Ce constat ne
constitue pas une garantie d’absence de vulnérabilité.