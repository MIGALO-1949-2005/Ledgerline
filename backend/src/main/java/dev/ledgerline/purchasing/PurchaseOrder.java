package dev.ledgerline.purchasing;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

import dev.ledgerline.BusinessRuleException;
import dev.ledgerline.partner.Partner;
import dev.ledgerline.product.Product;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;

@Entity
public class PurchaseOrder {

	// Même idée que le devis : chaque état ne mène qu'au suivant.
	public enum Status {
		BROUILLON, ENVOYEE, RECUE;

		Status next() {
			return this == RECUE ? null : values()[ordinal() + 1];
		}
	}

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	private Partner partner;

	@Enumerated(EnumType.STRING)
	private Status status = Status.BROUILLON;

	private OffsetDateTime createdAt = OffsetDateTime.now();

	private OffsetDateTime receivedAt;

	@OneToMany(mappedBy = "purchase", cascade = CascadeType.ALL, orphanRemoval = true)
	@OrderBy("position")
	private List<PurchaseLine> lines = new ArrayList<>();

	protected PurchaseOrder() {
	}

	public PurchaseOrder(Partner supplier) {
		if (supplier.getType() != Partner.Type.SUPPLIER) {
			throw new BusinessRuleException("Une commande d'achat se fait auprès d'un fournisseur, pas d'un client.");
		}
		this.partner = supplier;
	}

	public void addLine(Product product, BigDecimal quantity, BigDecimal unitCost) {
		lines.add(new PurchaseLine(this, lines.size() + 1, product, quantity, unitCost));
	}

	public void moveTo(Status target) {
		if (target != status.next()) {
			throw new BusinessRuleException("Impossible de passer l'achat de %s à %s.".formatted(status, target));
		}
		status = target;
		if (target == Status.RECUE) {
			receivedAt = OffsetDateTime.now();
		}
	}

	public String number() {
		return "ACH-%05d".formatted(id);
	}

	public Long getId() {
		return id;
	}

	public Partner getPartner() {
		return partner;
	}

	public Status getStatus() {
		return status;
	}

	public OffsetDateTime getCreatedAt() {
		return createdAt;
	}

	public OffsetDateTime getReceivedAt() {
		return receivedAt;
	}

	public List<PurchaseLine> getLines() {
		return lines;
	}

}
