package dev.ledgerline.accounting;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import dev.ledgerline.Csv;
import dev.ledgerline.invoicing.InvoiceRepository;
import dev.ledgerline.purchasing.SupplierInvoiceRepository;

// Balance âgée : ce que chaque client (ou fournisseur) doit encore, rangé selon le retard par rapport à l'échéance.
// Plus l'argent est en retard, plus il risque de ne jamais arriver : c'est la colonne « plus de 90 j » qu'on surveille.
@Service
public class AgedBalanceService {

	public enum Side { CLIENTS, FOURNISSEURS }

	public static final List<String> BUCKETS = List.of("Non échu", "1 à 30 j", "31 à 60 j", "61 à 90 j", "Plus de 90 j");

	public record Row(String partner, int documents, List<String> buckets, String total) {
	}

	public record AgedBalance(Side side, LocalDate at, List<String> labels, List<Row> rows, List<String> totals, String total) {
	}

	// Un document pas encore soldé : à qui, pour quand, combien il reste.
	record Due(String partner, LocalDate dueOn, BigDecimal remaining) {
	}

	private static final BigDecimal ZERO = BigDecimal.ZERO.setScale(2);

	private final InvoiceRepository invoices;

	private final SupplierInvoiceRepository supplierInvoices;

	private final Clock clock;

	public AgedBalanceService(InvoiceRepository invoices, SupplierInvoiceRepository supplierInvoices, Clock clock) {
		this.invoices = invoices;
		this.supplierInvoices = supplierInvoices;
		this.clock = clock;
	}

	// Le reste dû vient des documents eux-mêmes (paiements, chèques impayés, avoirs), comme partout ailleurs.
	// shortcut: charge toutes les factures en mémoire ; à remplacer par une requête SQL au-delà de quelques milliers.
	@Transactional(readOnly = true)
	public AgedBalance of(Side side) {
		Stream<Due> dues = side == Side.CLIENTS
				? invoices.findAll().stream().map(i -> new Due(i.getPartnerName(), i.getDueOn(), i.remaining()))
				: supplierInvoices.allByDueDate().stream().map(f -> new Due(f.getPartner().getName(), f.getDueOn(), f.remaining()));
		return build(side, LocalDate.now(clock), dues.filter(d -> d.remaining().signum() > 0).toList());
	}

	// 0 = pas encore à l'échéance ; puis par tranches de 30 jours de retard.
	static int bucket(LocalDate dueOn, LocalDate today) {
		long late = ChronoUnit.DAYS.between(dueOn, today);
		return late <= 0 ? 0 : late <= 30 ? 1 : late <= 60 ? 2 : late <= 90 ? 3 : 4;
	}

	// Une ligne par tiers, le plus gros reste dû en premier.
	static AgedBalance build(Side side, LocalDate today, List<Due> dues) {
		Map<String, BigDecimal[]> byPartner = new HashMap<>();
		Map<String, Integer> counts = new HashMap<>();
		BigDecimal[] totals = zeros();
		for (Due d : dues) {
			int b = bucket(d.dueOn(), today);
			BigDecimal[] amounts = byPartner.computeIfAbsent(d.partner(), k -> zeros());
			amounts[b] = amounts[b].add(d.remaining());
			counts.merge(d.partner(), 1, Integer::sum);
			totals[b] = totals[b].add(d.remaining());
		}
		List<Row> rows = new ArrayList<>();
		byPartner.forEach((partner, amounts) -> rows.add(new Row(partner, counts.get(partner), text(amounts), sum(amounts).toPlainString())));
		rows.sort(Comparator.comparing((Row r) -> new BigDecimal(r.total())).reversed().thenComparing(Row::partner));
		return new AgedBalance(side, today, BUCKETS, rows, text(totals), sum(totals).toPlainString());
	}

	@Transactional(readOnly = true)
	public byte[] csv(Side side) {
		AgedBalance balance = of(side);
		List<String> header = new ArrayList<>(List.of(side == Side.CLIENTS ? "Client" : "Fournisseur", "Documents"));
		header.addAll(BUCKETS);
		header.add("Total");
		List<List<String>> lines = new ArrayList<>();
		for (Row r : balance.rows()) {
			lines.add(line(r.partner(), String.valueOf(r.documents()), r.buckets(), r.total()));
		}
		lines.add(line("Total au " + Csv.date(balance.at()), "", balance.totals(), balance.total()));
		return Csv.of(header, lines);
	}

	private static List<String> line(String first, String second, List<String> amounts, String total) {
		List<String> line = new ArrayList<>(List.of(first, second));
		amounts.stream().map(Csv::decimal).forEach(line::add);
		line.add(Csv.decimal(total));
		return line;
	}

	private static BigDecimal[] zeros() {
		BigDecimal[] amounts = new BigDecimal[BUCKETS.size()];
		Arrays.fill(amounts, ZERO);
		return amounts;
	}

	private static BigDecimal sum(BigDecimal[] amounts) {
		return Arrays.stream(amounts).reduce(ZERO, BigDecimal::add);
	}

	private static List<String> text(BigDecimal[] amounts) {
		return Arrays.stream(amounts).map(BigDecimal::toPlainString).toList();
	}

}
