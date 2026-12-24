package com.graphorm.jdbc.dialect;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Shared, strict SQL identifier quoting and function-expression validation utilities
 * preventing SQL injection bypasses across all {@link SqlDialect} implementations.
 */
final class SqlIdentifierHelper {

    private static final Set<String> FORBIDDEN_FUNCTION_NAMES = Set.of(
            "SELECT", "UNION", "INTERSECT", "EXCEPT",
            "INSERT", "UPDATE", "DELETE", "MERGE",
            "DROP", "ALTER", "CREATE", "TRUNCATE",
            "INTO", "CALL", "DO", "EXEC", "EXECUTE",
            "GRANT", "REVOKE", "VACUUM", "COPY", "ATTACH", "PRAGMA"
    );

    private SqlIdentifierHelper() {}

    static String quoteIdentifier(String identifier, char quoteChar, boolean allowTypeCast) {
        Objects.requireNonNull(identifier, "Identifier must not be null");
        if (identifier.isBlank()) {
            throw new IllegalArgumentException("Identifier must not be blank");
        }

        if ("*".equals(identifier)) {
            return "*";
        }

        if (identifier.contains(";") || identifier.contains("--") || identifier.contains("/*")
                || identifier.contains("*/") || identifier.contains("\0") || identifier.contains("\r")
                || identifier.contains("\n")) {
            throw new IllegalArgumentException("Identifier contains illegal syntax characters: " + identifier);
        }

        if (isValidSqlFunctionExpression(identifier, allowTypeCast)) {
            return identifier;
        }

        if (identifier.contains("(") || identifier.contains(")")) {
            throw new IllegalArgumentException("Identifier contains illegal syntax characters (parentheses): " + identifier);
        }

        // Preserve a single already-quoted identifier even if it contains dots (e.g. "\"a.b\"")
        if (isProperlyQuoted(identifier, quoteChar)) {
            return identifier;
        }

        if (identifier.contains(".")) {
            List<String> parts = splitQualifiedIdentifier(identifier, quoteChar);
            for (int i = 0; i < parts.size(); i++) {
                String part = parts.get(i);
                if (part.isEmpty()) {
                    throw new IllegalArgumentException("Identifier contains empty dot-separated segment: " + identifier);
                }
                if ("*".equals(part) && i < parts.size() - 1) {
                    throw new IllegalArgumentException("Wildcard '*' is only permitted as the final segment: " + identifier);
                }
            }
            return parts.stream()
                    .map(p -> quoteSingleIdentifier(p, quoteChar))
                    .collect(Collectors.joining("."));
        }

        return quoteSingleIdentifier(identifier, quoteChar);
    }

    static String quoteSingleIdentifier(String part, char quoteChar) {
        if ("*".equals(part)) {
            return "*";
        }
        if (isProperlyQuoted(part, quoteChar)) {
            return part;
        }
        String q = String.valueOf(quoteChar);
        return q + part.replace(q, q + q) + q;
    }

    static boolean isProperlyQuoted(String value, char quoteChar) {
        if (value == null || value.length() < 2) {
            return false;
        }
        if (value.charAt(0) != quoteChar || value.charAt(value.length() - 1) != quoteChar) {
            return false;
        }
        String inner = value.substring(1, value.length() - 1);
        for (int i = 0; i < inner.length(); i++) {
            if (inner.charAt(i) == quoteChar) {
                if (i + 1 < inner.length() && inner.charAt(i + 1) == quoteChar) {
                    i++;
                } else {
                    return false;
                }
            }
        }
        return true;
    }

    private static List<String> splitQualifiedIdentifier(String identifier, char quoteChar) {
        List<String> parts = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean inQuotes = false;

        for (int i = 0; i < identifier.length(); i++) {
            char c = identifier.charAt(i);
            if (c == quoteChar) {
                if (inQuotes && i + 1 < identifier.length() && identifier.charAt(i + 1) == quoteChar) {
                    current.append(c).append(c);
                    i++;
                } else {
                    inQuotes = !inQuotes;
                    current.append(c);
                }
            } else if (c == '.' && !inQuotes) {
                parts.add(current.toString());
                current.setLength(0);
            } else {
                current.append(c);
            }
        }
        if (inQuotes) {
            throw new IllegalArgumentException("Identifier contains unclosed quote: " + identifier);
        }
        parts.add(current.toString());
        return parts;
    }

    static boolean isValidSqlFunctionExpression(String expr, boolean allowTypeCast) {
        if (expr == null || expr.isEmpty()) {
            return false;
        }
        FunctionExprParser parser = new FunctionExprParser(expr, allowTypeCast);
        return parser.parseRoot();
    }

    private static final class FunctionExprParser {
        private final String src;
        private final boolean allowTypeCast;
        private int pos = 0;

        FunctionExprParser(String src, boolean allowTypeCast) {
            this.src = src;
            this.allowTypeCast = allowTypeCast;
        }

