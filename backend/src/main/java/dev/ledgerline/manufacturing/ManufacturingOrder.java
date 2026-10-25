package dev.ledgerline.manufacturing;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

import dev.ledgerline.BusinessRuleException;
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

@Entity
public class ManufacturingOrder {

	public enum Status { PLANIFIE, TERMINE }

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	private Product product;

	private BigDecimal quantity;

	@Enumerated(EnumType.STRING)
	private Status status = Status.PLANIFIE;

	private OffsetDateTime createdAt = OffsetDateTime.now();

	private OffsetDateTime completedAt;

	@OneToMany(mappedBy = "manufacturingOrder", cascade = CascadeType.ALL, orphanRemoval = true)
	private List<ManufacturingLine> lines = new ArrayList<>();

	protected ManufacturingOrder() {
	}

	// Calcule les besoins à partir de la nomenclature du moment, et les fige dans l'ordre.
	public ManufacturingOrder(Product product, BigDecimal quantity, List<BomLine> bom) {
		if (bom.isEmpty()) {
			throw new BusinessRuleException("%s n'a pas de nomenclature : on ne sait pas de quoi il est fait.".formatted(product.getReference()));
		}
		this.product = product;
		this.quantity = quantity;
		for (BomLine b : bom) {
			// Quantité par unité × nombre d'unités, arrondie au millième (la précision des quantités en base).
			BigDecimal needed = b.getQuantity().multiply(quantity).setScale(3, RoundingMode.HALF_UP);
			lines.add(new ManufacturingLine(this, b.getComponent(), needed));
		}
	}

	public void complete() {
		if (status != Status.PLANIFIE) {
			throw new BusinessRuleException("L'ordre %s est déjà terminé.".formatted(number()));
		}
		status = Status.TERMINE;
		completedAt = OffsetDateTime.now();
	}

	public String number() {
		return "FAB-%05d".formatted(id);
	}

	public Long getId() {
		return id;
	}

	public Product getProduct() {
		return product;
	}

	public BigDecimal getQuantity() {
		return quantity;
	}

	public Status getStatus() {
		return status;
	}

	public OffsetDateTime getCreatedAt() {
		return createdAt;
	}

	public OffsetDateTime getCompletedAt() {
		return completedAt;
	}

	public List<ManufacturingLine> getLines() {
		return lines;
	}

}
