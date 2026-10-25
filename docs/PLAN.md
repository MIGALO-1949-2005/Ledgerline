# Ledgerline : plan d'apprentissage

Cocher chaque étape une fois faite ET comprise.

- [x] **0. Installer les outils** (à faire par Othmane, sources officielles uniquement) : JDK 21 (Eclipse Temurin), PostgreSQL, IntelliJ IDEA Community ou VS Code + extension Java. Vérifier `java -version`.
- [x] **1. Squelette** : projet Spring Boot (`backend/`) qui répond « Bonjour » sur `/api/hello`, et projet Angular (`frontend/`) qui l'affiche. Concepts : Maven, Spring Boot, API REST, Angular CLI.
- [x] **2. Base de données** : connexion PostgreSQL, première table `Product`, liste et ajout. Concepts : JPA, entité, repository, migrations (Flyway).
- [ ] **3. Contacts** : clients/fournisseurs, recherche, formulaire avec validation. Concepts : DTO, validation, formulaires Angular.
- [ ] **4. Utilisateurs et rôles** : connexion, droits par rôle. Concepts : Spring Security, JWT.
- [ ] **5. Ventes** : devis → commande, états, devis en PDF. Concepts : machine à états, transactions, génération PDF.
- [ ] **6. Stock** : mouvements, stock disponible, alerte de stock bas. Concepts : cohérence des données, requêtes agrégées.
- [ ] **7. Facturation** : facture depuis la commande, TVA, paiements. Concepts : `BigDecimal`, arrondis, tests de calcul.
- [ ] **8. Tableau de bord** : chiffre du mois, top produits, graphiques. Concepts : requêtes de statistiques, graphiques Angular.
- [ ] **9. Plus tard (au choix)** : fabrication, achats, application mobile, Docker, mise en ligne.
