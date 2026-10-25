package dev.ledgerline.sales;

import java.math.BigDecimal;

// Tout ce qui a une quantité, un prix et une TVA (ligne de devis, ligne de facture) : Totals sait le calculer.
public interface PricedLine {

	BigDecimal getQuantity();

	BigDecimal getUnitPrice();

	BigDecimal getVatRate();

}
