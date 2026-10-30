package dev.ledgerline.purchasing;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

import dev.ledgerline.sales.Totals;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Size;

public final class PurchaseDtos {

	private PurchaseDtos() {
	}

	public record LineRequest(
			@NotNull(message = "Le produit est obligatoire.") Long productId,
			@NotNull(message = "La quantité est obligatoire.")
			@DecimalMin(value = "0", inclusive = false, message = "La quantité doit être positive.")
			@Digits(integer = 9, fraction = 3, message = "Quantité : 3 décimales au plus.")
			BigDecimal quantity,
			@NotNull(message = "Le coût d'achat est obligatoire.")
			@DecimalMin(value = "0", message = "Le coût d'achat ne peut pas être négatif.")
			@Digits(integer = 10, fraction = 2, message = "Coût : 2 décimales au plus.")
			BigDecimal unitCost) {
	}

	public record PurchaseRequest(
			@NotNull(message = "Le fournisseur est obligatoire.") Long supplierId,
			@NotEmpty(message = "Ajoute au moins une ligne.") List<@Valid @NotNull LineRequest> lines) {
	}

	public record LineResponse(int position, Long productId, String reference, String name, String unit,
			String quantity, String unitCost, String vatRate, String totalExclVat) {

		static LineResponse from(PurchaseLine l) {
			return new LineResponse(l.getPosition(), l.getProduct().getId(), l.getProduct().getReference(),
					l.getProduct().getName(), l.getProduct().getUnit().name(),
					l.getQuantity().stripTrailingZeros().toPlainString(), l.getUnitPrice().toPlainString(),
					l.getVatRate().toPlainString(), Totals.lineExclVat(l.getQuantity(), l.getUnitPrice()).toPlainString());
		}
	}

	// supplierInvoice : la facture du fournisseur, si elle est saisie (seulement dans le détail d'un achat).
	public record PurchaseResponse(Long id, String number, Long supplierId, String supplierName,
			PurchaseOrder.Status status, OffsetDateTime createdAt, OffsetDateTime receivedAt, List<LineResponse> lines,
			String totalExclVat, String totalVat, String totalInclVat, SupplierInvoiceResponse supplierInvoice) {

		static PurchaseResponse from(PurchaseOrder p) {
			return from(p, null);
		}

		static PurchaseResponse from(PurchaseOrder p, SupplierInvoiceResponse supplierInvoice) {
			Totals t = Totals.of(p.getLines());
			return new PurchaseResponse(p.getId(), p.number(), p.getPartner().getId(), p.getPartner().getName(),
					p.getStatus(), p.getCreatedAt(), p.getReceivedAt(), p.getLines().stream().map(LineResponse::from).toList(),
					t.exclVat().toPlainString(), t.vat().toPlainString(), t.inclVat().toPlainString(), supplierInvoice);
		}
	}

	// dueOn facultatif : sans lui, l'échéance légale par défaut (60 jours après la facture).
	public record SupplierInvoiceRequest(
			@NotBlank(message = "Le numéro de facture du fournisseur est obligatoire.")
			@Size(max = 50, message = "Le numéro fait au plus 50 caractères.") String supplierRef,
			@NotNull(message = "La date de la facture est obligatoire.")
			@PastOrPresent(message = "La date de la facture ne peut pas être dans le futur.") LocalDate issuedOn,
			LocalDate dueOn) {
	}

