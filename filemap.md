# Carte des fichiers

- `CLAUDE.md` — règles du projet, lues par chaque session
- `docs/SPEC.md` — objectifs, architecture, modèle de données
- `docs/PLAN.md` — étapes d'apprentissage à cocher
- `backend/` — serveur Spring Boot 4 (Java 21, Maven : lancer avec `mvnw.cmd spring-boot:run`)
  - `src/main/java/dev/ledgerline/BackendApplication.java` — point de départ du serveur
  - `src/main/java/dev/ledgerline/HelloController.java` — API `GET /api/hello`
  - `src/main/resources/application.properties` — réglages (sans secret)
  - `src/test/java/dev/ledgerline/` — tests JUnit
- `frontend/` — (étape 1) écran Angular
