# Carte des fichiers

- `CLAUDE.md` — règles du projet, lues par chaque session
- `docs/SPEC.md` — objectifs, architecture, modèle de données
- `docs/PLAN.md` — étapes d'apprentissage à cocher
- `backend/` — serveur Spring Boot 4 (Java 21, Maven : lancer avec `mvnw.cmd spring-boot:run`)
  - `src/main/java/dev/ledgerline/BackendApplication.java` — point de départ du serveur
  - `src/main/java/dev/ledgerline/HelloController.java` — API `GET /api/hello`
  - `src/main/java/dev/ledgerline/product/` — module Produit : entité, repository, API `/api/products`
  - `src/main/resources/application.properties` — réglages (sans secret)
  - `src/main/resources/application-local.properties` — mot de passe de la base (ignoré par Git ; modèle : `.example`)
  - `src/main/resources/db/migration/` — migrations Flyway (`V1__…sql`, `V2__…sql`)
  - `src/test/java/dev/ledgerline/` — tests JUnit
- `frontend/` — écran Angular (lancer avec `npm start`, tests avec `npx ng test`)
  - `src/app/app.ts` / `app.html` — page d'accueil, affiche le message de `/api/hello`
  - `src/app/products/` — page Produits (liste + ajout) et `product.service.ts` (appels à `/api/products`)
  - `src/app/app.config.ts` — services globaux (dont `HttpClient`)
  - `src/app/app.spec.ts` — tests (Vitest)
  - `proxy.conf.json` — envoie `/api/...` vers le backend (port 8080) pendant le développement
- `.claude/launch.json` — lancement du frontend dans l'aperçu de Claude