	public record SupplierInvoiceResponse(Long id, String number, String supplierRef, Long supplierId, String supplierName,
			Long purchaseId, String purchaseNumber, LocalDate issuedOn, LocalDate dueOn, String totalExclVat, String totalVat,
			String totalInclVat, String paid, String remaining, SupplierInvoice.Status status, boolean overdue,
			List<SupplierPaymentResponse> payments, String credited, List<CreditNoteResponse> creditNotes,
			List<ReturnableLine> returnable) {

		static SupplierInvoiceResponse from(SupplierInvoice f, LocalDate today) {
			return new SupplierInvoiceResponse(f.getId(), f.number(), f.getSupplierRef(), f.getPartner().getId(),
					f.getPartner().getName(), f.getPurchaseOrder().getId(), f.getPurchaseOrder().number(), f.getIssuedOn(),
					f.getDueOn(), f.getTotalExclVat().toPlainString(), f.getTotalVat().toPlainString(),
					f.getTotalInclVat().toPlainString(), f.paid().toPlainString(), f.remaining().toPlainString(), f.status(),
					f.isOverdue(today), f.getPayments().stream().map(SupplierPaymentResponse::from).toList(),
					f.credited().toPlainString(), f.getCreditNotes().stream().map(CreditNoteResponse::from).toList(),
					f.getPurchaseOrder().getLines().stream().map(l -> new ReturnableLine(l.getPosition(),
							l.getProduct().getReference(), l.getProduct().getName(), l.getUnitPrice().toPlainString(),
							qty(l.getQuantity()), qty(f.returned(l)))).toList());
		}
	}

	// Une ligne de l'achat : reçue, et déjà retournée (pour proposer ce qui peut encore l'être).
	public record ReturnableLine(int position, String reference, String name, String unitCost, String received,
			String returned) {
	}

	public record CreditNoteResponse(Long id, String number, String supplierRef, LocalDate issuedOn, String reason,
			String totalExclVat, String totalVat, String totalInclVat) {

		static CreditNoteResponse from(SupplierCreditNote c) {
			return new CreditNoteResponse(c.getId(), c.number(), c.getSupplierRef(), c.getIssuedOn(), c.getReason(),
					c.getTotalExclVat().toPlainString(), c.getTotalVat().toPlainString(), c.getTotalInclVat().toPlainString());
		}
	}

	public record CreditLineRequest(
			@NotNull(message = "La ligne est obligatoire.") Integer position,
			@NotNull(message = "La quantité est obligatoire.")
			@DecimalMin(value = "0", inclusive = false, message = "La quantité retournée doit être positive.")
			@Digits(integer = 9, fraction = 3, message = "Quantité : 3 décimales au plus.")
			BigDecimal quantity) {
	}

	public record SupplierCreditRequest(
			@NotBlank(message = "Le n° de l'avoir du fournisseur est obligatoire.")
			@Size(max = 50, message = "Le n° fait au plus 50 caractères.") String supplierRef,
			@NotNull(message = "La date de l'avoir est obligatoire.") LocalDate issuedOn,
			@NotBlank(message = "Le motif est obligatoire.")
			@Size(max = 200, message = "Le motif fait au plus 200 caractères.") String reason,
			@NotEmpty(message = "Retourne au moins une ligne.") List<@Valid @NotNull CreditLineRequest> lines) {
	}

	private static String qty(BigDecimal q) {
		return q.signum() == 0 ? "0" : q.stripTrailingZeros().toPlainString();
	}

	public record SupplierPaymentResponse(Long id, String amount, LocalDate paidOn, SupplierPayment.Method method,
			String reference) {

		static SupplierPaymentResponse from(SupplierPayment p) {
			return new SupplierPaymentResponse(p.getId(), p.getAmount().toPlainString(), p.getPaidOn(), p.getMethod(),
					p.getReference());
		}
	}

	// paidOn facultatif : aujourd'hui par défaut.
	public record SupplierPaymentRequest(
			@NotNull(message = "Le montant est obligatoire.")
			@DecimalMin(value = "0", inclusive = false, message = "Le montant doit être positif.")
			@Digits(integer = 10, fraction = 2, message = "Montant : 2 décimales au plus.") BigDecimal amount,
			@PastOrPresent(message = "La date de paiement ne peut pas être dans le futur.") LocalDate paidOn,
			@NotNull(message = "Le mode de paiement est obligatoire.") SupplierPayment.Method method,
			@Size(max = 100, message = "La référence fait au plus 100 caractères.") String reference) {
	}

	// L'échéancier fournisseurs : les factures (la plus proche échéance d'abord) et ce qu'on doit encore,
	// calculé ici en BigDecimal (l'écran n'additionne jamais de montants).
	public record SupplierLedger(List<SupplierInvoiceResponse> invoices, String totalToPay, String overdueToPay) {
	}

}
