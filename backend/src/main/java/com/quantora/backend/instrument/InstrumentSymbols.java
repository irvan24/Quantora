package com.quantora.backend.instrument;

import com.quantora.backend.instrument.exception.InvalidInstrumentSymbolException;

import java.util.Locale;
import java.util.regex.Pattern;

public final class InstrumentSymbols {

    private static final Pattern SYMBOL = Pattern.compile("^[A-Z0-9][A-Z0-9.\\-]{0,11}$");
    private static final Pattern PREFIX = Pattern.compile(
            "(?i)^(?:\\$|ticker:|(?:nasdaq|nyse|amex|otc|cboe|tsx|lse|xlon|xnas|xnys|bats):)");

    private InstrumentSymbols() {
    }

    public static String canonicalize(String raw) {
        if (raw == null) return null;
        String text = raw.trim();
        for (int i = 0; i < 4; i++) {
            var matcher = PREFIX.matcher(text);
            if (!matcher.find()) break;
            text = text.substring(matcher.end()).strip();
        }
        if (text.startsWith("$")) text = text.substring(1).strip();
        return text.toUpperCase(Locale.ROOT);
    }

    public static String normalize(String raw) {
        String symbol = canonicalize(raw);
        if (symbol == null || !SYMBOL.matcher(symbol).matches()) {
            throw new InvalidInstrumentSymbolException();
        }
        return symbol;
    }

    public static boolean isValid(String raw) {
        if (raw == null || raw.isBlank()) {
            return false;
        }
        String symbol = canonicalize(raw);
        return symbol != null && SYMBOL.matcher(symbol).matches();
    }
}
