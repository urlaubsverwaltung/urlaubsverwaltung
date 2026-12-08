package org.synyx.urlaubsverwaltung.companyclosure.web;

import org.synyx.urlaubsverwaltung.companyclosure.application.CompanyClosureApplicationService.Impact;

import java.math.BigDecimal;

record CompanyClosureImpactDto(String personName, int year, BigDecimal availableDays, BigDecimal neededDays,
                               BigDecimal daysLeftAfter, boolean projected) {

    static CompanyClosureImpactDto of(Impact impact) {
        return new CompanyClosureImpactDto(impact.person().getNiceName(), impact.year(), impact.availableDays(),
            impact.neededDays(), impact.daysLeftAfter(), impact.projected());
    }
}
