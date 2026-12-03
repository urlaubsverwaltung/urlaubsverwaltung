package org.synyx.urlaubsverwaltung.companyclosure.web;

import jakarta.annotation.Nullable;
import org.synyx.urlaubsverwaltung.companyclosure.CompanyClosurePeriod;
import org.synyx.urlaubsverwaltung.companyclosure.CompanyClosureVersion;
import org.synyx.urlaubsverwaltung.period.DayLength;

import java.util.List;

/**
 * @param period            period valid today
 * @param currentDayLength  closed portion of the days valid today
 * @param currentVacationTypeName label of the absence type valid today, {@code null} without one
 * @param versions          history of the closure, the latest version first
 */
public record CompanyClosureListDto(Long id, CompanyClosurePeriod period, String name, DayLength currentDayLength,
                                    @Nullable String currentVacationTypeName,
                                    List<CompanyClosureVersion> versions) {
}
