package org.synyx.urlaubsverwaltung.companyclosure.web;

import org.synyx.urlaubsverwaltung.companyclosure.application.CompanyClosureApplicationService.Shortfall;

import java.math.BigDecimal;

record CompanyClosureShortfallDto(String personName, int year, BigDecimal neededDays, BigDecimal remainingDays) {

    static CompanyClosureShortfallDto of(Shortfall shortfall) {
        return new CompanyClosureShortfallDto(shortfall.person().getNiceName(), shortfall.year(), shortfall.neededDays(), shortfall.remainingDays());
    }
}
