package com.tuctuc.common.money;

import com.tuctuc.common.api.ApiException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import org.springframework.http.HttpStatus;

/** Exact GTQ amounts at the REST boundary; never round a client's input. */
public final class Amounts {
    public static final BigDecimal ZERO = new BigDecimal("0.00");
    public static final BigDecimal MAX = new BigDecimal("9999999999.99");

    private Amounts() { }

    public static BigDecimal parseNonNegative(String value) {
        if (value == null || !value.matches("(?:0|[1-9][0-9]{0,9})(?:\\.[0-9]{1,2})?")) {
            throw invalid();
        }
        var amount = new BigDecimal(value).setScale(2, RoundingMode.UNNECESSARY);
        if (amount.compareTo(MAX) > 0) throw invalid();
        return amount;
    }

    public static BigDecimal parsePositive(String value) {
        var amount = parseNonNegative(value);
        if (amount.signum() == 0) throw invalid();
        return amount;
    }

    public static String format(BigDecimal value) {
        return value.setScale(2, RoundingMode.UNNECESSARY).toPlainString();
    }

    private static ApiException invalid() {
        return new ApiException(HttpStatus.BAD_REQUEST, "INVALID_AMOUNT",
                "Ingresa un monto válido en GTQ con un máximo de dos decimales");
    }
}
