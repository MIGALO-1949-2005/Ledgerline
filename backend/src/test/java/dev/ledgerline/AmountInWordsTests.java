package dev.ledgerline;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.api.Test;

// Les pièges du français, un par ligne : c'est ici que se cachent les bugs.
class AmountInWordsTests {

	@ParameterizedTest(name = "{0} → {1}")
	@CsvSource(delimiter = '|', textBlock = """
			0       | zéro
			1       | un
			16      | seize
			17      | dix-sept
			21      | vingt et un
			22      | vingt-deux
			61      | soixante et un
			70      | soixante-dix
			71      | soixante et onze
			77      | soixante-dix-sept
			80      | quatre-vingts
			81      | quatre-vingt-un
			90      | quatre-vingt-dix
			91      | quatre-vingt-onze
			99      | quatre-vingt-dix-neuf
			100     | cent
			101     | cent un
			180     | cent quatre-vingts
			200     | deux cents
			280     | deux cent quatre-vingts
			612     | six cent douze
			1000    | mille
			1001    | mille un
			1041    | mille quarante et un
			2000    | deux mille
			3612    | trois mille six cent douze
			21000   | vingt et un mille
			80000   | quatre-vingt mille
			200000  | deux cent mille
			1000000 | un million
			2000000 | deux millions
			200000000 | deux cents millions
			80000000  | quatre-vingts millions
			1200300 | un million deux cent mille trois cents
			1000000000 | un milliard
			""")
	void numbersFollowFrenchRules(long n, String words) {
		assertThat(AmountInWords.number(n)).isEqualTo(words);
	}

	@ParameterizedTest(name = "{0} → {1}")
	@CsvSource(delimiter = '|', textBlock = """
			1041.20    | mille quarante et un dirhams et vingt centimes
			3612.00    | trois mille six cent douze dirhams
			1.00       | un dirham
			0.01       | zéro dirham et un centime
			2.5        | deux dirhams et cinquante centimes
			1000000.00 | un million de dirhams
			2000000    | deux millions de dirhams
			1000001    | un million un dirhams
			""")
	void amountsSayDirhamsAndCentimes(String amount, String words) {
		assertThat(AmountInWords.dirhams(new BigDecimal(amount))).isEqualTo(words);
	}

	@Test
	void centimesAreRoundedAndNegativeAmountsRefused() {
		assertThat(AmountInWords.dirhams(new BigDecimal("10.005"))).isEqualTo("dix dirhams et un centime");
		assertThatThrownBy(() -> AmountInWords.dirhams(new BigDecimal("-1"))).isInstanceOf(IllegalArgumentException.class);
	}

}
