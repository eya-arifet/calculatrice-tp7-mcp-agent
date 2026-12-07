# TP7 Spring AI : Microservices « Calculatrice » agentiques avec MCP et Gemini

**Étudiante :** Eya Arifet  
**Matière :** Architecture MicroServices  
**Filière :** MPSRCC1  
**Année Universitaire :** 2026–2027  

---

## 1. Idée générale du TP et architecture

Ce TP fait évoluer l'architecture Spring Cloud des TP4 à TP6 vers une **architecture de microservices agentiques**. Au lieu d'appeler manuellement les endpoints REST ou gRPC, l'utilisateur formule ses demandes en français auprès d'un agent IA (**`assistant-service`**), propulsé par **Spring AI** et le modèle **Google Gemini** (`gemini-2.5-flash`).

* **Exposition d'outils MCP (`@McpTool`) :** `calcul-service` (4 outils : `somme`, `soustraction`, `produit`, `division`) et `historique-service` (3 outils : `enregistrerOperation`, `listerOperations`, `lireOperation`) deviennent des serveurs **MCP (Model Context Protocol)** via le point d'entrée `POST /mcp`, tout en conservant leurs API REST et gRPC existantes.
* **Orchestration par l'agent (`assistant-service`) :** L'agent découvre automatiquement les 7 outils MCP au démarrage, gère la mémoire de conversation (`ChatMemory`), interroge Gemini pour choisir l'outil adapté, puis exécute les appels d'outils.
* **Routage dynamique et mode sans session (`STATELESS`) :** En configurant les URLs MCP vers la passerelle (`gateway-service` sur le port `8888`) et en activant `spring.ai.mcp.server.protocol=STATELESS`, les appels MCP bénéficient de la découverte Eureka et de la répartition de charge entre les deux instances de `calcul-service` (`8081` et `8083`).

### Services et ports de l'architecture

| Service | Port(s) | Rôle |
| :--- | :--- | :--- |
| **`eureka-service`** | `8761` | Annuaire de découverte des services (Spring Cloud Netflix Eureka). |
| **`config-service`** | `9999` | Serveur de configuration centralisé lié au dépôt Git `calculatrice-config-repo`. |
| **`gateway-service`** | `8888` | Passerelle API dynamique (`lb://...`), point d'entrée unique pour REST, Swagger UI et MCP. |
| **`calcul-service` (x2)** | `8081` / `9091` et `8083` / `9093` | Microservice de calcul exposant REST, gRPC et le serveur MCP (`POST /mcp`). |
| **`historique-service`** | `8082` | Gestion de l'historique (REST + serveur MCP `POST /mcp`), appelle `calcul-service` en gRPC. |
| **`assistant-service`** | `8090` | Microservice agent IA (client MCP + Gemini + mémoire de conversation), expose `GET /chat` et `GET /outils`. |

---

## 2. Ordre de démarrage

1. **`eureka-service`** (`8761`)
2. **`config-service`** (`9999`)
3. **`calcul-service` — instance 1** (`8081`, gRPC `9091`)
4. **`calcul-service` — instance 2** (`8083`, gRPC `9093` avec `--server.port=8083 --spring.grpc.server.port=9093`)
5. **`historique-service`** (`8082`)
6. **`assistant-service`** (`8090`, avec la variable d'environnement `GEMINI_API_KEY`)
7. **`gateway-service`** (`8888`)

---

## 3. Validations et tests effectués

### A. Découverte des services et configuration centralisée
* **Registre Eureka (`http://localhost:8761/`) :** Vérification de l'état `UP` de l'ensemble des services, dont `CALCUL-SERVICE` (2 instances : `8081` et `8083`), `HISTORIQUE-SERVICE` (`8082`), `ASSISTANT-SERVICE` (`8090`), `CONFIG-SERVICE` (`9999`) et `GATEWAY-SERVICE` (`8888`).
* **Config Server (`http://localhost:9999/assistant-service/default`) :** Validation du chargement des propriétés depuis `calculatrice-config-repo` (`assistant-service.properties` et `application.properties`), tout en gardant `GEMINI_API_KEY` hors du dépôt Git.
* **Découverte des outils MCP (`GET /outils`) :** Vérification que l'agent découvre bien les **7 outils** exposés par `calcul-service` et `historique-service`.

### B. Scénarios de dialogue et mémoire de conversation (`GET /chat`)
Tests réalisés depuis Swagger UI (`http://localhost:8090/swagger-ui.html` puis via la passerelle `http://localhost:8888/swagger-ui.html`) sur la conversation `tp7` :
* **Calculs via outils MCP :** Appel automatique de `somme`, `produit` et gestion explicite de l'erreur de `division` par zéro reformulée par Gemini.
* **Enregistrement et consultation d'historique :** Appel de `enregistrerOperation` (qui déclenche un appel gRPC de `historique-service` vers `calcul-service`) et de `listerOperations`, avec cohérence vérifiée sur l'API REST `GET /operations`.
* **Mémoire de conversation (`ChatMemory`) :** Réutilisation du résultat de la première opération dans une question suivante au sein de la même conversation `tp7`.
* **Respect du prompt système :** Réponse exacte `JE NE SAIS PAS` pour une question hors périmètre (ex. capitale de la Tunisie) et rejet d'un opérateur non supporté (`racine`).

### C. Intégration passerelle (`8888`) et répartition de charge MCP (`STATELESS`)
* **Routage dynamique via `gateway-service` :** Validation des appels `GET /assistant-service/outils`, `GET /assistant-service/chat` et `GET /historique-service/operations/4` via le port unique `8888`.
* **Mode `STATELESS` et Load Balancing :** Passage des URLs MCP de `assistant-service` sur `http://localhost:8888/calcul-service` et `http://localhost:8888/historique-service` avec `spring.ai.mcp.server.protocol=STATELESS`. L'envoi répété de requêtes de calcul confirme l'alternance des traces `MCP somme` entre les instances `8081` et `8083`, ainsi que la continuité de service lors de l'arrêt temporaire de l'instance `8083`.

---

## 4. Captures d'écran finales incluses

Conformément aux consignes de rendu (3 à 5 captures finales représentatives) :

### 1. Eureka Dashboard
État `UP` des microservices enregistrés, dont les deux instances de `CALCUL-SERVICE` et `ASSISTANT-SERVICE`.

![Eureka Dashboard](tp7/eureka.png)

### 2. Découverte des outils MCP
Liste des 7 outils MCP exposés par l'agent.

![Découverte des outils MCP](tp7/gateway_req1.png)

### 3. Validation via la passerelle
Exécution d'un calcul, enregistrement dans l'historique et lecture de l'opération via le port `8888`.

![Calcul via la passerelle](tp7/gateway_req2.png)
![Enregistrement dans l'historique](tp7/gateway_req3.png)
![Lecture de l'opération](tp7/gateway_req4.png)

### 4. Dialogues de l'agent
Validation des appels d'outils, de la mémoire conversationnelle et des contraintes du prompt système.

![Dialogue Q1](tp7/Q1.png)
![Dialogue Q2](tp7/Q2.png)
![Dialogue Q7](tp7/Q7.png)
![Dialogue Q8](tp7/Q8.png)
![Dialogue Q9](tp7/Q9.png)
