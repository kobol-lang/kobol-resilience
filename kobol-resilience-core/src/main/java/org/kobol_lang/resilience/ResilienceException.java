package org.kobol_lang.resilience;

/** Typed resilience failure with a stable code and one remediation hint. */
public final class ResilienceException extends RuntimeException {
    private static final long serialVersionUID = 1L;

    private final String code;
    private final ResilienceErrorCategory category;
    private final String remediation;

    public ResilienceException(
        String code,
        ResilienceErrorCategory category,
        String message,
        String remediation,
        Throwable cause
    ) {
        super(Guards.text(message, "Message"), cause);
        this.code = Guards.text(code, "Code");
        this.category = Guards.nonNull(category, "Category");
        this.remediation = Guards.text(remediation, "Remediation");
    }

    public static ResilienceException of(
        String code,
        ResilienceErrorCategory category,
        String message,
        String remediation
    ) {
        return new ResilienceException(code, category, message, remediation, null);
    }

    public static ResilienceException of(
        String code,
        ResilienceErrorCategory category,
        String message,
        String remediation,
        Throwable cause
    ) {
        return new ResilienceException(code, category, message, remediation, cause);
    }

    public String getCode() {
        return code;
    }

    public ResilienceErrorCategory getCategory() {
        return category;
    }

    public String getRemediation() {
        return remediation;
    }
}
