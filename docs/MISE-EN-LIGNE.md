# Mettre Ledgerline en ligne : la liste de contrôle

Ledgerline est un projet d'apprentissage. **Ne le mets jamais en ligne avec de vraies données d'entreprise.**
Cette page explique ce qui est déjà prêt, et ce qu'il resterait à faire pour une vraie mise en ligne.

## Déjà prêt (étape 9e)

| Sujet | Où | Ce que ça protège |
|---|---|---|
| Jeton dans un cookie **HttpOnly, Secure, SameSite=Strict** | `AuthCookie.java` | Un script piraté (faille XSS) ne peut pas voler le jeton |
| **CSRF** : cookie `XSRF-TOKEN` + en-tête `X-XSRF-TOKEN` | `SecurityConfig.java`, `app.config.ts` | Un autre site ne peut pas faire écrire ton navigateur à ta place |
| Toute écriture non listée est refusée | `SecurityConfig.java` | Une nouvelle route oubliée reste fermée |
| Profil `prod` | `application-prod.properties` | Pas de détails techniques dans les erreurs ; HTTPS reconnu derrière un proxy |
| En-têtes de sécurité (CSP, anti-cadre, nosniff…) | `frontend/nginx.conf` | Limite ce qu'un script injecté pourrait faire |
| Secrets hors de Git | `.env` (ignoré), `.env.example` (modèle) | Les mots de passe ne partent jamais sur GitHub |
| Images Docker sans outils de compilation, Java sans `root` | `backend/Dockerfile`, `frontend/Dockerfile` | Moins de choses à attaquer dans un conteneur |

## À faire le jour d'une vraie mise en ligne

1. **Choisir un hébergeur** qui fait tourner `docker compose` (un petit serveur VPS) ou des conteneurs gérés.
2. **HTTPS obligatoire.** Mettre devant nginx un proxy qui obtient un certificat gratuit (Let's Encrypt), par exemple Caddy ou Traefik. Puis, dans `frontend/nginx.conf`, **activer la ligne `Strict-Transport-Security`**.
3. **Nouveaux secrets** dans le `.env` du serveur : jamais les mêmes que sur ton PC. Ils doivent être longs et générés au hasard.
4. **Premier admin** : après la première connexion, créer de vrais comptes, puis changer ou retirer `FIRST_ADMIN_PASSWORD` du `.env`.
5. **Sauvegardes de la base**, par exemple chaque nuit avec `pg_dump`. Tester **une restauration** au moins une fois.
6. **Limiter les essais de connexion** (contre les attaques par force brute). C'est à ajouter dans le code ou dans le proxy.
7. **Mises à jour** : reconstruire les images régulièrement (failles corrigées dans Java, nginx, PostgreSQL).
8. **Surveiller** : regarder les journaux (`docker compose logs`) et être prévenu si l'appli ne répond plus.
9. **Identité légale de la société** : remplacer les valeurs fictives de `ledgerline.company.*` par des variables d'environnement (`LEDGERLINE_COMPANY_NAME`, `_ADDRESS`, `_ICE`, `_TAX_ID`, `_TRADE_REGISTER`, `_PROFESSIONAL_TAX`, `_PHONE`, `_EMAIL`). Un ICE qui n'a pas 15 chiffres empêche le démarrage.

## Vérifier qu'une version est saine

Le CI fait déjà, à chaque pull request : les tests Java (dont des tests de sécurité sur un vrai serveur HTTP), les tests Angular, puis l'appli complète dans Docker. Ce dernier test vérifie l'accueil, l'API, la connexion par cookie HttpOnly et les en-têtes de sécurité.
