package dev.ledgerline.purchasing;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;

import dev.ledgerline.sales.Totals;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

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

	public record PurchaseResponse(Long id, String number, Long supplierId, String supplierName,
			PurchaseOrder.Status status, OffsetDateTime createdAt, OffsetDateTime receivedAt, List<LineResponse> lines,
			String totalExclVat, String totalVat, String totalInclVat) {

		static PurchaseResponse from(PurchaseOrder p) {
			Totals t = Totals.of(p.getLines());
			return new PurchaseResponse(p.getId(), p.number(), p.getPartner().getId(), p.getPartner().getName(),
					p.getStatus(), p.getCreatedAt(), p.getReceivedAt(), p.getLines().stream().map(LineResponse::from).toList(),
					t.exclVat().toPlainString(), t.vat().toPlainString(), t.inclVat().toPlainString());
		}
	}

}
