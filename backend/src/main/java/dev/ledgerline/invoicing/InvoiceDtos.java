package dev.ledgerline.invoicing;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;

import dev.ledgerline.AmountInWords;
import dev.ledgerline.sales.Totals;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Size;

// Montants en texte ("1359.00") pour l'écran, comme pour les ventes.
public final class InvoiceDtos {

	private InvoiceDtos() {
	}

	public record PaymentRequest(
			@NotNull(message = "Le montant est obligatoire.")
			@DecimalMin(value = "0", inclusive = false, message = "Le montant doit être positif.")
			@Digits(integer = 10, fraction = 2, message = "Montant : 2 décimales au plus.")
			BigDecimal amount,
			@PastOrPresent(message = "La date de paiement ne peut pas être dans le futur.") LocalDate paidOn,
			@NotNull(message = "Le mode de paiement est obligatoire.") Payment.Method method,
			@Size(max = 100, message = "La référence fait au plus 100 caractères.") String reference,
			LocalDate dueOn) {
	}

	public record InvoiceSummary(Long id, String number, Long orderId, String orderNumber, String partnerName,
			LocalDate issuedOn, LocalDate dueOn, String totalInclVat, String paid, String remaining,
			Invoice.Status status, boolean overdue) {

		static InvoiceSummary from(Invoice i, LocalDate today) {
			return new InvoiceSummary(i.getId(), i.number(), i.getSalesOrder().getId(), i.getSalesOrder().number(),
					i.getPartnerName(), i.getIssuedOn(), i.getDueOn(), i.getTotalInclVat().toPlainString(),
					i.paid().toPlainString(), i.remaining().toPlainString(), i.status(), i.isOverdue(today));
		}
	}

	public record LineResponse(int position, String reference, String name, String unit, String quantity,
			String unitPrice, String vatRate, String totalExclVat) {

		static LineResponse from(InvoiceLine l) {
			return new LineResponse(l.getPosition(), l.getReference(), l.getName(), l.getUnit(),
					l.getQuantity().stripTrailingZeros().toPlainString(), l.getUnitPrice().toPlainString(),
					l.getVatRate().toPlainString(), Totals.lineExclVat(l.getQuantity(), l.getUnitPrice()).toPlainString());
		}
	}

	public record VatResponse(String rate, String base, String vat) {
	}

	// effectStatus, dueOn et settledOn sont null pour un paiement direct (virement, espèces, carte).
	public record PaymentResponse(Long id, String amount, LocalDate paidOn, Payment.Method method, String reference,
			Payment.EffectStatus effectStatus, LocalDate dueOn, LocalDate settledOn) {

		static PaymentResponse from(Payment p) {
			return new PaymentResponse(p.getId(), p.getAmount().toPlainString(), p.getPaidOn(), p.getMethod(),
					p.getReference(), p.getEffectStatus(), p.getDueOn(), p.getSettledOn());
		}
	}

	public record CancelRequest(
			@NotBlank(message = "Le motif de l'avoir est obligatoire.")
			@Size(max = 200, message = "Le motif fait au plus 200 caractères.") String reason) {
	}

	public record CreditNoteResponse(String number, LocalDate issuedOn, String reason, String totalInclVat) {

		static CreditNoteResponse from(CreditNote c) {
			return c == null ? null
					: new CreditNoteResponse(c.number(), c.getIssuedOn(), c.getReason(), c.getTotalInclVat().toPlainString());
		}
	}

	public record ReminderResponse(int level, String title, LocalDate sentOn) {

		static ReminderResponse from(Reminder r) {
			return new ReminderResponse(r.getLevel().ordinal() + 1, r.getLevel().title(), r.getSentOn());
		}
	}

	// Une facture en retard, avec où on en est dans les relances : ce qu'affiche la page « À relancer ».
	public record OverdueInvoice(Long invoiceId, String number, String partnerName, LocalDate dueOn, long daysLate,
			String remaining, ReminderResponse lastReminder, String nextReminder) {

		static OverdueInvoice from(Invoice i, LocalDate today) {
			Reminder last = i.lastReminder();
			int next = last == null ? 1 : last.getLevel().ordinal() + 2;
			return new OverdueInvoice(i.getId(), i.number(), i.getPartnerName(), i.getDueOn(),
					ChronoUnit.DAYS.between(i.getDueOn(), today), i.remaining().toPlainString(),
					last == null ? null : ReminderResponse.from(last),
					next <= Reminder.Level.values().length ? Reminder.Level.values()[next - 1].title() : null);
		}
	}

	// deliveryRefs : numéros des BL facturés (null pour une facture de toute la commande).
	// totalInWords : « Mille quarante et un dirhams et vingt centimes » (le TTC en toutes lettres).
	public record InvoiceResponse(InvoiceSummary summary, String partnerIce, String deliveryRefs, String totalInWords, List<LineResponse> lines,
			List<VatResponse> vatByRate,
			String totalExclVat, String totalVat, List<PaymentResponse> payments, CreditNoteResponse creditNote,
			List<ReminderResponse> reminders) {

		static InvoiceResponse from(Invoice i, LocalDate today) {
			List<VatResponse> vat = Totals.vatByRate(i.getLines()).entrySet().stream()
				.map((Map.Entry<BigDecimal, Totals.VatLine> e) -> new VatResponse(e.getKey().toPlainString(),
						e.getValue().base().toPlainString(), e.getValue().vat().toPlainString()))
				.toList();
			return new InvoiceResponse(InvoiceSummary.from(i, today), i.getPartnerIce(), i.getDeliveryRefs(),
					AmountInWords.sentence(i.getTotalInclVat()), i.getLines().stream().map(LineResponse::from).toList(),
					vat, i.getTotalExclVat().toPlainString(), i.getTotalVat().toPlainString(),
					i.getPayments().stream().map(PaymentResponse::from).toList(), CreditNoteResponse.from(i.getCreditNote()),
					i.getReminders().stream().map(ReminderResponse::from).toList());
		}
	}

}
