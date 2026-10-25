package dev.ledgerline;

// Une règle métier est violée (ex. envoyer un devis déjà commandé, sortir plus que le stock). L'API répond 409.
public class BusinessRuleException extends RuntimeException {

	public BusinessRuleException(String message) {
		super(message);
	}

}
