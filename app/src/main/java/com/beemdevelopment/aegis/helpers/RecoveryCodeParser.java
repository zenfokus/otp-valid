package com.beemdevelopment.aegis.helpers;

import androidx.annotation.NonNull;

import com.beemdevelopment.aegis.vault.RecoveryCode;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * OTP Valid: splits pasted recovery codes into single codes. Services hand them out in many
 * shapes: one per line, separated by commas, numbered ("1. ", "1)") or in columns.
 */
public final class RecoveryCodeParser {
    // New lines, commas, semicolons, tabs and runs of two or more spaces separate codes. A
    // single space stays part of a code, because some services group digits ("1234 5678").
    private static final Pattern SEPARATOR = Pattern.compile("[\\r\\n,;\\t]+| {2,}");
    private static final Pattern NUMBERING = Pattern.compile("^(?:\\(?\\d{1,3}[.):]|[-*•·])\\s+");
    private static final Pattern WHITESPACE = Pattern.compile("\\s+");
    private static final Pattern CODE_LIKE = Pattern.compile("^[A-Za-z0-9]+(?:[ -][A-Za-z0-9]+){0,7}$");
    private static final Pattern DIGIT = Pattern.compile(".*\\d.*");

    private RecoveryCodeParser() {

    }

    /**
     * Splits the given text into single codes, without numbering, bullets, headings such as
     * "Backup codes:" or duplicates.
     */
    @NonNull
    public static List<String> parse(@NonNull String text) {
        Set<String> codes = new LinkedHashSet<>();
        for (String part : SEPARATOR.split(text)) {
            String code = WHITESPACE.matcher(part.trim()).replaceAll(" ");
            code = NUMBERING.matcher(code).replaceFirst("").trim();
            if (!code.isEmpty() && !code.endsWith(":")) {
                codes.add(code);
            }
        }
        return new ArrayList<>(codes);
    }

    /**
     * Turns the given codes into recovery codes. A code that was already in the old list keeps
     * whether and when it was used.
     */
    @NonNull
    public static List<RecoveryCode> merge(@NonNull List<RecoveryCode> oldCodes, @NonNull List<String> newCodes) {
        List<RecoveryCode> res = new ArrayList<>();
        for (String code : newCodes) {
            RecoveryCode match = null;
            for (RecoveryCode oldCode : oldCodes) {
                if (oldCode.getCode().equals(code)) {
                    match = oldCode;
                    break;
                }
            }
            res.add(match != null
                    ? new RecoveryCode(code, match.isUsed(), match.getUsedAt())
                    : new RecoveryCode(code));
        }
        return res;
    }

    /**
     * Joins the codes into the text the editor shows: one code per line.
     */
    @NonNull
    public static String format(@NonNull List<RecoveryCode> codes) {
        StringBuilder builder = new StringBuilder();
        for (RecoveryCode code : codes) {
            if (builder.length() > 0) {
                builder.append('\n');
            }
            builder.append(code.getCode());
        }
        return builder.toString();
    }

    /**
     * Reports whether the given note looks like a list of recovery codes: at least three
     * short tokens of letters and digits, each of which contains a digit.
     */
    public static boolean looksLikeCodes(@NonNull String note) {
        List<String> codes = parse(note);
        if (codes.size() < 3) {
            return false;
        }
        for (String code : codes) {
            if (code.length() < 4 || code.length() > 48
                    || !CODE_LIKE.matcher(code).matches()
                    || !DIGIT.matcher(code).matches()) {
                return false;
            }
        }
        return true;
    }
}
