package dev.ledgerline.dashboard;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import dev.ledgerline.stock.StockDtos.StockLevel;
import dev.ledgerline.stock.StockService;

// Les statistiques sont calculées par PostgreSQL (SUM, COUNT, GROUP BY) : la base lit des milliers de lignes
// et ne renvoie que quelques chiffres. Ici on écrit le SQL nous-mêmes avec JdbcTemplate.
@Service
@Transactional(readOnly = true)
public class DashboardService {

	static final int MONTHS = 12;

	static final int TOP = 5;

	// Un mois du graphique : CA HT, facturé TTC, encaissé, reste à encaisser en fin de mois, marge brute.
	// Sert aux graphiques et aux pastilles d'évolution du tableau de bord.
	public record MonthRevenue(String month, String exclVat, String inclVat, String collected, String outstanding,
			String margin) {
	}

	public record TopProduct(String reference, String name, String quantity, String exclVat) {
	}

	// grossMargin : marge brute des commandes du mois dont on connaît le coût (marginOrders = combien).
	// stockValue : ce que vaut tout le stock disponible, au coût moyen.
	public record Dashboard(String month, String revenueExclVat, String collected, String outstanding,
			int overdueInvoices, int orders, int quotesWaiting, int stockAlerts, List<MonthRevenue> revenueByMonth,
			List<TopProduct> topProducts, String grossMargin, int marginOrders, String stockValue) {
	}

	private final JdbcTemplate jdbc;

	private final StockService stock;

	private final Clock clock;

	public DashboardService(JdbcTemplate jdbc, StockService stock, Clock clock) {
		this.jdbc = jdbc;
		this.stock = stock;
		this.clock = clock;
	}

	// Un chèque ou une LCN impayé ne compte plus comme payé.
	private static final String COUNTS = "(effect_status is null or effect_status <> 'IMPAYE')";

	// Date de l'argent reçu : la date du paiement direct, ou celle de l'encaissement de l'effet (null sinon).
	private static final String ENCASHED_ON =
			"(case when effect_status is null then paid_on when effect_status = 'ENCAISSE' then settled_on end)";

	public Dashboard dashboard(YearMonth month) {
		LocalDate today = LocalDate.now(clock);
		Date start = Date.valueOf(month.atDay(1));
		Date end = Date.valueOf(month.plusMonths(1).atDay(1));

		List<MonthRevenue> byMonth = revenueByMonth(month);
		String revenue = byMonth.get(byMonth.size() - 1).exclVat();

		BigDecimal collected = collected(start, end);

		// Tout ce qui reste à encaisser, quel que soit le mois : facturé TTC - payé - annulé par des avoirs.
		BigDecimal outstanding = jdbc.queryForObject("""
				select (select coalesce(sum(total_incl_vat), 0) from invoice)
				     - (select coalesce(sum(amount), 0) from payment where %s)
				     - (select coalesce(sum(total_incl_vat), 0) from credit_note)""".formatted(COUNTS), BigDecimal.class);

		// En retard = échéance passée, pas tout payé, et pas annulée par un avoir.
		Integer overdue = jdbc.queryForObject("""
				select count(*) from invoice i
				where i.due_on < ?
				  and not exists (select 1 from credit_note c where c.invoice_id = i.id)
				  and i.total_incl_vat > (select coalesce(sum(amount), 0) from payment where invoice_id = i.id and %s)""".formatted(COUNTS),
				Integer.class, Date.valueOf(today));

		Integer orders = jdbc.queryForObject(
				"select count(*) from sales_order where created_at >= ? and created_at < ?", Integer.class, start, end);

		Integer waiting = jdbc.queryForObject("select count(*) from quote where status = 'ENVOYE'", Integer.class);

		List<StockLevel> levels = stock.levels();
		int alerts = (int) levels.stream().filter(l -> l.alert() != null).count();
		BigDecimal stockValue = levels.stream().map(l -> new BigDecimal(l.value())).reduce(BigDecimal.ZERO, BigDecimal::add);

		Object[] margin = margin(start, end);
		BigDecimal grossMargin = ((BigDecimal) margin[1]).subtract((BigDecimal) margin[2]);

		return new Dashboard(month.toString(), revenue, money(collected), money(outstanding), overdue, orders, waiting,
				alerts, byMonth, topProducts(start, end), money(grossMargin), (int) margin[0], money(stockValue));
	}

