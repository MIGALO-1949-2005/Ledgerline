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
| **Essais de connexion limités** : 5 échecs par email ou 20 par adresse IP en 15 min → 429 (étape 15a) | `LoginThrottle.java` | Deviner un mot de passe par milliers d'essais (force brute) |
| **Sauvegarde quotidienne** de la base (14 jours gardés) ; restauration testée dans le CI (étape 15c) | `scripts/sauvegarder.sh`, `scripts/restaurer.sh`, `docker-compose.prod.yml` | Perdre toutes les données sur une panne ou une fausse manipulation |
| **HTTPS automatique** (Caddy + Let's Encrypt), http → https, **HSTS** ; seul Caddy est ouvert vers Internet (étape 15b) | `Caddyfile`, `docker-compose.prod.yml` | Mots de passe et cookies lisibles sur le réseau ; fausse adresse IP pour échapper au blocage |

## À faire le jour d'une vraie mise en ligne

1. **Choisir un hébergeur** qui fait tourner `docker compose` (un petit serveur VPS) ou des conteneurs gérés.
2. **HTTPS** : prêt (Caddy). Sur le serveur, mettre `DOMAIN=` le vrai nom de domaine dans `.env`, faire pointer le DNS vers le serveur, ouvrir les ports 80 et 443, puis lancer `docker compose -f docker-compose.yml -f docker-compose.prod.yml up -d --build`. Ne jamais ouvrir nginx (8088) vers Internet.
3. **Nouveaux secrets** dans le `.env` du serveur : jamais les mêmes que sur ton PC. Ils doivent être longs et générés au hasard.
4. **Premier admin** : après la première connexion, créer de vrais comptes, puis changer ou retirer `FIRST_ADMIN_PASSWORD` du `.env`.
5. **Sauvegardes** : prêtes (étape 15c). Elles arrivent dans le dossier `backups/` du serveur, une fois au démarrage puis toutes les 24 h.
   - Sauvegarder à la main (avant une mise à jour) : `docker compose -f docker-compose.yml -f docker-compose.prod.yml exec backup sh /scripts/sauvegarder.sh`
   - Restaurer : `sh scripts/restaurer.sh backups/ledgerline-AAAA-MM-JJ_HHMMSS.dump` (tout ce qui a été saisi après est perdu).
   - **Copier `backups/` ailleurs** régulièrement (ton PC, un stockage en ligne) : si le serveur est perdu, les sauvegardes qui sont dessus aussi.
6. **Essais de connexion** : prêt (étape 15a). Les compteurs sont en mémoire : ils repartent de zéro à chaque redémarrage.
7. **Mises à jour** : reconstruire les images régulièrement (failles corrigées dans Java, nginx, PostgreSQL).
8. **Surveiller** : regarder les journaux (`docker compose logs`) et être prévenu si l'appli ne répond plus.
9. **Identité légale de la société** : les variables `LEDGERLINE_COMPANY_*` du `.env` (modèle dans `.env.example`) sont obligatoires en ligne. Un ICE qui n'a pas 15 chiffres empêche le démarrage.

## Vérifier qu'une version est saine

Le CI fait déjà, à chaque pull request : les tests Java (dont des tests de sécurité sur un vrai serveur HTTP), les tests Angular, puis l'appli complète dans Docker. Ce dernier test vérifie l'accueil, l'API, la connexion par cookie HttpOnly et les en-têtes de sécurité.
