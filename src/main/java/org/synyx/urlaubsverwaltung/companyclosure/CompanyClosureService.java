package org.synyx.urlaubsverwaltung.companyclosure;

import org.jspecify.annotations.Nullable;
import org.synyx.urlaubsverwaltung.period.DayLength;
import org.synyx.urlaubsverwaltung.person.Person;

import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public interface CompanyClosureService {

    /**
     * @param from start of the range, inclusive
     * @param to   end of the range, inclusive
     * @return one entry per date in the range with a closure that is not {@link DayLength#ZERO}, sorted by date
     * @throws IllegalArgumentException if the range is too long, see {@code DateLimits#requireCalculableDuration}
     */
    List<CompanyClosure> getCompanyClosures(LocalDate from, LocalDate to);

    /**
     * Adds a version to an existing company closure.
     *
     * @param id        identifies the closure
     * @param period    days of the closure
     * @param dayLength closed portion of each day, a half day only for a single day period
     * @param validFrom first date the new value applies to, not before the start of the current year
     * @param modifier  person who changes the closure
     * @throws IllegalArgumentException if there is no closure with the id, validFrom lies before the current year,
     *                                  the period starts or ends on 29.02., a half day is given for a period of
     *                                  several days or the closure would overlap another one
     */
    void changeCompanyClosure(Long id, CompanyClosurePeriod period, DayLength dayLength, LocalDate validFrom, Person modifier);

    /**
     * Changes versions of an existing company closure, all at once, so their dates may be moved past each other.
     * Versions starting in the current year or later can be changed, also the ones that have started already: this
     * changes closure days in the past.
     *
     * @param id                    identifies the closure
     * @param changesByOldValidFrom the changed versions by the date they started from so far
     * @param modifier              person who changes the versions
     * @throws IllegalArgumentException if there is no closure with the id, a version to change does not exist or
     *                                  starts before the current year, a changed version would start before the
     *                                  current year, two versions would start at the same date, or in the cases of
     *                                  {@link #changeCompanyClosure(Long, CompanyClosurePeriod, DayLength, LocalDate, Person)}
     */
    void changeCompanyClosureVersions(Long id, Map<LocalDate, CompanyClosureVersion> changesByOldValidFrom, Person modifier);

    /**
     * Changes versions, adds a version and renames an existing company closure in one transaction, so either all
     * changes are saved or none of them.
     *
     * @param id                    identifies the closure
     * @param changesByOldValidFrom the changed versions by the date they started from so far, empty to change none, see
     *                              {@link #changeCompanyClosureVersions(Long, Map, Person)}
     * @param newVersion            the version to add, {@code null} to add none, see
     *                              {@link #changeCompanyClosure(Long, CompanyClosurePeriod, DayLength, LocalDate, Person)}
     * @param names                 the new names, {@code null} to keep the names, see
     *                              {@link #renameCompanyClosure(Long, Map, Person)}
     * @param modifier              person who changes the closure
     * @throws IllegalArgumentException in the cases of the methods named above, checked for the result of all changes
     */
    void updateCompanyClosure(Long id, Map<LocalDate, CompanyClosureVersion> changesByOldValidFrom,
                              @Nullable CompanyClosureVersion newVersion, @Nullable Map<Locale, String> names,
                              Person modifier);

    /**
     * @return all company closures sorted by the start of the period valid today, from 01.01. to 31.12. The versions
     * of each closure are sorted by {@code validFrom} ascending: the initial version without {@code validFrom} first,
     * the latest version last. See {@link CompanyClosureEntry#versions()}.
     */
    List<CompanyClosureEntry> getCompanyClosureEntries();

    /**
     * Creates a new yearly recurring company closure.
     *
     * @param period    days of the closure, neither starting nor ending on 29.02. since it does not exist every year
     * @param names     name of the closure per language, at least one of them not blank. Blank names are not stored,
     *                  these languages show a generic name.
     * @param dayLength closed portion of each day, a half day only for a single day period
     * @param validFrom first date the closure applies to, not before the start of the current year
     * @param creator   person who creates the closure
     * @throws IllegalArgumentException if all names are blank or in the cases of
     *                                  {@link #changeCompanyClosure(Long, CompanyClosurePeriod, DayLength, LocalDate, Person)}
     */
    void createCompanyClosure(CompanyClosurePeriod period, Map<Locale, String> names, DayLength dayLength, LocalDate validFrom, Person creator);

    /**
     * Renames a company closure. Names are not versioned, the new names apply to all years. They replace all names of
     * the closure, also the translations of a closure provided by the application.
     *
     * @param id       identifies the closure
     * @param names    name of the closure per language, at least one of them not blank. Blank names are not stored,
     *                 these languages show a generic name.
     * @param modifier person who renames the closure
     * @throws IllegalArgumentException if there is no closure with the id or all names are blank
     */
    void renameCompanyClosure(Long id, Map<Locale, String> names, Person modifier);
}
