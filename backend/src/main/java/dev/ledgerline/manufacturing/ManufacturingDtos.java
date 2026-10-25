package dev.ledgerline.manufacturing;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;

public final class ManufacturingDtos {

	private ManufacturingDtos() {
	}

	public record BomLineRequest(
			@NotNull(message = "Le composant est obligatoire.") Long componentId,
			@NotNull(message = "La quantité est obligatoire.")
			@DecimalMin(value = "0", inclusive = false, message = "La quantité doit être positive.")
			@Digits(integer = 9, fraction = 3, message = "Quantité : 3 décimales au plus.")
			BigDecimal quantity) {
	}

	// Liste vide = « ce produit n'est plus fabriqué » (on retire sa nomenclature).
	public record BomRequest(@NotNull(message = "La liste des composants est obligatoire.") List<@Valid @NotNull BomLineRequest> lines) {
	}

	public record ComponentLine(Long componentId, String reference, String name, String unit, String quantity) {
	}

	public record BomResponse(Long productId, String reference, String name, List<ComponentLine> lines) {
	}

	public record OrderRequest(
			@NotNull(message = "Le produit est obligatoire.") Long productId,
			@NotNull(message = "La quantité est obligatoire.")
			@DecimalMin(value = "0", inclusive = false, message = "La quantité doit être positive.")
			@Digits(integer = 9, fraction = 3, message = "Quantité : 3 décimales au plus.")
			BigDecimal quantity) {
	}

	public record OrderResponse(Long id, String number, Long productId, String reference, String name, String unit,
			String quantity, ManufacturingOrder.Status status, OffsetDateTime createdAt, OffsetDateTime completedAt,
			List<ComponentLine> components) {

		static OrderResponse from(ManufacturingOrder o) {
			return new OrderResponse(o.getId(), o.number(), o.getProduct().getId(), o.getProduct().getReference(),
					o.getProduct().getName(), o.getProduct().getUnit().name(), qty(o.getQuantity()), o.getStatus(),
					o.getCreatedAt(), o.getCompletedAt(),
					o.getLines().stream()
						.map(l -> new ComponentLine(l.getComponent().getId(), l.getComponent().getReference(),
								l.getComponent().getName(), l.getComponent().getUnit().name(), qty(l.getQuantity())))
						.toList());
		}
	}

	static String qty(BigDecimal q) {
		return q.stripTrailingZeros().toPlainString();
	}

}
