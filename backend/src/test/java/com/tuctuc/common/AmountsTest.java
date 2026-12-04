package com.tuctuc.common;

import com.tuctuc.common.api.ApiException;
import com.tuctuc.common.money.Amounts;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class AmountsTest {
    @Test void parsesAndFormatsWithoutBinaryFloatingPointOrScientificNotation() {
        assertEquals("0.10", Amounts.format(Amounts.parsePositive("0.1")));
        assertEquals("0.30", Amounts.format(Amounts.parsePositive("0.1").add(Amounts.parsePositive("0.2"))));
        assertEquals("9999999999.99", Amounts.format(Amounts.parsePositive("9999999999.99")));
        assertEquals(new BigDecimal("0.00"), Amounts.parseNonNegative("0"));
    }

    @Test void rejectsRoundingNegativeOverflowAndNonDecimalInput() {
        for (String input : new String[]{"0.001", "-0.01", "10000000000.00", "1e2", "NaN", "1,25", " 1.00", "", "01.00"}) {
            assertThrows(ApiException.class, () -> Amounts.parseNonNegative(input), input);
        }
        assertThrows(ApiException.class, () -> Amounts.parsePositive("0.00"));
        assertThrows(ApiException.class, () -> Amounts.parseNonNegative(null));
    }
}
