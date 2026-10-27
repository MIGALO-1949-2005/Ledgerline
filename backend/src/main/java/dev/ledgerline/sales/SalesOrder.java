package dev.ledgerline.sales;

import java.time.OffsetDateTime;

import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToOne;

// La commande reprend les lignes du devis accepté : elles ne peuvent plus changer.
@Entity
public class SalesOrder {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@OneToOne(fetch = FetchType.LAZY, optional = false)
	private Quote quote;

	private OffsetDateTime createdAt = OffsetDateTime.now();

	// true : le stock sort à chaque bon de livraison (toutes les commandes depuis l'étape 13).
	// false : commande d'avant, dont le stock est déjà sorti à la commande.
	private boolean stockAtDelivery = true;

	protected SalesOrder() {
	}

	public SalesOrder(Quote quote) {
		this.quote = quote;
	}

	public String number() {
		return "CMD-%05d".formatted(id);
	}

	public Long getId() {
		return id;
	}

	public Quote getQuote() {
		return quote;
	}

	public OffsetDateTime getCreatedAt() {
		return createdAt;
	}

	public boolean isStockAtDelivery() {
		return stockAtDelivery;
	}

}
