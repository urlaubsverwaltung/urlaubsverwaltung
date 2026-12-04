package org.synyx.urlaubsverwaltung.companyclosure.web;

import org.synyx.urlaubsverwaltung.companyclosure.CompanyClosurePeriod;
import org.synyx.urlaubsverwaltung.companyclosure.CompanyClosureVersion;
import org.synyx.urlaubsverwaltung.period.DayLength;

import java.util.List;

/**
 * @param period            period valid today
 * @param currentDayLength  closed portion of the days valid today
 * @param versions          history of the closure, the latest version first
 */
public record CompanyClosureListDto(Long id, CompanyClosurePeriod period, String name, DayLength currentDayLength,
                                    List<CompanyClosureVersion> versions) {
}
