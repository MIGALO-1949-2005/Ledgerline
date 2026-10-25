# Ledgerline : cahier des charges

## Objectif
Construire un petit ERP, module par module, pour apprendre comment fonctionne un ERP (comme Odoo, SAP) et la façon de travailler des entreprises : Java au serveur, TypeScript à l'écran.

## Hors objectif
- Pas d'usage réel en entreprise, pas de comptabilité légale, pas de données réelles.
- Pas de mise en ligne au début (tout tourne sur l'ordinateur).

## Architecture
```
[ Angular (écran) ] --HTTP/JSON--> [ Spring Boot (API, règles métier) ] --> [ PostgreSQL ]
```
- `backend/` : Spring Boot. Couches : controller (API) → service (règles) → repository (base) → entity (tables).
- `frontend/` : Angular. Une page par module, un service par API.

## Modèle de données (prévu, construit étape par étape)
- `User` (nom, email, rôle : ADMIN, COMMERCIAL, MAGASINIER)
- `Partner` (client ou fournisseur : nom, ville, téléphone, email)
- `Product` (référence, nom, unité : M2 ou PIECE, prix unitaire HT, TVA %)
- `Quote` (devis) → `SalesOrder` (commande) : lignes produit × quantité, état BROUILLON → ENVOYE → ACCEPTE → COMMANDE
- `StockMove` (entrée/sortie, produit, quantité, date) ; stock disponible = somme des mouvements
- `Invoice` (facture depuis la commande) + `Payment`

## Définition de « fini » pour la version 1
On crée un client et un produit, on fait un devis, il devient une commande, le stock baisse, une facture est créée et payée, et un tableau de bord montre le chiffre du mois.
