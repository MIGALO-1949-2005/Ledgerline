package dev.ledgerline;

import java.math.BigDecimal;
import java.math.RoundingMode;

// Un montant en toutes lettres, comme sur une facture marocaine :
// 1041.20 → « mille quarante et un dirhams et vingt centimes ».
// Orthographe traditionnelle : traits d'union seulement entre dizaines et unités (« quatre-vingt-dix »).
public final class AmountInWords {

	private static final String[] UNITS = { "zéro", "un", "deux", "trois", "quatre", "cinq", "six", "sept", "huit", "neuf",
			"dix", "onze", "douze", "treize", "quatorze", "quinze", "seize" };

	// Index = chiffre des dizaines. 70 et 90 se construisent à partir de 60 et 80.
	private static final String[] TENS = { "", "dix", "vingt", "trente", "quarante", "cinquante", "soixante", "soixante",
			"quatre-vingt", "quatre-vingt" };

	private AmountInWords() {
	}

	// « mille quarante et un dirhams et vingt centimes » (centimes arrondis au plus proche).
	public static String dirhams(BigDecimal amount) {
		if (amount.signum() < 0) {
			throw new IllegalArgumentException("Montant négatif : " + amount);
		}
		BigDecimal rounded = amount.setScale(2, RoundingMode.HALF_UP);
		long whole = rounded.toBigInteger().longValueExact();
		int cents = rounded.remainder(BigDecimal.ONE).movePointRight(2).intValueExact();

		String result = currency(whole, "dirham", "dirhams");
		if (cents > 0) {
			result += " et " + currency(cents, "centime", "centimes");
		}
		return result;
	}

	// « un dirham », « deux dirhams », « un million de dirhams » (« de » après un million rond).
	private static String currency(long n, String one, String many) {
		String words = number(n);
		if (n <= 1) {
			return words + " " + one;
		}
		boolean roundMillions = n % 1_000_000 == 0;
		return words + (roundMillions ? " de " : " ") + many;
	}

	// « Mille quarante et un dirhams et vingt centimes » : la même chose, avec une majuscule, pour une phrase.
	public static String sentence(BigDecimal amount) {
		String words = dirhams(amount);
		return Character.toUpperCase(words.charAt(0)) + words.substring(1);
	}

	// Un nombre entier positif en lettres.
	public static String number(long n) {
		if (n < 0 || n >= 1_000_000_000_000L) {
			throw new IllegalArgumentException("Hors limites : " + n);
		}
		if (n == 0) {
			return "zéro";
		}
		StringBuilder words = new StringBuilder();
		long billions = n / 1_000_000_000;
		long millions = n / 1_000_000 % 1000;
		long thousands = n / 1000 % 1000;
		int rest = (int) (n % 1000);
		if (billions > 0) {
			append(words, belowThousand((int) billions, true) + (billions > 1 ? " milliards" : " milliard"));
		}
		if (millions > 0) {
			append(words, belowThousand((int) millions, true) + (millions > 1 ? " millions" : " million"));
		}
		if (thousands > 0) {
			// « mille » et non « un mille » ; « deux cent mille » : cent ne prend pas de s devant mille.
			append(words, thousands == 1 ? "mille" : belowThousand((int) thousands, false) + " mille");
		}
		if (rest > 0) {
			append(words, belowThousand(rest, true));
		}
		return words.toString();
	}

	// 1 à 999. pluralAtEnd : « deux cents » et « quatre-vingts » prennent un s s'ils finissent le nombre
	// (ou précèdent « millions », qui est un nom) ; devant « mille » (un adjectif), jamais.
	private static String belowThousand(int n, boolean pluralAtEnd) {
		int hundreds = n / 100;
		int rest = n % 100;
		StringBuilder words = new StringBuilder();
		if (hundreds > 0) {
			words.append(hundreds == 1 ? "cent" : UNITS[hundreds] + " cent");
			if (hundreds > 1 && rest == 0 && pluralAtEnd) {
				words.append('s');
			}
		}
		if (rest > 0) {
			append(words, belowHundred(rest, pluralAtEnd));
		}
		return words.toString();
	}

	// 1 à 99.
	private static String belowHundred(int n, boolean pluralAtEnd) {
		if (n <= 16) {
			return UNITS[n];
		}
		int tens = n / 10;
		int units = n % 10;
		if (tens == 7 || tens == 9) {
			// 70-79 et 90-99 : soixante + 10..19, quatre-vingt + 10..19 (« soixante et onze », « quatre-vingt-onze »).
			int teen = 10 + units;
			String sep = (tens == 7 && units == 1) ? " et " : "-";
			return TENS[tens] + sep + (teen <= 16 ? UNITS[teen] : "dix-" + UNITS[units]);
		}
		if (units == 0) {
			// « quatre-vingts » tout seul ou en fin de nombre ; « quatre-vingt mille ».
			return tens == 8 && pluralAtEnd ? "quatre-vingts" : TENS[tens];
		}
		if (units == 1 && tens != 8) {
			return TENS[tens] + " et un"; // vingt et un … soixante et un ; mais quatre-vingt-un
		}
		return TENS[tens] + "-" + UNITS[units];
	}

	private static void append(StringBuilder words, String part) {
		if (!words.isEmpty()) {
			words.append(' ');
		}
		words.append(part);
	}

}
