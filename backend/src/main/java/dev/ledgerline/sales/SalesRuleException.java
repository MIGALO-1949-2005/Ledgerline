package dev.ledgerline.sales;

// Une règle métier des ventes est violée (ex. envoyer un devis déjà commandé). L'API répond 409.
public class SalesRuleException extends RuntimeException {

	public SalesRuleException(String message) {
		super(message);
	}

}
