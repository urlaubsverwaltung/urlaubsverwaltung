package org.synyx.urlaubsverwaltung.companyclosure.web;

import org.synyx.urlaubsverwaltung.companyclosure.application.CompanyClosureApplicationService.Shortfall;

import java.io.Serializable;
import java.math.BigDecimal;

/**
 * Serializable, as the shortfalls are kept in the session for the redirect back to the form.
 */
record CompanyClosureShortfallDto(String personName, int year, BigDecimal neededDays, BigDecimal remainingDays) implements Serializable {

    static CompanyClosureShortfallDto of(Shortfall shortfall) {
        return new CompanyClosureShortfallDto(shortfall.person().getNiceName(), shortfall.year(), shortfall.neededDays(), shortfall.remainingDays());
    }
}
