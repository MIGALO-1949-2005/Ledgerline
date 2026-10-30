package dev.ledgerline.accounting;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.contains;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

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
import dev.ledgerline.purchasing.PurchaseDtos.PurchaseRequest;
import dev.ledgerline.purchasing.PurchaseService;
import dev.ledgerline.sales.SalesDtos.LineRequest;
import dev.ledgerline.sales.SalesDtos.QuoteRequest;
import dev.ledgerline.sales.SalesOrderRepository;
import dev.ledgerline.sales.SalesService;
import dev.ledgerline.stock.StockDtos.MoveRequest;
import dev.ledgerline.stock.StockMove;
import dev.ledgerline.stock.StockService;

// Utilise la vraie base locale ; @Transactional annule chaque test. On ne regarde que les écritures du client
// et du fournisseur de test (libellés « … Compta Test »), car la base contient aussi les données d'exemple.
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class AccountingControllerTests {

	private static final RequestPostProcessor ADMIN = jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN"));

	private static final String TODAY = LocalDate.now().toString();

	@Autowired
	private MockMvc mockMvc;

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

	@Autowired
	private PurchaseService purchasing;

	@Autowired
	private JdbcTemplate jdbc;

	private Product product;

	@BeforeEach
	void aProduct() {
		Product p = new Product();
		p.setReference("COMPTA-TEST");
		p.setName("Produit compta test");
		p.setUnit(Product.Unit.PIECE);
		p.setUnitPrice(new BigDecimal("100.00"));
		p.setVatRate(new BigDecimal("20"));
		product = products.save(p);
		stock.move(new MoveRequest(product.getId(), StockMove.Type.IN, BigDecimal.TEN, "Stock de test"));
	}

	// Facture de 100 HT + 20 TVA = 120 TTC pour « Client Compta Test ».
	private long invoice() throws Exception {
		Partner client = partners.save(new Partner(Partner.Type.CLIENT, "Client Compta Test", null, null, null));
		Long quoteId = sales.createQuote(new QuoteRequest(client.getId(), List.of(new LineRequest(product.getId(), BigDecimal.ONE)))).id();
		sales.send(quoteId);
		sales.accept(quoteId);
		sales.convertToOrder(quoteId);
		Long orderId = orders.findAll().stream().filter(o -> o.getQuote().getId().equals(quoteId)).findFirst().orElseThrow().getId();
		String body = mockMvc.perform(post("/api/orders/" + orderId + "/invoice").with(ADMIN))
			.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
		return ((Number) JsonPath.read(body, "$.summary.id")).longValue();
	}

	private void pay(long invoiceId, String amount, String method) throws Exception {
		mockMvc.perform(post("/api/invoices/" + invoiceId + "/payments").with(ADMIN).contentType(MediaType.APPLICATION_JSON)
			.content("{\"amount\":\"" + amount + "\",\"method\":\"" + method + "\"}"))
			.andExpect(status().isCreated());
	}

	private ResultActions journal() throws Exception {
		return mockMvc.perform(get("/api/accounting/journal").with(ADMIN).param("from", TODAY).param("to", TODAY));
	}

	// Les lignes (compte:débit:crédit) des écritures dont le libellé contient « text ».
	private List<String> linesOf(String text) throws Exception {
		String body = journal().andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
		return JsonPath.read(body, "$[?(@.label =~ /.*" + text + ".*/)].lines[*]['accountCode','debit','credit']");
	}

	@Test
	void anInvoiceIsBookedAsClientDebitAndSalesPlusVatCredit() throws Exception {
		invoice();
		journal()
			.andExpect(jsonPath("$[?(@.label =~ /Facture .*Client Compta Test/)].journal", contains("VT")))
			.andExpect(jsonPath("$[?(@.label =~ /Facture .*Client Compta Test/)].lines[*].accountCode",
					contains("3421", "7111", "4455")))
			.andExpect(jsonPath("$[?(@.label =~ /Facture .*Client Compta Test/)].lines[0].debit", contains("120.00")))
			.andExpect(jsonPath("$[?(@.label =~ /Facture .*Client Compta Test/)].lines[1].credit", contains("100.00")))
			.andExpect(jsonPath("$[?(@.label =~ /Facture .*Client Compta Test/)].lines[2].credit", contains("20.00")));
	}

	@Test
	void cashGoesToTheTillAndTransfersToTheBank() throws Exception {
		long id = invoice();
		pay(id, "20", "ESPECES");
		pay(id, "100", "VIREMENT");
		journal()
			.andExpect(jsonPath("$[?(@.label =~ /Règlement .*ESPECES.*/ && @.label =~ /.*Compta Test.*/)].journal", contains("CA")))
			.andExpect(jsonPath("$[?(@.label =~ /Règlement .*ESPECES.*/ && @.label =~ /.*Compta Test.*/)].lines[*].accountCode",
					contains("5161", "3421")))
			.andExpect(jsonPath("$[?(@.label =~ /Règlement .*VIREMENT.*/ && @.label =~ /.*Compta Test.*/)].lines[*].accountCode",
					contains("5141", "3421")));
	}

	@Test
	void aCreditNoteReversesTheInvoiceSoTheClientOwesNothing() throws Exception {
		long id = invoice();
		mockMvc.perform(post("/api/invoices/" + id + "/credit-note").with(ADMIN).contentType(MediaType.APPLICATION_JSON)
			.content("{\"reason\":\"Erreur\"}")).andExpect(status().isCreated());
		journal()
			.andExpect(jsonPath("$[?(@.label =~ /Avoir .*Client Compta Test/)].lines[*].accountCode", contains("7111", "4455", "3421")))
			.andExpect(jsonPath("$[?(@.label =~ /Avoir .*Client Compta Test/)].lines[2].credit", contains("120.00")));
	}

	@Test
	void aReceivedPurchaseIsAChargeDeductibleVatAndASupplierDebt() throws Exception {
		Partner supplier = partners.save(new Partner(Partner.Type.SUPPLIER, "Fournisseur Compta Test", null, null, null));
		Long id = purchasing.create(new PurchaseRequest(supplier.getId(), List.of(
				new dev.ledgerline.purchasing.PurchaseDtos.LineRequest(product.getId(), new BigDecimal("2"), new BigDecimal("50.00"))))).id();
		purchasing.send(id);
		purchasing.receive(id);
		journal()
			.andExpect(jsonPath("$[?(@.label =~ /Achat .*Fournisseur Compta Test/)].journal", contains("AC")))
			.andExpect(jsonPath("$[?(@.label =~ /Achat .*Fournisseur Compta Test/)].lines[*].accountCode", contains("6111", "3455", "4411")))
			.andExpect(jsonPath("$[?(@.label =~ /Achat .*Fournisseur Compta Test/)].lines[2].credit", contains("120.00")));
	}

	@Test
	void theTrialBalanceAlwaysBalances() throws Exception {
		long id = invoice();
		pay(id, "50", "CHEQUE");
		String body = mockMvc.perform(get("/api/accounting/trial-balance").with(ADMIN).param("from", TODAY).param("to", TODAY))
			.andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
		String debit = JsonPath.read(body, "$.totalDebit");
		assertThat(debit).isEqualTo(JsonPath.read(body, "$.totalCredit"));
		assertThat((String) JsonPath.read(body, "$.totalDebitBalance")).isEqualTo(JsonPath.read(body, "$.totalCreditBalance"));
		assertThat(new BigDecimal(debit)).isGreaterThanOrEqualTo(new BigDecimal("170.00")); // 120 facture + 50 règlement, au moins
	}

	// Sur toutes les écritures de la base (données d'exemple comprises) : le bilan tombe juste, et la vente
	// de ce test (100 HT) est bien dans les produits d'exploitation du CPC du jour.
	@Test
	void theBalanceSheetBalancesAndTheIncomeStatementShowsTheSale() throws Exception {
		long id = invoice();
		pay(id, "50", "CHEQUE");
		String sheet = mockMvc.perform(get("/api/accounting/balance-sheet").with(ADMIN).param("at", TODAY))
			.andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
		assertThat((String) JsonPath.read(sheet, "$.totalAssets")).isEqualTo(JsonPath.read(sheet, "$.totalLiabilities"));
		String cpc = mockMvc.perform(get("/api/accounting/income-statement").with(ADMIN).param("from", TODAY).param("to", TODAY))
			.andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
		assertThat(new BigDecimal((String) JsonPath.read(cpc, "$.sections[0].total"))).isGreaterThanOrEqualTo(new BigDecimal("100.00"));
	}

	@Test
	void theJournalAndTheTrialBalanceExportForExcel() throws Exception {
		long id = invoice();
		pay(id, "120", "VIREMENT");
		var journal = mockMvc.perform(get("/api/accounting/journal.csv").with(ADMIN).param("from", TODAY).param("to", TODAY))
			.andExpect(status().isOk()).andReturn().getResponse();
		assertThat(journal.getContentType()).startsWith("text/csv");
		assertThat(journal.getHeader("Content-Disposition")).contains("journal-" + TODAY + "-" + TODAY + ".csv");
		String text = journal.getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
		assertThat(text).startsWith("﻿Date;Journal;Pièce;Libellé;Compte;Intitulé;Débit;Crédit\r\n");
		// La facture de 120 TTC : client au débit, vente et TVA au crédit, montants à la française.
		assertThat(text).contains(";3421;Clients;120,00;0,00\r\n").contains(";7111;Ventes de marchandises;0,00;100,00\r\n");

		String balance = mockMvc.perform(get("/api/accounting/trial-balance.csv").with(ADMIN).param("from", TODAY).param("to", TODAY))
			.andExpect(status().isOk()).andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
		String[] lines = balance.split("\r\n");
		String[] totals = lines[lines.length - 1].split(";");
		assertThat(totals[1]).isEqualTo("Totaux");
		assertThat(totals[2]).isEqualTo(totals[3]); // total débit = total crédit
		assertThat(totals[4]).isEqualTo(totals[5]);

		mockMvc.perform(get("/api/accounting/journal.csv").with(jwt().authorities(new SimpleGrantedAuthority("ROLE_COMMERCIAL")))
			.param("from", TODAY).param("to", TODAY)).andExpect(status().isForbidden());
	}

	@Test
	void bothStatementsExistAsPdf() throws Exception {
		invoice();
		byte[] sheet = mockMvc.perform(get("/api/accounting/balance-sheet/pdf").with(ADMIN).param("at", TODAY))
			.andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
		String text = new org.openpdf.text.pdf.parser.PdfTextExtractor(new org.openpdf.text.pdf.PdfReader(sheet)).getTextFromPage(1);
		assertThat(text).contains("BILAN au").contains("TOTAL ACTIF").contains("TOTAL PASSIF");
		byte[] cpc = mockMvc.perform(get("/api/accounting/income-statement/pdf").with(ADMIN).param("from", TODAY).param("to", TODAY))
			.andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
		text = new org.openpdf.text.pdf.parser.PdfTextExtractor(new org.openpdf.text.pdf.PdfReader(cpc)).getTextFromPage(1);
		assertThat(text).contains("RÉSULTAT D'EXPLOITATION").contains("RÉSULTAT NET");
	}

	@Test
	void theLedgerShowsTheRunningBalanceOfAnAccount() throws Exception {
		long id = invoice();
		pay(id, "120", "VIREMENT");
		String body = mockMvc.perform(get("/api/accounting/ledger").with(ADMIN).param("account", "3421").param("from", TODAY).param("to", TODAY))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.accountName").value("Clients"))
			.andReturn().getResponse().getContentAsString();
		// Solde final = ouverture + débits − crédits.
		BigDecimal opening = new BigDecimal((String) JsonPath.read(body, "$.opening"));
		BigDecimal debit = new BigDecimal((String) JsonPath.read(body, "$.totalDebit"));
		BigDecimal credit = new BigDecimal((String) JsonPath.read(body, "$.totalCredit"));
		assertThat(new BigDecimal((String) JsonPath.read(body, "$.closing"))).isEqualByComparingTo(opening.add(debit).subtract(credit));
		mockMvc.perform(get("/api/accounting/ledger").with(ADMIN).param("account", "9999").param("from", TODAY).param("to", TODAY))
			.andExpect(status().isNotFound());
	}

	@Test
	void catchUpBooksOldDocumentsOnceOnly() throws Exception {
		long id = invoice();
		// Simule un document d'avant la comptabilité : on retire son écriture (les triggers le refusent, on les coupe le temps du test).
		// D'abord, faire passer tout de suite le contrôle « débit = crédit » qui attend le COMMIT.
		jdbc.execute("SET CONSTRAINTS ALL IMMEDIATE");
		jdbc.execute("ALTER TABLE journal_line DISABLE TRIGGER journal_line_no_change");
		jdbc.execute("ALTER TABLE journal_entry DISABLE TRIGGER journal_entry_no_change");
		jdbc.update("DELETE FROM journal_line WHERE entry_id IN (SELECT id FROM journal_entry WHERE source_type = 'FACTURE' AND source_id = ?)", id);
		jdbc.update("DELETE FROM journal_entry WHERE source_type = 'FACTURE' AND source_id = ?", id);
		jdbc.execute("ALTER TABLE journal_line ENABLE TRIGGER journal_line_no_change");
		jdbc.execute("ALTER TABLE journal_entry ENABLE TRIGGER journal_entry_no_change");
		// Retour au contrôle au COMMIT : vérifié ligne par ligne, une écriture serait déséquilibrée dès sa 1re ligne.
		jdbc.execute("SET CONSTRAINTS ALL DEFERRED");

		mockMvc.perform(post("/api/accounting/catch-up").with(ADMIN)).andExpect(status().isOk())
			.andExpect(jsonPath("$.documents").isNumber());
		assertThat(linesOf("Facture .*Client Compta Test")).hasSize(3);
		mockMvc.perform(post("/api/accounting/catch-up").with(ADMIN)).andExpect(jsonPath("$.documents").value(0));
	}

	@Test
	void aBookedEntryCannotBeChanged() throws Exception {
		invoice();
		assertThatThrownBy(() -> jdbc.update("UPDATE journal_line SET debit = debit + 1 WHERE account_code = '3421'"))
			.hasMessageContaining("ne se modifie pas");
	}

	@Test
	void theChartOfAccountsIsListedInOrder() throws Exception {
		mockMvc.perform(get("/api/accounting/accounts").with(ADMIN))
			.andExpect(jsonPath("$[0].code").value("1161"))
			.andExpect(jsonPath("$[0].name").value("Report à nouveau"))
			.andExpect(jsonPath("$.length()").value(30))
			.andExpect(jsonPath("$[29].code").value("7381"));
	}

	@Test
	void accountingIsForAdmins() throws Exception {
		mockMvc.perform(get("/api/accounting/trial-balance").with(jwt().authorities(new SimpleGrantedAuthority("ROLE_COMMERCIAL")))
			.param("from", TODAY).param("to", TODAY))
			.andExpect(status().isForbidden());
		mockMvc.perform(post("/api/accounting/catch-up").with(jwt().authorities(new SimpleGrantedAuthority("ROLE_MAGASINIER"))))
			.andExpect(status().isForbidden());
	}

}
