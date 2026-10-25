# Ledgerline

Mini-ERP personnel pour APPRENDRE (pas pour PROFILACIER). Utilisateur : Othmane, débutant en Java, connaît TypeScript (Astro). Il écrit en français ; réponses courtes, étapes numérotées, mots simples.

## Stack
Java 21 + Spring Boot 3 (backend, Maven wrapper `mvnw`), Angular (frontend, TypeScript), PostgreSQL. API REST JSON entre les deux.

## Règles
- Mode apprentissage : avant chaque étape, expliquer le concept en 3 à 5 phrases ; après, dire ce qui a été appris et proposer un petit exercice. Ne pas tout écrire d'un coup : une étape du PLAN à la fois, validée par l'utilisateur.
- Uniquement des données d'exemple. Aucune donnée réelle de PROFILACIER ni d'aucune entreprise.
- Argent : `BigDecimal` côté Java, jamais `double` ; montants en chaîne ou centimes côté Angular.
- Aucun mot de passe ni secret dans Git : `application-local.properties` et `.env` sont ignorés.
- Chaque module a ses tests (JUnit côté Java).

## Où lire
- `docs/SPEC.md` : objectifs, architecture, modèle de données.
- `docs/PLAN.md` : les étapes, à cocher au fur et à mesure.
- `filemap.md` : carte des dossiers (à tenir à jour).