	// Les 12 derniers mois jusqu'au mois choisi, AVEC les mois sans facture (0.00) : sinon le graphique aurait des trous.
	// shortcut: 3 petites requêtes par mois (36 en tout), assez rapide pour un ERP de PME ; à regrouper en une
	// requête par mesure (GROUP BY mois) si le tableau de bord devient lent.
	private List<MonthRevenue> revenueByMonth(YearMonth last) {
		YearMonth first = last.minusMonths(MONTHS - 1);
		Map<String, BigDecimal[]> found = new HashMap<>();
		jdbc.query("""
				select to_char(issued_on, 'YYYY-MM') as month, sum(ht) as ht, sum(ttc) as ttc
				from (select issued_on, total_excl_vat as ht, total_incl_vat as ttc from invoice
				      union all
				      -- un avoir est un chiffre d'affaires NÉGATIF, compté le mois où il est émis
				      select issued_on, -total_excl_vat, -total_incl_vat from credit_note) documents
				where issued_on >= ? and issued_on < ?
				group by 1""",
				rs -> {
					found.put(rs.getString("month"), new BigDecimal[] { rs.getBigDecimal("ht"), rs.getBigDecimal("ttc") });
				}, Date.valueOf(first.atDay(1)), Date.valueOf(last.plusMonths(1).atDay(1)));
		List<MonthRevenue> months = new ArrayList<>();
		for (YearMonth m = first; !m.isAfter(last); m = m.plusMonths(1)) {
			BigDecimal[] sums = found.getOrDefault(m.toString(), new BigDecimal[] { BigDecimal.ZERO, BigDecimal.ZERO });
			Date start = Date.valueOf(m.atDay(1));
			Date end = Date.valueOf(m.plusMonths(1).atDay(1));
			Object[] margin = margin(start, end);
			months.add(new MonthRevenue(m.toString(), money(sums[0]), money(sums[1]), money(collected(start, end)),
					money(outstandingBefore(end)), money(((BigDecimal) margin[1]).subtract((BigDecimal) margin[2]))));
		}
		return months;
	}

	// Encaissé = l'argent vraiment reçu dans le mois : paiements directs à leur date, effets à leur encaissement.
	private BigDecimal collected(Date start, Date end) {
		return jdbc.queryForObject("select coalesce(sum(amount), 0) from payment where "
				+ ENCASHED_ON + " >= ? and " + ENCASHED_ON + " < ?", BigDecimal.class, start, end);
	}

	// Reste à encaisser à une date (exclue) : facturé TTC avant cette date - payé avant - avoirs émis avant.
	private BigDecimal outstandingBefore(Date end) {
		return jdbc.queryForObject("""
				select (select coalesce(sum(total_incl_vat), 0) from invoice where issued_on < ?)
				     - (select coalesce(sum(amount), 0) from payment where %s and paid_on < ?)
				     - (select coalesce(sum(total_incl_vat), 0) from credit_note where issued_on < ?)""".formatted(COUNTS),
				BigDecimal.class, end, end, end);
	}

	// Marge du mois : ventes HT - coût des sorties, seulement pour les commandes dont TOUTES les sorties ont un
	// coût (les commandes d'avant le calcul des coûts sont laissées de côté plutôt que comptées à coût zéro).
	private Object[] margin(Date start, Date end) {
		return jdbc.queryForObject("""
				with month_orders as (
				    select id, quote_id from sales_order where created_at >= ? and created_at < ?),
				costs as (
				    select sales_order_id as id, count(*) as outs, count(unit_cost) as costed,
				           sum(round(quantity * unit_cost, 2)) as cost
				    from stock_move where sales_order_id in (select id from month_orders)
				    group by sales_order_id),
				sales as (
				    select o.id, sum(round(l.quantity * l.unit_price, 2)) as ht
				    from month_orders o join quote_line l on l.quote_id = o.quote_id
				    group by o.id)
				select count(*), coalesce(sum(s.ht), 0), coalesce(sum(c.cost), 0)
				from sales s join costs c on c.id = s.id
				where c.outs = c.costed""",
				(rs, n) -> new Object[] { rs.getInt(1), rs.getBigDecimal(2), rs.getBigDecimal(3) }, start, end);
	}

	// round(..., 2) de PostgreSQL arrondit comme HALF_UP en Java : mêmes montants HT que sur les factures.
	private List<TopProduct> topProducts(Date start, Date end) {
		return jdbc.query("""
				select l.reference, l.name, sum(l.quantity) as qty, sum(round(l.quantity * l.unit_price, 2)) as ht
				from invoice_line l join invoice i on i.id = l.invoice_id
				where i.issued_on >= ? and i.issued_on < ?
				  and not exists (select 1 from credit_note c where c.invoice_id = i.id)
				group by l.reference, l.name
				order by ht desc, l.reference
				limit ?""",
				(rs, n) -> new TopProduct(rs.getString("reference"), rs.getString("name"),
						rs.getBigDecimal("qty").stripTrailingZeros().toPlainString(), money(rs.getBigDecimal("ht"))),
				start, end, TOP);
	}

	private static String money(BigDecimal amount) {
		return amount.setScale(2).toPlainString();
	}

}
