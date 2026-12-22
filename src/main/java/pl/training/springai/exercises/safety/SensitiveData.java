package pl.training.springai.exercises.safety;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class SensitiveData {

    private static final Pattern ACCOUNT_NUMBER = Pattern.compile("(?<![\\w])(PL\\s?)?\\d{2}(\\s?\\d{4}){6}(?!\\d)", Pattern.CASE_INSENSITIVE);
    private static final Pattern EMAIL = Pattern.compile("[\\w.+-]+@([\\w-]+(\\.[\\w-]+)+)");
    private static final Pattern PESEL = Pattern.compile("(?<![\\d+])\\d{11}(?!\\d)");

    private SensitiveData() {
    }

    /**
     * Masks account numbers, PESEL numbers and e-mail addresses, except addresses in the allowed domain.
     */
    public static String mask(String text, String allowedEmailDomain) {
        if (text == null) {
            return null;
        }
        var result = ACCOUNT_NUMBER.matcher(text).replaceAll("[NUMER KONTA]");
        result = PESEL.matcher(result).replaceAll("[PESEL]");
        var emails = EMAIL.matcher(result);
        return emails.replaceAll(match -> isAllowed(match.group(1), allowedEmailDomain)
                ? Matcher.quoteReplacement(match.group())
                : "[EMAIL]");
    }

    private static boolean isAllowed(String domain, String allowedDomain) {
        if (allowedDomain == null || allowedDomain.isBlank()) {
            return false;
        }
        var normalized = domain.toLowerCase(Locale.ROOT);
        return normalized.equals(allowedDomain) || normalized.endsWith("." + allowedDomain);
    }

}
