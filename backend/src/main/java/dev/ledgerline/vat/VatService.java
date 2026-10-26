package dev.ledgerline.vat;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.SortedMap;
import java.util.TreeMap;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import dev.ledgerline.invoicing.Invoice;
import dev.ledgerline.invoicing.InvoiceRepository;
import dev.ledgerline.invoicing.Payment;
import dev.ledgerline.purchasing.PurchaseOrder;
import dev.ledgerline.purchasing.PurchaseOrderRepository;
import dev.ledgerline.sales.Totals;
import dev.ledgerline.sales.Totals.VatLine;

// État de TVA d'une période : TVA collectée sur les ventes − TVA récupérable sur les achats.
// Régime de l'encaissement (le régime par défaut au Maroc, CGI art. 95) : la TVA d'une vente est due quand le
// client paie, pas quand la facture est émise. Une facture impayée ne compte donc pas encore.
@Service
public class VatService {

	public record VatRow(String rate, String base, String vat) {
	}

	// toPay > 0 : à verser à l'État ; credit > 0 : crédit de TVA, reporté sur la période suivante.
	public record VatReport(LocalDate from, LocalDate to, List<VatRow> collected, String totalCollected,
			List<VatRow> deductible, String totalDeductible, String toPay, String credit) {
	}

	private static final BigDecimal ZERO = BigDecimal.ZERO.setScale(2);

	private final InvoiceRepository invoices;

	private final PurchaseOrderRepository purchases;

	private final Clock clock;

	public VatService(InvoiceRepository invoices, PurchaseOrderRepository purchases, Clock clock) {
		this.invoices = invoices;
		this.purchases = purchases;
		this.clock = clock;
	}

	@Transactional(readOnly = true)
	public VatReport report(LocalDate from, LocalDate to) {
		SortedMap<BigDecimal, VatLine> collected = new TreeMap<>();
		for (Invoice invoice : invoices.withPaymentsBetween(from, to)) {
			collectedOn(invoice, from, to).forEach((rate, line) -> add(collected, rate, line));
		}

		// shortcut: TVA récupérable à la réception de l'achat ; la loi la lie au paiement du fournisseur,
		// que l'appli ne suit pas encore (il viendra avec la comptabilité, étape 11c).
		SortedMap<BigDecimal, VatLine> deductible = new TreeMap<>();
		OffsetDateTime start = from.atStartOfDay(clock.getZone()).toOffsetDateTime();
		OffsetDateTime end = to.plusDays(1).atStartOfDay(clock.getZone()).toOffsetDateTime();
		for (PurchaseOrder purchase : purchases.receivedBetween(start, end)) {
			Totals.vatByRate(purchase.getLines()).forEach((rate, line) -> add(deductible, rate, line));
		}

		BigDecimal totalCollected = sumVat(collected);
		BigDecimal totalDeductible = sumVat(deductible);
		BigDecimal balance = totalCollected.subtract(totalDeductible);
		return new VatReport(from, to, rows(collected), totalCollected.toPlainString(), rows(deductible),
				totalDeductible.toPlainString(), balance.max(ZERO).toPlainString(), balance.negate().max(ZERO).toPlainString());
	}

	// Chaque paiement « porte » la part de TVA de ce qu'il paie. Calcul cumulé pour ne perdre aucun centime :
	// après les paiements 1..k, TVA encaissée = arrondi(total payé × TVA du taux / TTC) ; la part du paiement k
	// est ce cumul moins celui d'avant. Une facture payée en entier donne ainsi exactement sa TVA.
	static SortedMap<BigDecimal, VatLine> collectedOn(Invoice invoice, LocalDate from, LocalDate to) {
		SortedMap<BigDecimal, VatLine> result = new TreeMap<>();
		BigDecimal ttc = invoice.getTotalInclVat();
		if (ttc.signum() == 0) {
			return result;
		}
		SortedMap<BigDecimal, VatLine> byRate = Totals.vatByRate(invoice.getLines());
		// Seul l'argent vraiment reçu compte, dans l'ordre où il est arrivé (un chèque compte à son encaissement).
		List<Payment> encashed = invoice.getPayments().stream()
			.filter(p -> p.encashedOn() != null)
			.sorted(Comparator.comparing(Payment::encashedOn).thenComparing(Payment::getId, Comparator.nullsLast(Comparator.naturalOrder())))
			.toList();
		BigDecimal paidBefore = ZERO;
		for (Payment p : encashed) {
			BigDecimal paidAfter = paidBefore.add(p.getAmount());
			if (!p.encashedOn().isBefore(from) && !p.encashedOn().isAfter(to)) {
				for (Map.Entry<BigDecimal, VatLine> e : byRate.entrySet()) {
					VatLine total = e.getValue();
					BigDecimal base = share(paidAfter, total.base(), ttc).subtract(share(paidBefore, total.base(), ttc));
					BigDecimal vat = share(paidAfter, total.vat(), ttc).subtract(share(paidBefore, total.vat(), ttc));
					add(result, e.getKey(), new VatLine(base, vat));
				}
			}
			paidBefore = paidAfter;
		}
		return result;
	}

	private static BigDecimal share(BigDecimal paid, BigDecimal part, BigDecimal ttc) {
		return paid.multiply(part).divide(ttc, 2, RoundingMode.HALF_UP);
	}

	private static void add(Map<BigDecimal, VatLine> byRate, BigDecimal rate, VatLine line) {
		byRate.merge(rate.stripTrailingZeros(), line,
				(a, b) -> new VatLine(a.base().add(b.base()), a.vat().add(b.vat())));
	}

	private static BigDecimal sumVat(Map<BigDecimal, VatLine> byRate) {
		return byRate.values().stream().map(VatLine::vat).reduce(ZERO, BigDecimal::add);
	}

	private static List<VatRow> rows(Map<BigDecimal, VatLine> byRate) {
		return byRate.entrySet().stream()
			.map(e -> new VatRow(e.getKey().toPlainString(), e.getValue().base().toPlainString(),
					e.getValue().vat().toPlainString()))
			.toList();
	}

}