        boolean parseRoot() {
            if (!parseFunctionCall()) {
                return false;
            }
            return pos == src.length();
        }

        private boolean parseFunctionCall() {
            int start = pos;
            String funcName = readSimpleIdent();
            if (funcName == null || FORBIDDEN_FUNCTION_NAMES.contains(funcName.toUpperCase(Locale.ROOT))) {
                pos = start;
                return false;
            }
            skipSpaces();
            if (pos >= src.length() || src.charAt(pos) != '(') {
                pos = start;
                return false;
            }
            pos++; // consume '('
            skipSpaces();

            if (pos < src.length() && src.charAt(pos) == ')') {
                pos++; // empty argument list
            } else {
                // Optional DISTINCT keyword inside aggregate calls like COUNT(DISTINCT s.id)
                if (matchesKeyword("DISTINCT")) {
                    pos += "DISTINCT".length();
                    if (!hasSpace()) {
                        return false;
                    }
                    skipSpaces();
                }

                if (!parseArg()) {
                    return false;
                }
                skipSpaces();
                while (pos < src.length() && src.charAt(pos) == ',') {
                    pos++; // consume ','
                    skipSpaces();
                    if (!parseArg()) {
                        return false;
                    }
                    skipSpaces();
                }
                if (pos >= src.length() || src.charAt(pos) != ')') {
                    return false;
                }
                pos++; // consume ')'
            }

            if (allowTypeCast && pos + 1 < src.length() && src.charAt(pos) == ':' && src.charAt(pos + 1) == ':') {
                pos += 2;
                String castType = readSimpleIdent();
                if (castType == null) {
                    return false;
                }
            }
            return true;
        }

        private boolean parseArg() {
            if (pos >= src.length()) {
                return false;
            }
            char c = src.charAt(pos);
            if (c == '*') {
                pos++;
                return true;
            }
            if (c == '-' || (c >= '0' && c <= '9')) {
                if (!readNumber()) {
                    return false;
                }
                if (allowTypeCast && pos + 1 < src.length() && src.charAt(pos) == ':' && src.charAt(pos + 1) == ':') {
                    pos += 2;
                    return readSimpleIdent() != null;
                }
                return true;
            }
            int saved = pos;
            String ident = readSimpleIdent();
            if (ident == null) {
                return false;
            }
            int afterIdent = pos;
            skipSpaces();
            if (pos < src.length() && src.charAt(pos) == '(') {
                pos = saved;
                return parseFunctionCall();
            }
            pos = afterIdent;
            while (pos < src.length() && src.charAt(pos) == '.') {
                pos++; // consume '.'
                if (pos < src.length() && src.charAt(pos) == '*') {
                    pos++;
                    break;
                }
                if (readSimpleIdent() == null) {
                    return false;
                }
            }
            if (allowTypeCast && pos + 1 < src.length() && src.charAt(pos) == ':' && src.charAt(pos + 1) == ':') {
                pos += 2;
                return readSimpleIdent() != null;
            }
            return true;
        }

        private String readSimpleIdent() {
            if (pos >= src.length()) {
                return null;
            }
            char first = src.charAt(pos);
            if (!((first >= 'A' && first <= 'Z') || (first >= 'a' && first <= 'z') || first == '_')) {
                return null;
            }
            int start = pos;
            pos++;
            while (pos < src.length()) {
                char ch = src.charAt(pos);
                if ((ch >= 'A' && ch <= 'Z') || (ch >= 'a' && ch <= 'z') || (ch >= '0' && ch <= '9') || ch == '_') {
                    pos++;
                } else {
                    break;
                }
            }
            return src.substring(start, pos);
        }

        private boolean readNumber() {
            int start = pos;
            if (pos < src.length() && src.charAt(pos) == '-') {
                pos++;
            }
            int digitsStart = pos;
            while (pos < src.length() && src.charAt(pos) >= '0' && src.charAt(pos) <= '9') {
                pos++;
            }
            if (pos == digitsStart) {
                pos = start;
                return false;
            }
            if (pos < src.length() && src.charAt(pos) == '.') {
                pos++;
                int fracStart = pos;
                while (pos < src.length() && src.charAt(pos) >= '0' && src.charAt(pos) <= '9') {
                    pos++;
                }
                if (pos == fracStart) {
                    pos = start;
                    return false;
                }
            }
            return true;
        }

        private boolean matchesKeyword(String keyword) {
            int len = keyword.length();
            if (pos + len > src.length()) {
                return false;
            }
            return src.regionMatches(true, pos, keyword, 0, len);
        }

        private boolean hasSpace() {
            return pos < src.length() && (src.charAt(pos) == ' ' || src.charAt(pos) == '\t');
        }

        private void skipSpaces() {
            while (pos < src.length() && (src.charAt(pos) == ' ' || src.charAt(pos) == '\t')) {
                pos++;
            }
        }
    }
}
