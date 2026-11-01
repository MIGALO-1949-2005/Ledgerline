# Mettre Ledgerline en ligne : la liste de contrôle

Ledgerline est un projet d'apprentissage. **Ne le mets jamais en ligne avec de vraies données d'entreprise.**
Cette page dit ce qui est déjà prêt, puis le jour J pas à pas, puis comment faire vivre l'appli.

## Déjà prêt (étapes 9e et 15a à 15c)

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

## Le jour J, pas à pas (étape 15d)

C'est toi qui fais ces étapes, dans l'ordre. Coche chaque case avant de passer à la suivante.
Partout ci-dessous, `erp.mon-domaine.ma` est un exemple : remplace-le par ton vrai nom de domaine.

### 0. Avant de commencer

- [ ] Un **serveur VPS** loué chez un hébergeur : Ubuntu 24.04 LTS, 2 Go de mémoire au moins (Java est compilé sur le serveur), 20 Go de disque.
- [ ] Un **nom de domaine** acheté chez un registraire, avec accès à sa page « DNS ».
- [ ] Un gestionnaire de mots de passe pour garder les secrets que tu vas créer.

### 1. Préparer le serveur

1. Sur ton PC, crée une clé SSH (si tu n'en as pas) et donne la partie **publique** (`.pub`) à l'hébergeur à la création du serveur :
   ```bash
   ssh-keygen -t ed25519
   ```
2. Connecte-toi, puis mets le système à jour et active les mises à jour de sécurité automatiques :
   ```bash
   ssh utilisateur@ADRESSE_IP_DU_SERVEUR
   sudo apt update && sudo apt upgrade -y
   sudo apt install -y unattended-upgrades
   ```
3. Pare-feu : seulement SSH, HTTP et HTTPS.
   ```bash
   sudo ufw allow OpenSSH && sudo ufw allow 80,443/tcp && sudo ufw enable
   ```
   Attention : Docker **contourne** ce pare-feu pour les ports qu'il publie. C'est pour ça que seul Caddy a des `ports:` dans `docker-compose.prod.yml`. N'en ajoute jamais aux autres services.
4. Installe Docker en suivant la page officielle « Install Docker Engine on Ubuntu » (docs.docker.com), puis :
   ```bash
   sudo usermod -aG docker $USER
   ```
   Déconnecte-toi et reconnecte-toi, puis vérifie : `docker compose version`.

- [ ] `docker compose version` affiche une version.

### 2. Faire pointer le domaine vers le serveur (DNS)

1. Chez le registraire, ajoute un enregistrement **A** : nom `erp` (ou `@` pour le domaine nu) → l'adresse IPv4 du serveur. Si le serveur a une IPv6, ajoute aussi un **AAAA**.
2. Attends (de quelques minutes à quelques heures), puis vérifie depuis ton PC :
   ```bash
   nslookup erp.mon-domaine.ma
   ```

- [ ] `nslookup` renvoie l'adresse du serveur. **Ne lance rien avant** : sans DNS, Caddy n'obtient pas de certificat, et Let's Encrypt bloque après trop d'échecs.

### 3. Récupérer le code et écrire le `.env`

1. Le dépôt est privé : sur GitHub, ajoute au dépôt une **Deploy key** en lecture seule (une clé SSH créée sur le serveur), puis :
   ```bash
   git clone git@github.com:1949-2005/Ledgerline.git && cd Ledgerline
   cp .env.example .env && chmod 600 .env
   ```
2. Génère les secrets, un par un, et colle chacun dans `.env` (`nano .env`) :
   ```bash
   openssl rand -hex 24   # DB_PASSWORD
   openssl rand -hex 32   # JWT_SECRET
   openssl rand -hex 12   # FIRST_ADMIN_PASSWORD (garde-le dans ton gestionnaire)
   ```
3. Remplis aussi `DOMAIN=erp.mon-domaine.ma`, `FIRST_ADMIN_EMAIL` et l'identité `LEDGERLINE_COMPANY_*` (**fictive** : c'est un projet d'apprentissage).

- [ ] Plus aucun `CHANGE_MOI` dans le fichier : `grep CHANGE_MOI .env` n'affiche rien.
- [ ] Ces secrets ne sont **pas** ceux de ton PC.

Attention : `DB_PASSWORD` est fixé **au premier démarrage** (PostgreSQL crée la base avec). Le changer ensuite dans `.env` ne change pas celui de la base, et Java ne pourra plus s'y connecter.

### 4. Lancer

Pour raccourcir les commandes, crée un alias (à mettre aussi dans `~/.bashrc`) :
```bash
alias dc='docker compose -f docker-compose.yml -f docker-compose.prod.yml'
dc up -d --build
```
La première construction prend plusieurs minutes. Ensuite :
```bash
dc ps
dc logs caddy | grep -i certificate
```

- [ ] `dc ps` montre `db`, `backend`, `frontend`, `caddy` et `backup` en marche (`Up`).
- [ ] Les journaux de Caddy disent que le certificat a été obtenu (`certificate obtained successfully`).

### 5. Vérifier

- [ ] `https://erp.mon-domaine.ma` s'ouvre, avec le cadenas, sans avertissement.
- [ ] `http://erp.mon-domaine.ma` renvoie vers `https://`.
- [ ] HSTS est envoyé : `curl -sI https://erp.mon-domaine.ma | grep -i strict-transport` affiche une ligne.
- [ ] nginx est fermé : depuis ton PC, `curl -m 5 http://erp.mon-domaine.ma:8088` échoue.
- [ ] Connexion avec le premier admin, puis **Mon compte → changer le mot de passe**.
- [ ] Création des comptes nécessaires, chacun avec le bon rôle.
- [ ] Dans `.env`, remplace `FIRST_ADMIN_PASSWORD` par une nouvelle valeur au hasard que tu ne gardes pas (elle ne sert que sur une base vide), puis `dc up -d`.
- [ ] Une sauvegarde existe : `ls -lh backups/`.

### 6. Copier les sauvegardes ailleurs (chaque semaine)

Le dossier `backups/` est sur le serveur : si le serveur est perdu, les sauvegardes aussi. Depuis ton PC :
```bash
scp -r utilisateur@ADRESSE_IP_DU_SERVEUR:Ledgerline/backups ./sauvegardes-ledgerline
```

- [ ] Une première copie est sur ton PC.

## Variante gratuite : Oracle Cloud « Always Free » + DuckDNS (ce qui a été fait le 30/10/2026)

Le guide ci-dessus marche tel quel, avec ces différences :

1. **Serveur** : compte Oracle Cloud (carte demandée pour vérifier l'identité), région d'accueil définitive (Casablanca).
   Créer **d'abord le réseau** : Networking → Overview → « Create a VCN with internet connectivity ». Sinon, à la création du
   serveur, l'interrupteur « adresse IPv4 publique » reste bloqué.
2. **Instance** : Ubuntu 24.04, shape `VM.Standard.A1.Flex` (ARM) avec 2 OCPU et 12 Go (« Always Free-eligible »),
   sous-réseau **public**, adresse IPv4 publique, clé SSH `.pub` collée. L'utilisateur SSH est `ubuntu`.
   « Out of host capacity » = pas de machine libre : réessayer plus tard (la nuit ou tôt le matin).
3. **Pare-feu Oracle** : dans la « Default Security List » du réseau, ajouter une règle d'entrée TCP `0.0.0.0/0`, ports `80,443`.
   Sur le serveur, **ne pas activer `ufw`** : l'image Ubuntu d'Oracle a déjà son pare-feu (iptables) qui n'ouvre que SSH,
   et Docker ouvre lui-même 80 et 443 pour Caddy.
4. **Domaine** : sous-domaine gratuit sur duckdns.org (ex. `ledgerline-othmane.duckdns.org`) pointé sur l'IP du serveur.
   Le jeton DuckDNS est un secret : il ne sert pas à Ledgerline.
5. **Docker** : après `usermod -aG docker`, **se déconnecter et se reconnecter**, sinon `permission denied ... docker.sock`.
6. **Code** : la Deploy key se crée sur le serveur (`ssh-keygen -f ~/.ssh/github_deploy -N ""`) et se déclare dans
   `~/.ssh/config` (`Host github.com` / `IdentityFile ~/.ssh/github_deploy`).
7. **`.env`** : on peut générer les secrets sans les afficher :
   `sed -i "s|^JWT_SECRET=.*|JWT_SECRET=$(openssl rand -hex 32)|" .env` (même chose pour `DB_PASSWORD` et `FIRST_ADMIN_PASSWORD`).
8. **`scp` des sauvegardes** : à lancer depuis **le PC**, pas depuis le serveur ; sous PowerShell, viser `"$HOME\sauvegardes-ledgerline"`.

## Ensuite : faire vivre l'appli

| Quand | Quoi | Commande (sur le serveur, dans `Ledgerline/`) |
|---|---|---|
| Avant chaque mise à jour | Une sauvegarde à la main | `dc exec backup sh /scripts/sauvegarder.sh` |
| Nouvelle version sur `main` | Mettre à jour | `git pull && dc up -d --build` |
| Chaque mois | Reconstruire avec les correctifs de Java, nginx, PostgreSQL, Caddy | `dc pull && dc build --pull && dc up -d` |
| Chaque semaine | Copier `backups/` ailleurs | voir l'étape 6 |
| Souvent | Regarder l'état et les journaux ; la place sur le disque | `dc ps`, `dc logs --tail 100 backend`, `df -h` |
| En cas de besoin | Restaurer une sauvegarde (tout ce qui a été saisi après est perdu) | `sh scripts/restaurer.sh backups/ledgerline-AAAA-MM-JJ_HHMMSS.dump` |

### Être prévenu si le site tombe (étape 39)

Un service extérieur gratuit, UptimeRobot, appelle l'appli toutes les 5 minutes depuis Internet, comme un vrai visiteur. S'il n'obtient pas la bonne réponse, il envoie un e-mail « Down » ; quand l'appli répond de nouveau, un e-mail « Up ».

1. Sur la page d'inscription d'uptimerobot.com (offre gratuite), taper l'adresse à surveiller : `https://ledgerline-othmane.duckdns.org/api/hello` (publique, sans connexion), puis créer le compte (Google ou Github).
2. Le moniteur est créé tout seul : type **HTTP(s)**, toutes les 5 minutes, alerte par e-mail à l'adresse du compte. Il passe « Down » si la page ne répond pas ou renvoie une erreur (par exemple 502 de nginx quand le backend est arrêté).
3. Tester une fois pour de vrai : `dc stop backend`, attendre l'e-mail « Down », puis `dc start backend` et attendre l'e-mail « Up ». Fait le 01/11/2026 : panne vue au contrôle suivant (cause « 502 Bad Gateway »), retour « Up » 5 minutes plus tard. Compter jusqu'à 5 minutes avant la première alerte : le contrôle n'a lieu que toutes les 5 minutes.

Pour aller plus loin : un moniteur de type **Keyword** (« + New », mot-clé `Bonjour`, alerte quand il est absent) vérifie en plus que la réponse vient bien de **notre** backend ; une page d'erreur qui répondrait « 200 OK » ne suffirait plus à le tromper. Le type d'un moniteur ne se change pas : il faut en créer un nouveau et supprimer l'ancien.

Limite : `/api/hello` ne lit pas la base de données. Si seule PostgreSQL tombe, aucune alerte ne part (mais `dc ps` la montre arrêtée). Plus tard : un point de santé qui interroge aussi la base (Spring Boot Actuator, `/actuator/health`).

Le certificat HTTPS se renouvelle tout seul (Caddy).

## En cas de problème

| Symptôme | Cause probable | Que faire |
|---|---|---|
| Caddy n'obtient pas de certificat | Le DNS ne pointe pas (encore) vers le serveur, ou le port 80 est fermé | `nslookup`, `sudo ufw status`, puis `dc restart caddy` |
| `backend` redémarre sans arrêt | Variable manquante ou ICE qui n'a pas 15 chiffres | `dc logs --tail 50 backend` : le message dit laquelle |
| Java ne se connecte pas à la base (`password authentication failed`) | `DB_PASSWORD` changé après le premier démarrage | Remettre l'ancien `DB_PASSWORD` dans `.env` |
| « Trop d'essais de connexion » pour toi | 5 mauvais mots de passe en 15 min | Attendre ; ou `dc restart backend` (les compteurs sont en mémoire) |
| `dc` dit qu'une variable manque | `.env` incomplet | Comparer avec `.env.example` |

## Vérifier qu'une version est saine

Le CI fait déjà, à chaque pull request : les tests Java (dont des tests de sécurité sur un vrai serveur HTTP), les tests Angular, puis l'appli complète dans Docker, deux fois : comme sur ton PC (accueil, API, cookie HttpOnly, en-têtes de sécurité), et comme en ligne avec Caddy (HTTPS, HSTS, nginx fermé, fausse adresse IP ignorée, sauvegarde et restauration).
