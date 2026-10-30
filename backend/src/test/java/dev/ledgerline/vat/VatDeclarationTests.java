package dev.ledgerline.vat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.annotation.Transactional;

import com.jayway.jsonpath.JsonPath;

import dev.ledgerline.partner.Partner;
import dev.ledgerline.partner.PartnerRepository;
import dev.ledgerline.product.Product;
import dev.ledgerline.product.ProductRepository;
import dev.ledgerline.sales.SalesDtos.LineRequest;
import dev.ledgerline.sales.SalesDtos.QuoteRequest;
import dev.ledgerline.sales.SalesOrderRepository;
import dev.ledgerline.sales.SalesService;
import dev.ledgerline.stock.StockDtos.MoveRequest;
import dev.ledgerline.stock.StockMove;
import dev.ledgerline.stock.StockService;

// Vraie base locale ; @Transactional annule chaque test. La période déclarée finit hier ; une facture de 120 TTC
// (20 de TVA) y est encaissée. Les autres données sont lues avant (rapport, crédit 3456), puis comparées.
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class VatDeclarationTests {

	private static final RequestPostProcessor ADMIN = jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN"));

	private static final LocalDate YESTERDAY = LocalDate.now().minusDays(1);

	private static final LocalDate FROM = YESTERDAY.minusDays(10);

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private ProductRepository products;

	@Autowired
	private PartnerRepository partners;

	@Autowired
	private StockService stock;

	@Autowired
	private SalesService sales;

	@Autowired
	private SalesOrderRepository orders;

	@jakarta.persistence.PersistenceContext
	private jakarta.persistence.EntityManager entityManager;

	private long sourceId = -7_000_000;

	@BeforeEach
	void aPaidInvoiceYesterday() throws Exception {
		Product p = new Product();
		p.setReference("TVA-DECL-TEST");
		p.setName("Produit TVA test");
		p.setUnit(Product.Unit.PIECE);
		p.setUnitPrice(new BigDecimal("100.00"));
		p.setVatRate(new BigDecimal("20"));
		p = products.save(p);
		stock.move(new MoveRequest(p.getId(), StockMove.Type.IN, BigDecimal.TEN, "Stock de test"));
		Partner client = partners.save(new Partner(Partner.Type.CLIENT, "Client TVA Test", null, null, null));
		long quoteId = sales.createQuote(new QuoteRequest(client.getId(), List.of(new LineRequest(p.getId(), BigDecimal.ONE)))).id();
		sales.send(quoteId);
		sales.accept(quoteId);
		sales.convertToOrder(quoteId);
		Long orderId = orders.findAll().stream().filter(o -> o.getQuote().getId().equals(quoteId)).findFirst().orElseThrow().getId();
		long invoice = ((Number) JsonPath.read(mockMvc.perform(post("/api/orders/" + orderId + "/invoice").with(ADMIN))
			.andReturn().getResponse().getContentAsString(), "$.summary.id")).longValue();
		mockMvc.perform(post("/api/invoices/" + invoice + "/payments").with(ADMIN).contentType(MediaType.APPLICATION_JSON)
			.content("{\"amount\":\"120.00\",\"method\":\"VIREMENT\"}")).andExpect(status().isCreated());
		// Le paiement est daté d'hier en SQL ; Hibernate garde sinon l'ancienne date en mémoire (aujourd'hui).
		entityManager.flush();
		jdbc.update("UPDATE payment SET paid_on = ? WHERE invoice_id = ?", YESTERDAY, invoice);
		entityManager.clear();
	}

	private ResultActions declare(LocalDate from, LocalDate to) throws Exception {
		return mockMvc.perform(post("/api/vat/declarations").with(ADMIN).param("from", from.toString()).param("to", to.toString()));
	}

	private ResultActions pay(long id, LocalDate day) throws Exception {
		return mockMvc.perform(post("/api/vat/declarations/" + id + "/pay").with(ADMIN).param("date", day.toString()));
	}

	private BigDecimal balanceOf(String account) {
		return jdbc.queryForObject("SELECT coalesce(sum(debit - credit), 0) FROM journal_line WHERE account_code = ?",
				BigDecimal.class, account);
	}

	private static BigDecimal read(ResultActions r, String path) throws Exception {
		return new BigDecimal(JsonPath.read(r.andReturn().getResponse().getContentAsString(), path).toString());
	}

	@Test
	void aDeclarationBooksTheReportThenThePaymentClearsTheDebt() throws Exception {
		ResultActions report = mockMvc.perform(get("/api/vat").with(ADMIN).param("from", FROM.toString()).param("to", YESTERDAY.toString()));
		BigDecimal collected = read(report, "$.totalCollected");
		BigDecimal deductible = read(report, "$.totalDeductible");
		assertThat(collected).isGreaterThanOrEqualTo(new BigDecimal("20.00")); // au moins la TVA de la facture du test
		BigDecimal carried = balanceOf("3456");
		BigDecimal net = collected.subtract(deductible).subtract(carried);

		ResultActions declared = declare(FROM, YESTERDAY).andExpect(status().isCreated());
		long id = read(declared, "$.id").longValue();
		assertThat(read(declared, "$.collected")).isEqualByComparingTo(collected);
		assertThat(read(declared, "$.creditUsed")).isEqualByComparingTo(carried);
		assertThat(read(declared, "$.toPay")).isEqualByComparingTo(net.max(BigDecimal.ZERO));
		assertThat(read(declared, "$.newCredit")).isEqualByComparingTo(net.negate().max(BigDecimal.ZERO));

		// L'écriture : 4455 au débit de la TVA collectée ; 3455 au crédit de la récupérable ; le reste en 4456 (ou 3456).
		List<Map<String, Object>> lines = jdbc.queryForList("""
				SELECT l.account_code, l.debit, l.credit FROM journal_line l JOIN journal_entry e ON e.id = l.entry_id
				WHERE e.source_type = 'DECL_TVA' AND e.source_id = ?""", id);
		BigDecimal debit = BigDecimal.ZERO, credit = BigDecimal.ZERO;
		for (Map<String, Object> l : lines) {
			debit = debit.add((BigDecimal) l.get("debit"));
			credit = credit.add((BigDecimal) l.get("credit"));
		}
		assertThat(debit).isEqualByComparingTo(credit);
		assertThat(lines).anySatisfy(l -> {
			assertThat(l.get("account_code")).isEqualTo("4455");
			assertThat((BigDecimal) l.get("debit")).isEqualByComparingTo(collected);
		});

		if (net.signum() > 0) {
			BigDecimal dueBefore = balanceOf("4456");
			pay(id, YESTERDAY.minusDays(1)).andExpect(status().isConflict()); // avant la fin de la période
			pay(id, LocalDate.now()).andExpect(status().isOk()).andExpect(jsonPath("$.paidOn").value(LocalDate.now().toString()));
			assertThat(balanceOf("4456").subtract(dueBefore)).isEqualByComparingTo(net); // la dette est soldée
			pay(id, LocalDate.now()).andExpect(status().isConflict());
		}
	}

	@Test
	void periodsAreDeclaredOnceInOrderAndOnlyWhenFinished() throws Exception {
		declare(FROM, LocalDate.now()).andExpect(status().isConflict())
			.andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.startsWith("On déclare une période terminée")));
		declare(FROM, YESTERDAY).andExpect(status().isCreated());
		declare(FROM, YESTERDAY).andExpect(status().isConflict())
			.andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.startsWith("Déjà déclaré jusqu'au")));
		declare(FROM.minusDays(30), FROM.minusDays(1)).andExpect(status().isConflict());
		mockMvc.perform(get("/api/vat/declarations").with(jwt().authorities(new SimpleGrantedAuthority("ROLE_COMMERCIAL"))))
			.andExpect(status().isForbidden());
	}

	@Test
	void aCarriedCreditIsUsedAndACreditOnlyDeclarationHasNothingToPay() throws Exception {
		// Un crédit de TVA venu d'avant, plus grand que tout ce que la période peut devoir.
		BigDecimal big = new BigDecimal("1000000.00");
		long entry = jdbc.queryForObject("""
				INSERT INTO journal_entry (journal, entry_date, label, source_type, source_id)
				VALUES ('OD', ?, 'Crédit de TVA de test', 'PAIEMENT', ?) RETURNING id""", Long.class, FROM.minusDays(40), sourceId--);
		jdbc.update("INSERT INTO journal_line (entry_id, position, account_code, debit, credit) VALUES (?, 1, '3456', ?, 0)", entry, big);
		jdbc.update("INSERT INTO journal_line (entry_id, position, account_code, debit, credit) VALUES (?, 2, '5141', 0, ?)", entry, big);
		BigDecimal carried = balanceOf("3456");

		ResultActions declared = declare(FROM, YESTERDAY).andExpect(status().isCreated())
			.andExpect(jsonPath("$.toPay").value("0.00"));
		assertThat(read(declared, "$.creditUsed")).isEqualByComparingTo(carried);
		// Le nouveau crédit = l'ancien − ce que la période devait : il reste dans 3456 pour la suivante.
		assertThat(balanceOf("3456")).isEqualByComparingTo(read(declared, "$.newCredit"));
		pay(read(declared, "$.id").longValue(), LocalDate.now()).andExpect(status().isConflict())
			.andExpect(jsonPath("$.message").value("Rien à payer : cette déclaration se termine en crédit de TVA."));
	}

}
