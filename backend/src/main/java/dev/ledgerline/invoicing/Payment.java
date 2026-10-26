package dev.ledgerline.invoicing;

import java.math.BigDecimal;
import java.time.LocalDate;

import dev.ledgerline.BusinessRuleException;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.ManyToOne;

@Entity
public class Payment {

	// LCN = lettre de change normalisée : le client s'engage à payer à une date d'échéance.
	public enum Method { VIREMENT, CHEQUE, ESPECES, CARTE, LCN }

	// Cycle de vie d'un effet (chèque ou LCN) : il n'est de l'argent qu'une fois ENCAISSE.
	public enum EffectStatus { EN_PORTEFEUILLE, REMIS, ENCAISSE, IMPAYE }

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	private Invoice invoice;

	private BigDecimal amount;

	private LocalDate paidOn;

	@Enumerated(EnumType.STRING)
	private Method method;

	private String reference;

	// null pour un paiement direct (virement, espèces, carte) : il est encaissé tout de suite.
	@Enumerated(EnumType.STRING)
	private EffectStatus effectStatus;

	// Échéance de l'effet : pour une LCN, la date à laquelle la banque pourra l'encaisser.
	private LocalDate dueOn;

	// Date de l'encaissement ou de l'impayé.
	private LocalDate settledOn;

	protected Payment() {
	}

	Payment(Invoice invoice, BigDecimal amount, LocalDate paidOn, Method method, String reference, LocalDate dueOn) {
		this.invoice = invoice;
		this.amount = amount;
		this.paidOn = paidOn;
		this.method = method;
		this.reference = reference;
		if (method == Method.CHEQUE || method == Method.LCN) {
			if (method == Method.LCN && dueOn == null) {
				throw new BusinessRuleException("Une LCN a toujours une date d'échéance.");
			}
			LocalDate due = dueOn != null ? dueOn : paidOn; // un chèque est payable à vue
			if (due.isBefore(paidOn)) {
				throw new BusinessRuleException("L'échéance ne peut pas précéder la date de réception.");
			}
			this.effectStatus = EffectStatus.EN_PORTEFEUILLE;
			this.dueOn = due;
		}
	}

	public boolean isEffect() {
		return effectStatus != null;
	}

	// Un effet impayé ne compte plus : le client doit de nouveau la somme.
	public boolean counts() {
		return effectStatus != EffectStatus.IMPAYE;
	}

	// Le jour où l'argent est vraiment là (TVA au régime de l'encaissement) ; null s'il ne l'est pas encore.
	public LocalDate encashedOn() {
		if (effectStatus == null) {
			return paidOn;
		}
		return effectStatus == EffectStatus.ENCAISSE ? settledOn : null;
	}

	// Remise à la banque : l'effet quitte le tiroir.
	public void deposit() {
		require(EffectStatus.EN_PORTEFEUILLE, "remettre à la banque");
		effectStatus = EffectStatus.REMIS;
	}

	// La banque a crédité le compte. Une LCN ne s'encaisse pas avant son échéance.
	public void clear(LocalDate on) {
		require(EffectStatus.REMIS, "encaisser");
		if (on.isBefore(dueOn)) {
			throw new BusinessRuleException("Encaissement impossible avant l'échéance du %s.".formatted(dueOn));
		}
		effectStatus = EffectStatus.ENCAISSE;
		settledOn = on;
	}

	// La banque rejette l'effet (provision insuffisante…) : la facture redevient à encaisser.
	public void bounce(LocalDate on) {
		require(EffectStatus.REMIS, "déclarer impayé");
		effectStatus = EffectStatus.IMPAYE;
		settledOn = on;
	}

	private void require(EffectStatus expected, String action) {
		if (effectStatus != expected) {
			throw new BusinessRuleException("Impossible de %s : l'effet est %s, il doit être %s."
				.formatted(action, effectStatus == null ? "un paiement direct" : effectStatus, expected));
		}
	}

	public Long getId() {
		return id;
	}

	public BigDecimal getAmount() {
		return amount;
	}

	public LocalDate getPaidOn() {
		return paidOn;
	}

	public Method getMethod() {
		return method;
	}

	public EffectStatus getEffectStatus() {
		return effectStatus;
	}

	public LocalDate getDueOn() {
		return dueOn;
	}

	public LocalDate getSettledOn() {
		return settledOn;
	}

	public Invoice getInvoice() {
		return invoice;
	}

	public String getReference() {
		return reference;
	}

}
