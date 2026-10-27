# Ledgerline : plan d'apprentissage

Cocher chaque étape une fois faite ET comprise.

- [x] **0. Installer les outils** (à faire par Othmane, sources officielles uniquement) : JDK 21 (Eclipse Temurin), PostgreSQL, IntelliJ IDEA Community ou VS Code + extension Java. Vérifier `java -version`.
- [x] **1. Squelette** : projet Spring Boot (`backend/`) qui répond « Bonjour » sur `/api/hello`, et projet Angular (`frontend/`) qui l'affiche. Concepts : Maven, Spring Boot, API REST, Angular CLI.
- [x] **2. Base de données** : connexion PostgreSQL, première table `Product`, liste et ajout. Concepts : JPA, entité, repository, migrations (Flyway).
- [x] **3. Contacts** : clients/fournisseurs, recherche, formulaire avec validation. Concepts : DTO, validation, formulaires Angular.
- [x] **4. Utilisateurs et rôles** : connexion, droits par rôle. Concepts : Spring Security, JWT.
- [x] **5. Ventes** : devis → commande, états, devis en PDF. Concepts : machine à états, transactions, génération PDF.
- [x] **6. Stock** : mouvements, stock disponible, alerte de stock bas. Concepts : cohérence des données, requêtes agrégées.
- [x] **7. Facturation** : facture depuis la commande, TVA, paiements. Concepts : `BigDecimal`, arrondis, tests de calcul.
- [x] **8. Tableau de bord** : chiffre du mois, top produits, graphiques. Concepts : requêtes de statistiques, graphiques Angular.
- [x] **9. Pour aller plus loin** (tout, dans cet ordre : d'abord les fonctions, puis l'emballage, puis la mise en ligne)
  - [x] **9a. Achats** : commande fournisseur, réception qui fait entrer le stock. Concepts : réutiliser une machine à états, mouvements de stock liés.
  - [x] **9b. Améliorations** : modifier un devis brouillon, PDF de facture, page Utilisateurs (admin). Concepts : PUT/remplacement de lignes, gestion des comptes.
  - [x] **9c. Fabrication** : nomenclature (de quoi est fait un produit), ordre de fabrication qui consomme les composants et produit le fini. Concepts : relations produit ↔ composants, transaction multi-mouvements.
  - [x] **9d. Docker** : base + backend + frontend lancés d'une seule commande. Concepts : image, conteneur, docker compose.
  - [x] **9e. Préparer la mise en ligne** : cookie HttpOnly, HTTPS, réglages de production. Concepts : sécurité web, configuration par environnement.
  - Application mobile : plus tard, hors de ce plan.
- [x] **10. Enrichir l'ERP** (dans cet ordre)
  - [x] **10a. Marge et coût du stock** : coût moyen pondéré de chaque produit (achats, fabrication), coût des ventes, marge par commande, valeur du stock, marge du mois. Concepts : valorisation de stock, arrondis, données dérivées.
  - [x] **10b. Avoirs et relances** : annuler une facture par un avoir, liste des clients à relancer, lettre de relance en PDF. Concepts : documents comptables, états.
  - [x] **10c. Journal d'audit** : qui a fait quoi et quand, visible par l'admin. Concepts : événements, traçabilité.
  - [x] **10d. Listes pro** : pagination, tri et filtres côté serveur, export CSV. Concepts : Pageable, requêtes dynamiques.
- [x] **11. Se rapprocher d'Odoo, version Maroc** (idées d'Odoo, pas son code ; dans cet ordre)
  - [x] **11a. ICE et mentions légales** : ICE (15 chiffres), IF et RC sur les contacts ; identité légale de la société ; mentions obligatoires sur devis, factures, avoirs et lettres PDF. Concepts : validation métier, configuration, documents légaux.
  - [x] **11b. TVA marocaine** : taux 20/14/10/7/0 % seulement ; état de TVA par période (TVA facturée − TVA récupérable). Concepts : règles fiscales, agrégation par période.
  - [x] **11c. Comptabilité CGNC** : plan comptable marocain (classes 1 à 7), journaux, écriture automatique (débit = crédit) pour chaque facture, paiement, avoir et achat ; grand livre et balance. Concepts : partie double, invariants.
  - [x] **11d. Chèques et LCN** : effets à échéance suivis de bout en bout (en portefeuille, remis, encaissé, impayé). Concepts : cycle de vie, échéancier.
  - [x] **11e. Bons de livraison** : livrer une commande en un ou plusieurs BL, facturer ce qui est livré. Concepts : livraisons partielles, documents liés.
  - Plus tard : facture électronique XML (DGI), dès que les règles officielles sont publiées.
- [x] **12. Achats complets** (dans cet ordre)
  - [x] **12a. Factures fournisseurs** : saisir la facture reçue du fournisseur pour un achat réceptionné (son numéro, sa date, son échéance), suivre ce qui reste à payer. Concepts : document externe, échéance (délais de paiement, loi 69-21).
  - [x] **12b. Paiements fournisseurs** : payer une facture fournisseur (en une ou plusieurs fois), écriture 4411 → banque ou caisse, échéancier « à payer », TVA récupérable au paiement (et non plus à la réception). Concepts : dette, trésorerie, exigibilité côté achats.
  - [x] **12c. Changer mon mot de passe** : page « Mon compte », ancien mot de passe obligatoire, mêmes règles qu'à la création. Concepts : ré-authentification, empreinte (hash) du mot de passe.
- [ ] **13. Stock à la livraison** : le stock sort au bon de livraison (comme Odoo), plus à la commande ; marge et valorisation suivent. Concepts : réservation vs sortie physique, migration d'un comportement.
- [ ] **14. Montant en toutes lettres** : « Arrêtée la présente facture à la somme de … dirhams et … centimes » sur la facture. Concepts : algorithme, récursivité, tests de cas limites.
- [ ] **15. Mise en ligne** : suivre `docs/MISE-EN-LIGNE.md` (serveur, HTTPS, sauvegardes). L'hébergeur et ses comptes sont choisis et créés par Othmane. Concepts : production, exploitation.
