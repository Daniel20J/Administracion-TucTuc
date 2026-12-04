package com.tuctuc.cuotas.generacion;

import java.time.LocalDate;

final class QuotaGenerationFailure extends RuntimeException {
    private final LocalDate date;
    QuotaGenerationFailure(LocalDate date, RuntimeException cause) { super("Quota generation failed", cause); this.date = date; }
    LocalDate date() { return date; }
}
