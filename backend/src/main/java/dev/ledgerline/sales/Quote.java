package dev.ledgerline.sales;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

import dev.ledgerline.BusinessRuleException;
import dev.ledgerline.partner.Partner;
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
public class Quote {

	// La machine à états : chaque état ne peut aller QUE vers le suivant.
	public enum Status {
		BROUILLON, ENVOYE, ACCEPTE, COMMANDE;

		Status next() {
			return this == COMMANDE ? null : values()[ordinal() + 1];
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

	@OneToMany(mappedBy = "quote", cascade = CascadeType.ALL, orphanRemoval = true)
	@OrderBy("position")
	private List<QuoteLine> lines = new ArrayList<>();

	protected Quote() {
	}

	public Quote(Partner partner) {
		this.partner = partner;
	}

	// Seul un brouillon se modifie : une fois envoyé, le client a reçu ce devis, on n'y touche plus.
	public void startEditing(Partner newPartner) {
		if (status != Status.BROUILLON) {
			throw new BusinessRuleException("Seul un devis en brouillon peut être modifié (celui-ci est %s).".formatted(status));
		}
		this.partner = newPartner;
		lines.clear();
	}

	public void addLine(QuoteLine line) {
		line.attachTo(this, lines.size() + 1);
		lines.add(line);
	}

	// Le seul moyen de changer d'état : refuse tout saut (BROUILLON → COMMANDE) et tout retour en arrière.
	public void moveTo(Status target) {
		if (target != status.next()) {
			throw new BusinessRuleException("Impossible de passer le devis de %s à %s.".formatted(status, target));
		}
		status = target;
	}

	public String number() {
		return "DEV-%05d".formatted(id);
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

	public List<QuoteLine> getLines() {
		return lines;
	}

}
